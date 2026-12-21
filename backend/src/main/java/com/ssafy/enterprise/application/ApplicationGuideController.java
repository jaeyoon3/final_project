package com.ssafy.enterprise.application;

import java.security.Principal;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.bind.annotation.*;
import tools.jackson.databind.node.ObjectNode;
import com.ssafy.enterprise.guide.ai.GuideGenerationException;
import com.ssafy.enterprise.guide.ai.GuideGenerationService;
import com.ssafy.enterprise.guide.persistence.GuidePersistenceService;

@RestController
@Profile("guide-api")
@Tag(name = "지원 건 및 지원 기록")
@SecurityRequirement(name = "memberJwt")
public class ApplicationGuideController {
    private final ApplicationService applications;
    private final GuideGenerationService generator;
    private final GuidePersistenceService guides;
    private final TransactionTemplate transaction;

    public ApplicationGuideController(ApplicationService applications, GuideGenerationService generator,
                                      GuidePersistenceService guides, TransactionTemplate transaction) {
        this.applications = applications;
        this.generator = generator;
        this.guides = guides;
        this.transaction = transaction;
    }

    public record Request(Integer expectedRevision, Long documentId) {}

    @PostMapping(value = "/api/v1/applications/{id}/guides/from-saved", consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    public ObjectNode create(@PathVariable long id, @RequestBody Request request, Principal principal) {
        if (request == null || request.expectedRevision() == null || request.expectedRevision() <= 0
                || (request.documentId() != null && request.documentId() <= 0)) {
            throw new GuideGenerationException("ERR_INVALID_INPUT", "A positive expectedRevision and linked document are required.");
        }
        long owner = Long.parseLong(principal.getName());
        var prepared = applications.prepareGeneration(id, owner, request.expectedRevision(), request.documentId());
        // External AI is called outside the transaction; PATCH and deletion remain available during generation.
        var generated = generator.generate(prepared.input(), owner);
        generated.set("applicationInput", prepared.snapshot());
        generated.putArray("changeReasons");
        return transaction.execute(status -> {
            applications.requireCurrentSnapshot(id, owner, prepared.snapshot());
            return guides.saveOwned(id, prepared.input().userDocument().documentId(), owner, generated);
        });
    }
}
