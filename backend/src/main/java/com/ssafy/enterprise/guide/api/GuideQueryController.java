package com.ssafy.enterprise.guide.api;

import java.security.Principal;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;

import org.springframework.context.annotation.Profile;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.node.ObjectNode;

import com.ssafy.enterprise.guide.persistence.GuideQueryService;

@Tag(name = "지원 가이드")
@SecurityRequirement(name = "memberJwt")
@RestController
@Profile("guide-api")
public class GuideQueryController {

    private final GuideQueryService service;

    public GuideQueryController(GuideQueryService service) {
        this.service = service;
    }

    @Operation(summary = "내 지원 건에 저장된 가이드 조회")
    @GetMapping(value = "/api/v1/guides/{guide_id}", produces = MediaType.APPLICATION_JSON_VALUE)
    public ObjectNode get(@PathVariable("guide_id") Long guideId, Principal principal) {
        return service.findById(guideId, Long.parseLong(principal.getName()));
    }
}
