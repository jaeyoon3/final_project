package com.ssafy.enterprise.experience;

import java.security.Principal;
import java.time.Instant;
import java.util.*;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.bind.annotation.*;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import tools.jackson.databind.node.ObjectNode;
import com.ssafy.enterprise.application.ApplicationService;
import com.ssafy.enterprise.guide.ai.GuideGenerationException;
import com.ssafy.enterprise.guide.persistence.GuideQueryService;
import com.ssafy.enterprise.guide.persistence.GuidePersistenceService;

/** Refine a stored AI guide with GMS and confirmed answers, without re-sending the PDF. */
@RestController
@Profile("guide-api")
@RequestMapping("/api/v1/experiences/guide-interviews")
@Tag(name="가이드 기반 경험 인터뷰")
@SecurityRequirement(name="memberJwt")
public class GuideInterviewRefinementController {
    private final GuideInterviewService sessions;
    private final GuideQueryService queries;
    private final ApplicationService applications;
    private final ExperienceService experiences;
    private final GuidePersistenceService guides;
    private final TransactionTemplate tx;
    private final ConfirmedExperienceAiService analysis;

    public GuideInterviewRefinementController(GuideInterviewService sessions,GuideQueryService queries,
            ApplicationService applications,ExperienceService experiences,GuidePersistenceService guides,TransactionTemplate tx,ConfirmedExperienceAiService analysis){
        this.sessions=sessions;this.queries=queries;this.applications=applications;this.experiences=experiences;this.guides=guides;this.tx=tx;this.analysis=analysis;
    }
    public record Refine(Integer expectedVersion,Boolean aiConsent) {}
    @PostMapping("/{id}/refine") @ResponseStatus(HttpStatus.CREATED)
    public ObjectNode refine(Principal principal,@PathVariable long id,@RequestBody Refine body){
        long owner=Long.parseLong(principal.getName());
        var session=sessions.get(owner,id);
        if(body==null||body.expectedVersion()==null||body.expectedVersion()!=session.version()||session.state().confirmedExperienceId()==null)
            throw conflict("The interview version changed or the experience has not been confirmed. Reload the interview.");
        if(!Boolean.TRUE.equals(body.aiConsent()))
            throw new GuideGenerationException("ERR_INVALID_INPUT","GMS experience analysis requires explicit aiConsent=true.");
        var base=queries.findById(session.guideId(),owner);
        var input=base.path("applicationInput");
        if(!(input instanceof ObjectNode snapshot)||!input.path("selectedDocumentId").isIntegralNumber()
                ||!input.path("applicationRevision").isIntegralNumber())
            throw new GuideGenerationException("ERR_INVALID_INPUT","Only a saved application guide can be refined.");
        long applicationId=base.path("applicationId").asLong();
        long documentId=input.path("selectedDocumentId").asLong();
        var prepared=applications.prepareGeneration(applicationId,owner,input.path("applicationRevision").asInt(),documentId);
        if(!ApplicationService.sameInputSnapshot(snapshot,prepared.snapshot()))
            throw conflict("The application input or company data changed since the original guide. Generate a new guide with the confirmed experience.");
        var previous=new LinkedHashMap<Long,Integer>();
        for(var s:base.path("confirmedExperienceSnapshots"))
            previous.put(s.path("experienceId").asLong(),s.path("version").asInt());
        var ids=new LinkedHashSet<>(previous.keySet());
        ids.add(session.state().confirmedExperienceId());
        var selected=experiences.selected(owner,List.copyOf(ids));
        for(var e:selected)if(previous.containsKey(e.experienceId())&&!Objects.equals(previous.get(e.experienceId()),e.version()))
            throw conflict("A previously selected experience changed. Generate a new guide with the current experience.");
        var result=base.deepCopy();
        result.remove("guideId");
        result.put("generatedAt",Instant.now().toString());
        var report=prepared.input().companyReport();
        String companyText=report==null?"":String.valueOf(report.summary())+" "+String.valueOf(report.changeSummary());
        CoverLetterGuidance.append(result,base.path("essayQuestion").asString(),selected,prepared.input().targetRole(),prepared.input().postingText(),companyText);
        // External AI is deliberately outside the save transaction.
        analysis.enhance(result,prepared.input(),selected);
        result.put("generatedAt",Instant.now().toString());
        result.putObject("refinement").put("baseGuideId",session.guideId()).put("interviewSessionId",id)
            .put("experienceId",session.state().confirmedExperienceId()).put("mode","AI_CONFIRMED_EXPERIENCES")
            .put("aiRecalled",true).put("originalGeneratedAt",base.path("generatedAt").asString());
        result.putArray("changeReasons");
        return tx.execute(status->{
            applications.requireCurrentSnapshot(applicationId,owner,prepared.snapshot());
            experiences.linkCurrent(owner,applicationId,selected);
            return guides.saveOwned(applicationId,documentId,owner,result);
        });
    }
    private static GuideGenerationException conflict(String message){return new GuideGenerationException("ERR_REVISION_CONFLICT",message);}
}
