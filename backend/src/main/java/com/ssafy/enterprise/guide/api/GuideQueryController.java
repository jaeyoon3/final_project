package com.ssafy.enterprise.guide.api;

import java.security.Principal;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;

import org.springframework.http.MediaType;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.node.ObjectNode;

import com.ssafy.enterprise.guide.persistence.GuideQueryService;
import com.ssafy.enterprise.application.ApplicationService;

@Tag(name = "지원 가이드")
@SecurityRequirement(name = "memberJwt")
@RestController
public class GuideQueryController {

    private final GuideQueryService service;
    private final ObjectProvider<ApplicationService> applications;

    public GuideQueryController(GuideQueryService service, ObjectProvider<ApplicationService> applications) {
        this.service = service;
        this.applications = applications;
    }

    @Operation(summary = "내 지원 건에 저장된 가이드 조회")
    @GetMapping(value = "/api/v1/guides/{guide_id}", produces = MediaType.APPLICATION_JSON_VALUE)
    public ObjectNode get(@PathVariable("guide_id") Long guideId, Principal principal) {
        long owner = Long.parseLong(principal.getName());
        ObjectNode result = service.findById(guideId, owner);
        if (result.path("applicationInput") instanceof ObjectNode input) {
            var applicationService = applications.getIfAvailable();
            if (applicationService != null) {
                var details = applicationService.guideDetails(result.path("applicationId").asLong(), owner, input);
                // Attach the original posting only on read, without copying large texts into every stored guide.
                input.put("postingText", details.postingText());
                var changes = result.putArray("changeReasons");
                details.changeReasons().forEach(changes::add);
            }
        }
        return result;
    }
}
