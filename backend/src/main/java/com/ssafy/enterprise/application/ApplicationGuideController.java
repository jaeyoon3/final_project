package com.ssafy.enterprise.application;

import java.security.Principal;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ConcurrentHashMap;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.bind.annotation.*;
import tools.jackson.databind.node.ObjectNode;
import com.ssafy.enterprise.company.GuideDisclosureEvidence;
import com.ssafy.enterprise.guide.ai.GuideGenerationException;
import com.ssafy.enterprise.guide.ai.GuideGenerationService;
import com.ssafy.enterprise.guide.dto.GuideGenerationInput;
import com.ssafy.enterprise.guide.persistence.GuidePersistenceService;
import com.ssafy.enterprise.guide.persistence.GuideQueryService;

@RestController
@Profile("guide-api")
@Tag(name = "지원 건 및 지원 기록")
@SecurityRequirement(name = "memberJwt")
public class ApplicationGuideController {
    private final ApplicationService applications;
    private final GuideGenerationService generator;
    private final GuidePersistenceService guides;
    private final TransactionTemplate transaction;
    private final GuideDisclosureEvidence disclosures;
    private final GuideQueryService query;
    private record Key(long owner, long applicationId, int revision, String fingerprint) {}
    private record Completed(long guideId, boolean generated) {}
    private final ConcurrentHashMap<Key, CompletableFuture<Completed>> pending = new ConcurrentHashMap<>();

    public ApplicationGuideController(ApplicationService applications, GuideGenerationService generator,
                                      GuidePersistenceService guides, TransactionTemplate transaction,
                                      GuideDisclosureEvidence disclosures, GuideQueryService query) {
        this.applications = applications;
        this.generator = generator;
        this.guides = guides;
        this.transaction = transaction;
        this.disclosures = disclosures;
        this.query = query;
    }

    public record Request(Integer expectedRevision, Long documentId, Boolean forceRegenerate) {
        public Request(Integer expectedRevision, Long documentId) {
            this(expectedRevision, documentId, false);
        }
    }

    @Operation(summary = "저장한 지원과 선택한 PDF 한 건으로 AI 가이드 생성",
            description = "지원 문서가 여러 개이면 분석할 documentId를 지정합니다. 선택 공시는 기업별 OpenDART 목록에서 확인하고 "
                    + "개인 메모와 구분합니다. 동일한 지원 버전·문서·근거·모델의 결과가 있으면 해당 가이드를 재사용합니다. "
                    + "forceRegenerate=true이면 기존 가이드를 유지하며 새 분석을 추가합니다. 동시 요청은 한 건으로 처리합니다.")
    @PostMapping(value = "/api/v1/applications/{id}/guides/from-saved", consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    public ObjectNode create(@PathVariable long id, @RequestBody Request request, Principal principal) {
        if (request == null || request.expectedRevision() == null || request.expectedRevision() <= 0
                || (request.documentId() != null && request.documentId() <= 0)) {
            throw new GuideGenerationException("ERR_INVALID_INPUT", "A positive expectedRevision and linked document are required.");
        }
        long owner = Long.parseLong(principal.getName());
        var prepared = applications.prepareGeneration(id, owner, request.expectedRevision(), request.documentId());
        // Do not hold DB locks while waiting for OpenDART or GMS.
        var evidence = prepared.receipts().isEmpty() ? null : disclosures.resolve(prepared.companyId(), prepared.receipts());
        var input = prepared.input();
        if (evidence != null) {
            var report = new GuideGenerationInput.CompanyReport(evidence.summary(), evidence.changeSummary());
            input = new GuideGenerationInput(id, input.targetRole(), input.userDocument(), report, input.postingText());
        }
        var interests = prepared.snapshot().get("preparationContext");
        var job = generator.prepareSaved(input, owner, interests, evidence != null);
        var key = new Key(owner, id, request.expectedRevision(), job.fingerprint());
        boolean force = Boolean.TRUE.equals(request.forceRegenerate());
        var future = new CompletableFuture<Completed>();
        CompletableFuture<Completed> active;
        while ((active = pending.putIfAbsent(key, future)) != null) {
            try {
                var finished = active.join();
                if (!force || finished.generated()) return reuse(finished.guideId(), owner);
                // A concurrent cache lookup alone cannot fulfil an explicit request for a new analysis.
                pending.remove(key, active);
            }
            catch (CompletionException failed) {
                if (failed.getCause() instanceof RuntimeException cause) throw cause;
                throw failed;
            }
        }
        try {
            Long existing = null;
            if (force) {
                // Keep the preflight ownership/revision check even when skipping the stored result.
                applications.requireCurrentSnapshot(id, owner, prepared.snapshot());
            } else {
                existing = applications.reusableGuide(id, owner, prepared.snapshot(), job.fingerprint());
            }
            var result = existing == null ? generate(id, owner, prepared, job, evidence) : reuse(existing, owner);
            future.complete(new Completed(result.path("guideId").asLong(), existing == null));
            return result;
        } catch (RuntimeException | Error failure) {
            future.completeExceptionally(failure);
            throw failure;
        } finally {
            pending.remove(key, future);
        }
    }

    private ObjectNode reuse(long guideId, long owner) {
        var result = query.findById(guideId, owner);
        result.withObject("generation").put("reused", true);
        return result;
    }

    private ObjectNode generate(long id, long owner, ApplicationService.GenerationRequest prepared,
                                GuideGenerationService.Prepared job, GuideDisclosureEvidence.Evidence evidence) {
        var generated = job.generate().get();
        generated.withObject("generation").put("inputFingerprint", job.fingerprint()).put("reused", false);
        var verified = generated.putArray("verifiedDisclosures");
        generated.put("unverifiedDisclosureCount", evidence == null ? 0 : evidence.unverifiedCount());
        if (evidence != null) {
            for (var row : evidence.filings()) {
                verified.addObject().put("rceptNo", row.rceptNo()).put("title", row.title())
                        .put("publishedOn", row.publishedOn()).put("sourceUrl", row.sourceUrl());
            }
            if (evidence.unverifiedCount() > 0) generated.withArray("warnings").add(
                    "선택한 공시 중 " + evidence.unverifiedCount() + "건은 해당 기업의 OpenDART 목록에서 확인하지 못해 기업 근거에서 제외했습니다.");
        }
        generated.set("applicationInput", prepared.snapshot());
        generated.putArray("changeReasons");
        return transaction.execute(status -> {
            applications.requireCurrentSnapshot(id, owner, prepared.snapshot());
            return guides.saveOwned(id, prepared.input().userDocument().documentId(), owner, generated);
        });
    }
}
