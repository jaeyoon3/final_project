package com.ssafy.enterprise.application;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Objects;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;
import com.ssafy.enterprise.guide.ai.GuideGenerationException;
import com.ssafy.enterprise.guide.persistence.GuideIdGenerator;
import com.ssafy.enterprise.guide.dto.GuideGenerationInput;

@Service
public class ApplicationService {
    private final ApplicationMapper mapper;
    private final ObjectMapper json;
    private final GuideIdGenerator ids = new GuideIdGenerator();

    ApplicationService(ApplicationMapper mapper, ObjectMapper json) {
        this.mapper = mapper;
        this.json = json;
    }

    public record CreateRequest(Long companyId, String roleName, String postingText, List<Long> documentIds) {}

    @Transactional
    public ObjectNode create(long owner, CreateRequest request) {
        if (request == null || request.companyId() == null || request.companyId() <= 0) throw invalid();
        String role = role(request.roleName());
        String posting = posting(request.postingText());
        List<Long> documents = validateDocuments(request.documentIds());
        if (mapper.lockCompany(request.companyId()) == null) throw missing();
        requireDocuments(owner, documents);
        for (int attempt = 0; attempt < 3; attempt++) {
            long id = ids.nextId();
            try {
                mapper.insert(id, owner, request.companyId(), role, posting);
            } catch (DuplicateKeyException collision) {
                continue;
            }
            documents.forEach(document -> mapper.link(id, document));
            recordRevision(id, 1, 1, role, posting, documents);
            return detail(id, owner);
        }
        throw new GuideGenerationException("ERR_DB_UNAVAILABLE", "Could not allocate application ID.");
    }

    @Transactional(readOnly = true)
    public ObjectNode list(long owner, int page, int size) {
        if (page < 0 || size < 1 || size > 100) throw invalid();
        ObjectNode result = json.createObjectNode();
        var items = result.putArray("items");
        for (var row : mapper.list(owner, size, (long) page * size)) items.add(detail(row, owner));
        result.put("page", page).put("size", size).put("totalElements", mapper.count(owner));
        return result;
    }

    @Transactional(readOnly = true)
    public ObjectNode detail(long id, long owner) {
        return detail(requireRow(id, owner), owner);
    }

    @Transactional(readOnly = true)
    public List<String> guideChanges(long id, long owner, JsonNode snapshot) {
        var row = requireRow(id, owner);
        return changes(snapshot, inputSnapshot(row, revision(id), documentIds(mapper.documents(id, owner))));
    }

    private ObjectNode detail(ApplicationMapper.Row row, long owner) {
        var documents = mapper.documents(row.applicationId(), owner);
        var revision = revision(row.applicationId());
        var result = json.valueToTree(row);
        ObjectNode detail = (ObjectNode) result;
        detail.put("revision", revision.revision()).put("postingVersion", revision.postingVersion());
        detail.put("recommendationBasis", row.postingText() == null || row.postingText().isBlank() ? "ROLE_ONLY" : "POSTING");
        detail.set("documents", json.valueToTree(documents));
        var current = inputSnapshot(row, revision, documentIds(documents));
        var guides = detail.putArray("guides");
        var reasons = detail.putArray("changeReasons");
        detail.putNull("latestGuideId");
        for (var guide : mapper.guides(row.applicationId())) {
            List<String> changes = changes(guide.resultJson(), current);
            ObjectNode item = guides.addObject().put("guideId", guide.guideId());
            item.set("createdAt", json.valueToTree(guide.createdAt()));
            item.set("changeReasons", json.valueToTree(changes));
            if (guides.size() == 1) {
                detail.put("latestGuideId", guide.guideId());
                changes.forEach(reasons::add);
            }
        }
        return detail;
    }

