package com.ssafy.enterprise.guide.persistence;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;

import org.springframework.context.annotation.Profile;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;

import com.ssafy.enterprise.guide.ai.GuideGenerationException;

@Service
@Profile("mysql")
public class GuidePersistenceService {

    private final GuideMapper guideMapper;
    private final ObjectMapper mapper;
    private final GuideIdGenerator ids;

    public GuidePersistenceService(GuideMapper guideMapper, ObjectMapper mapper, GuideIdGenerator ids) {
        this.guideMapper = guideMapper;
        this.mapper = mapper;
        this.ids = ids;
    }

    public void requireApplication(Long applicationId) {
        if (applicationId == null || applicationId <= 0) {
            throw new GuideGenerationException("ERR_INVALID_INPUT", "A positive application_id is required.");
        }
        try {
            if (!guideMapper.applicationExists(applicationId)) throw notFound();
        }
        catch (DataAccessException exception) {
            throw unavailable();
        }
    }

    @Transactional
    public ObjectNode save(Long applicationId, ObjectNode generated) {
        return save(applicationId, null, null, generated);
    }

    @Transactional
    public ObjectNode saveOwned(long applicationId, long documentId, long ownerId, ObjectNode generated) {
        return save(applicationId, documentId, ownerId, generated);
    }

    private ObjectNode save(Long applicationId, Long documentId, Long ownerId, ObjectNode generated) {
        // Persist only the already validated generation result, using its completion time.
        if (applicationId == null || generated == null
                || !generated.path("applicationId").isIntegralNumber()
                || generated.path("applicationId").asLong() != applicationId
                || !"guide-response-v4".equals(generated.path("schemaVersion").asString())) {
            throw new GuideGenerationException("ERR_INVALID_INPUT", "Guide and application_id do not match.");
        }
        LocalDateTime createdAt;
        try {
            Instant created = Instant.parse(generated.path("generatedAt").asString());
            createdAt = LocalDateTime.ofInstant(created, ZoneOffset.UTC).withNano(0);
        }
        catch (RuntimeException exception) {
            throw new GuideGenerationException("ERR_INVALID_INPUT", "Guide generation time is missing or invalid.");
        }
        var stored = generated.deepCopy();
        stored.remove("guideId");
        stored.put("generatedAt", createdAt.toInstant(ZoneOffset.UTC).toString());
        stored.withObject("generation").put("savedToDatabase", true);
        var row = new GuideRecord(applicationId, mapper.writeValueAsString(stored), createdAt);
        try {
            Long locked = ownerId == null ? guideMapper.lockApplication(applicationId)
                    : guideMapper.lockOwnedApplicationDocument(applicationId, documentId, ownerId);
            if (locked == null) throw notFound();
            boolean inserted = false;
            for (int attempt = 0; attempt < 3; attempt++) {
                row.setGuideId(ids.nextId());
                try {
                    if (guideMapper.insert(row) != 1) throw unavailable();
                    inserted = true;
                    break;
                }
                catch (DuplicateKeyException exception) {
                    // A random ID collision must never overwrite an existing guide.
                }
            }
            if (!inserted) throw unavailable();
        }
        catch (DataAccessException exception) {
            // Do not expose SQL parameters, private result_json, credentials or DB error bodies.
            throw unavailable();
        }
        // PK is row metadata; result_json itself contains the guide content without a fake ID.
        stored.put("guideId", row.getGuideId());
        return stored;
    }

    private static GuideGenerationException notFound() {
        return new GuideGenerationException("ERR_NOT_FOUND", "Application does not exist.");
    }

    private static GuideGenerationException unavailable() {
        return new GuideGenerationException("ERR_DB_UNAVAILABLE", "Guide could not be saved to the database.");
    }
}
