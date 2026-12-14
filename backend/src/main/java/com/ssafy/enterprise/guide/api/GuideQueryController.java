package com.ssafy.enterprise.guide.api;

import org.springframework.context.annotation.Profile;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.node.ObjectNode;

import com.ssafy.enterprise.guide.persistence.GuideQueryService;

@RestController
@Profile("guide-api")
public class GuideQueryController {

    private final GuideQueryService service;

    public GuideQueryController(GuideQueryService service) {
        this.service = service;
    }

    @GetMapping(value = "/api/v1/guides/{guide_id}", produces = MediaType.APPLICATION_JSON_VALUE)
    public ObjectNode get(@PathVariable("guide_id") Long guideId) {
        return service.findById(guideId);
    }
}
