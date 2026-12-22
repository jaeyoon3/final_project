package com.ssafy.enterprise.application;

import java.security.Principal;
import java.util.List;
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
import com.ssafy.enterprise.experience.ExperienceService;
import com.ssafy.enterprise.experience.CoverLetterGuidance;
import com.ssafy.enterprise.experience.ConfirmedExperienceAiService;
import com.ssafy.enterprise.guide.dto.GuideGenerationInput;

@RestController
@Profile("guide-api")
@Tag(name = "지원 건 및 지원 기록")
@SecurityRequirement(name = "memberJwt")
public class ApplicationGuideController {
    private final ApplicationService applications;
    private final GuideGenerationService generator;
    private final GuidePersistenceService guides;
    private final TransactionTemplate transaction;
    private final ExperienceService experiences;
    private final ConfirmedExperienceAiService analysis;

    public ApplicationGuideController(ApplicationService applications, GuideGenerationService generator,
                                      GuidePersistenceService guides, TransactionTemplate transaction, ExperienceService experiences, ConfirmedExperienceAiService analysis) {
        this.applications = applications;
        this.generator = generator;
        this.guides = guides;
        this.transaction = transaction;
        this.experiences = experiences;
        this.analysis = analysis;
    }

    public record Request(Integer expectedRevision, Long documentId, List<Long> experienceIds, String essayQuestion, Boolean experienceAiConsent) {
        public Request(Integer expectedRevision, Long documentId) { this(expectedRevision, documentId, null, null, null); }
        public Request(Integer expectedRevision, Long documentId, List<Long> experienceIds, String essayQuestion) { this(expectedRevision,documentId,experienceIds,essayQuestion,null); }
    }

    @PostMapping(value = "/api/v1/applications/{id}/guides/from-saved", consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    public ObjectNode create(@PathVariable long id, @RequestBody Request request, Principal principal) {
        if (request == null || request.expectedRevision() == null || request.expectedRevision() <= 0
                || (request.documentId() != null && request.documentId() <= 0)
                || (request.essayQuestion() != null && request.essayQuestion().length() > 2000)) {
            throw new GuideGenerationException("ERR_INVALID_INPUT", "A positive expectedRevision and linked document are required.");
        }
        long owner = Long.parseLong(principal.getName());
        var prepared = applications.prepareGeneration(id, owner, request.expectedRevision(), request.documentId());
        var selected = request.experienceIds() == null || request.experienceIds().isEmpty() ? List.<ExperienceService.Entry>of() : experiences.selected(owner, request.experienceIds());
        if(!selected.isEmpty() && !Boolean.TRUE.equals(request.experienceAiConsent()))
            throw new GuideGenerationException("ERR_INVALID_INPUT","GMS experience analysis requires explicit experienceAiConsent=true.");
        var input = prepared.input();
        if (request.essayQuestion() != null && !request.essayQuestion().isBlank()) {
            input = new GuideGenerationInput(input.applicationId(), input.targetRole(), input.userDocument(), input.companyReport(), input.postingText(), request.essayQuestion().strip());
        }
        // External AI is called outside the transaction; PATCH and deletion remain available during generation.
        var generated = generator.generate(input, owner);
        String companyText = input.companyReport() == null ? "" : String.valueOf(input.companyReport().summary()) + " " + String.valueOf(input.companyReport().changeSummary());
        CoverLetterGuidance.append(generated, request.essayQuestion(), selected, input.targetRole(), input.postingText(), companyText);
        if(!selected.isEmpty()) analysis.enhance(generated,input,selected);
        generated.set("applicationInput", prepared.snapshot());
        generated.putArray("changeReasons");
        return transaction.execute(status -> {
            applications.requireCurrentSnapshot(id, owner, prepared.snapshot());
            if (!selected.isEmpty()) experiences.linkCurrent(owner, id, selected);
            return guides.saveOwned(id, prepared.input().userDocument().documentId(), owner, generated);
        });
    }
}
