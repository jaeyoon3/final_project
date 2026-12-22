package com.ssafy.enterprise.guide.api;

import java.security.Principal;
import java.util.HashMap;
import java.util.Map;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;

import org.springframework.http.MediaType;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.node.ObjectNode;
import tools.jackson.databind.JsonNode;

import com.ssafy.enterprise.guide.persistence.GuideQueryService;
import com.ssafy.enterprise.application.ApplicationService;
import com.ssafy.enterprise.experience.ExperienceService;

@Tag(name = "지원 가이드")
@SecurityRequirement(name = "memberJwt")
@RestController
public class GuideQueryController {

    private final GuideQueryService service;
    private final ObjectProvider<ApplicationService> applications;
    private final ObjectProvider<ExperienceService> experiences;

    public GuideQueryController(GuideQueryService service, ObjectProvider<ApplicationService> applications, ObjectProvider<ExperienceService> experiences) {
        this.service = service;
        this.applications = applications;
        this.experiences = experiences;
    }

    @Operation(summary = "내 지원 건에 저장된 가이드 조회")
    @GetMapping(value = "/api/v1/guides/{guide_id}", produces = MediaType.APPLICATION_JSON_VALUE)
    public ObjectNode get(@PathVariable("guide_id") Long guideId, Principal principal) {
        long owner = Long.parseLong(principal.getName());
        ObjectNode result = service.findById(guideId, owner);
        if (result.path("applicationInput").isObject()) {
            var applicationService = applications.getIfAvailable();
            if (applicationService != null) {
                var reasons = applicationService.guideChanges(result.path("applicationId").asLong(), owner, result.path("applicationInput"));
                var changes = result.putArray("changeReasons");
                reasons.forEach(changes::add);
            }
        }
        var vault = experiences.getIfAvailable();
        if (vault != null) {
            Map<Long,String> statuses=new HashMap<>();
            for (var entry : result.path("confirmedExperienceSnapshots")) {
                if (entry instanceof ObjectNode snapshot && snapshot.path("sourceDocumentId").isIntegralNumber()) {
                    snapshot.put("currentSourceStatus", statuses.computeIfAbsent(snapshot.path("sourceDocumentId").asLong(),id->vault.sourceStatus(owner,id)));
                }
            }
            // Historical citations remain intact; only current original availability is enriched.
            markDocumentEvidence(result,statuses,vault,owner);
        }
        return result;
    }

    private static void markDocumentEvidence(JsonNode node,Map<Long,String> statuses,ExperienceService vault,long owner){
        if(node instanceof ObjectNode object && "DOCUMENT".equals(object.path("type").asString())
                && object.path("documentId").isIntegralNumber()){
            long id=object.path("documentId").asLong();
            object.put("currentSourceStatus",statuses.computeIfAbsent(id,key->vault.sourceStatus(owner,key)));
        }
        if((node.isObject() || node.isArray()))for(var child:node)markDocumentEvidence(child,statuses,vault,owner);
    }
}