    @Transactional
    public ObjectNode patch(long id, long owner, ObjectNode body) {
        if (body == null || !body.path("expectedRevision").isIntegralNumber()
                || !body.path("expectedRevision").canConvertToInt() || body.path("expectedRevision").asInt() <= 0) throw invalid();
        var allowed = List.of("expectedRevision", "roleName", "postingText", "documentIds");
        for (String field : body.propertyNames()) if (!allowed.contains(field)) throw invalid();
        lock(id, owner);
        var row = requireRow(id, owner);
        var oldRevision = revision(id);
        if (body.path("expectedRevision").asInt() != oldRevision.revision()) throw conflict();
        var existingDocuments = mapper.documents(id, owner);
        var oldDocuments = documentIds(existingDocuments);
        String role = body.has("roleName") ? role(text(body.get("roleName"))) : row.roleName();
        String posting = body.has("postingText") ? posting(text(body.get("postingText"))) : row.postingText();
        List<Long> documents = body.has("documentIds") ? parseDocuments(body.get("documentIds")) : oldDocuments;
        boolean postingChanged = !Objects.equals(posting, row.postingText());
        boolean documentsChanged = !documents.equals(oldDocuments)
                || (body.has("documentIds") && existingDocuments.size()!=oldDocuments.size());
        if (!postingChanged && !documentsChanged && role.equals(row.roleName())) return detail(row, owner);
        requireDocuments(owner, validateDocuments(documents));
        // Older rows were inserted by SQL fixtures before application revisions existed.
        if (mapper.latestRevision(id) == null) recordRevision(id, 1, 1, row.roleName(), row.postingText(), oldDocuments);
        mapper.update(id, owner, role, posting);
        if (documentsChanged) {
            mapper.unlink(id);
            documents.forEach(document -> mapper.link(id, document));
        }
        recordRevision(id, oldRevision.revision() + 1, oldRevision.postingVersion() + (postingChanged ? 1 : 0), role, posting, documents);
        return detail(id, owner);
    }

    @Transactional
    public void delete(long id, long owner) {
        lock(id, owner);
        mapper.deleteGuides(id);
        mapper.unlink(id);
        mapper.delete(id, owner);
    }

    @Transactional
    public void deleteGuide(long id, long owner) {
        if (id <= 0) throw invalid();
        Long application = mapper.guideApplication(id);
        if (application == null) throw missing();
        lock(application, owner);
        if (mapper.deleteGuide(id, application) != 1) throw missing();
    }

    public record GenerationRequest(GuideGenerationInput input, ObjectNode snapshot) {}

    @Transactional(readOnly = true)
    public GenerationRequest prepareGeneration(long id, long owner, int expectedRevision, Long documentId) {
        var row = requireRow(id, owner);
        var revision = revision(id);
        if (revision.revision() != expectedRevision) throw conflict();
        var documents = documentIds(mapper.documents(id, owner));
        if (documentId == null && documents.size() == 1) documentId = documents.getFirst();
        if (documentId == null) throw invalid();
        if (!documents.contains(documentId)) throw missing();
        var company = mapper.companyInput(row.companyId());
        var snapshot = inputSnapshot(row, revision, documents, company);
        snapshot.put("selectedDocumentId", documentId);
        var report = company == null ? null : new GuideGenerationInput.CompanyReport(company.summary(), company.changeSummary());
        return new GenerationRequest(new GuideGenerationInput(id, row.roleName(),
                new GuideGenerationInput.UserDocument(documentId, null, null, null, "F1"), report, row.postingText()), snapshot);
    }

    /** Called inside the guide save transaction after taking the same application write lock as PATCH. */
    @Transactional
    public void requireCurrentSnapshot(long id, long owner, ObjectNode snapshot) {
        lock(id, owner);
        var row = requireRow(id, owner);
        var current = inputSnapshot(row, revision(id), documentIds(mapper.documents(id, owner)));
        current.set("selectedDocumentId", snapshot.get("selectedDocumentId"));
        if (!sameInputSnapshot(current, snapshot)) throw conflict();
    }

    /**
     * A persisted JSON snapshot can deserialize a small BIGINT as IntNode rather
     * than LongNode. Compare integral values exactly, without relaxing any
     * field, array order, revision, document ID, or company input hash check.
     */
    public static boolean sameInputSnapshot(JsonNode left, JsonNode right) {
        if (left == null || right == null || !left.isObject() || !right.isObject()) return false;
        return left.equals((a, b) -> {
            if (a.isIntegralNumber() && b.isIntegralNumber())
                return a.bigIntegerValue().compareTo(b.bigIntegerValue());
            return a.equals(b) ? 0 : 1;
        }, right);
    }

    private ObjectNode inputSnapshot(ApplicationMapper.Row row, ApplicationMapper.Revision revision, List<Long> documents) {
        return inputSnapshot(row, revision, documents, mapper.companyInput(row.companyId()));
    }

    private ObjectNode inputSnapshot(ApplicationMapper.Row row, ApplicationMapper.Revision revision, List<Long> documents,
                                     ApplicationMapper.CompanyInput company) {
        ObjectNode snapshot = json.createObjectNode().put("applicationRevision", revision.revision())
                .put("postingVersion", revision.postingVersion()).put("roleName", row.roleName());
        snapshot.set("documentIds", json.valueToTree(documents));
        snapshot.set("companyAnalysisId", json.valueToTree(company == null ? null : company.analysisId()));
        snapshot.set("companySourceId", json.valueToTree(company == null ? null : company.sourceId()));
        snapshot.put("companyInputHash", hash(json.writeValueAsString(company)));
        return snapshot;
    }

    private List<String> changes(String stored, ObjectNode current) {
        JsonNode snapshot;
        try { snapshot = json.readTree(stored).path("applicationInput"); }
        catch (RuntimeException exception) { return List.of("UNKNOWN_INPUT"); }
        return changes(snapshot, current);
    }

    private List<String> changes(JsonNode snapshot, ObjectNode current) {
        if (!snapshot.isObject()) return List.of("UNKNOWN_INPUT");
        List<String> reasons = new ArrayList<>();
        if (!snapshot.path("roleName").equals(current.path("roleName"))) reasons.add("ROLE_CHANGED");
        if (!snapshot.path("postingVersion").equals(current.path("postingVersion"))) reasons.add("POSTING_CHANGED");
        if (!sameDocumentIds(snapshot.path("documentIds"), current.path("documentIds"))) reasons.add("DOCUMENTS_CHANGED");
        if (!snapshot.path("companyInputHash").equals(current.path("companyInputHash"))) reasons.add("COMPANY_DATA_CHANGED");
        return reasons;
    }

    private static boolean sameDocumentIds(JsonNode stored, JsonNode current) {
        // Both snapshots use ascending IDs. JSON round trips can turn a small LongNode into an IntNode.
        if (!stored.isArray() || !current.isArray() || stored.size() != current.size()) return false;
        for (int i = 0; i < stored.size(); i++) {
            var id = stored.get(i);
            if (!id.isIntegralNumber() || !id.canConvertToLong() || id.asLong() != current.get(i).asLong()) return false;
        }
        return true;
    }

    private ApplicationMapper.Row requireRow(long id, long owner) {
        if (id <= 0) throw invalid();
        var row = mapper.find(id, owner);
        if (row == null) throw missing();
        return row;
    }

    private void lock(long id, long owner) {
        if (id <= 0) throw invalid();
        if (mapper.lock(id, owner) == null) throw missing();
    }

    private ApplicationMapper.Revision revision(long id) {
        var revision = mapper.latestRevision(id);
        return revision == null ? new ApplicationMapper.Revision(1, 1) : revision;
    }

    private void recordRevision(long id, int revision, int postingVersion, String role, String posting, List<Long> documents) {
        mapper.revision(id, revision, postingVersion, role, posting, json.writeValueAsString(documents));
    }

    private void requireDocuments(long owner, List<Long> documents) {
        for (long document : documents) if (mapper.lockDocument(document, owner) == null) throw missing();
    }

    private static List<Long> documentIds(List<ApplicationMapper.Document> documents) {
        return documents.stream().filter(d->!"UNAVAILABLE".equals(d.sourceStatus())).map(ApplicationMapper.Document::documentId).toList();
    }

    private static List<Long> validateDocuments(List<Long> documents) {
        if (documents == null || documents.isEmpty() || documents.size() > 3
                || documents.stream().anyMatch(id -> id == null || id <= 0)
                || documents.stream().distinct().count() != documents.size()) throw invalid();
        return documents.stream().sorted().toList();
    }

    private static List<Long> parseDocuments(JsonNode node) {
        if (node == null || !node.isArray()) throw invalid();
        List<Long> values = new ArrayList<>();
        for (JsonNode item : node) {
            if (!item.isIntegralNumber() || !item.canConvertToLong()) throw invalid();
            values.add(item.asLong());
        }
        return validateDocuments(values);
    }

    private static String text(JsonNode node) {
        if (node == null || node.isNull()) return null;
        if (!node.isString()) throw invalid();
        return node.asString();
    }

    private static String role(String role) {
        if (role == null || role.isBlank() || role.strip().length() > 200) throw invalid();
        return role.strip();
    }

    private static String posting(String posting) {
        if (posting == null || posting.isBlank()) return null;
        String trimmed = posting.strip();
        if (trimmed.matches("(?is)^https?://\\S+$")) throw new GuideGenerationException("ERR_POSTING_TEXT_REQUIRED", "Provide the posting body, not only its URL.");
        if (trimmed.getBytes(StandardCharsets.UTF_8).length > 16_777_215) throw invalid();
        return trimmed;
    }

    private static String hash(String value) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8))); }
        catch (NoSuchAlgorithmException exception) { throw new IllegalStateException(exception); }
    }

    private static GuideGenerationException invalid() { return new GuideGenerationException("ERR_INVALID_INPUT", "Invalid application input."); }
    private static GuideGenerationException missing() { return new GuideGenerationException("ERR_NOT_FOUND", "Application, company or document does not exist."); }
    private static GuideGenerationException conflict() { return new GuideGenerationException("ERR_REVISION_CONFLICT", "Application input has changed. Refresh and retry."); }
}
