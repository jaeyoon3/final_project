package com.ssafy.enterprise.guide.api;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.node.ObjectNode;

import com.ssafy.enterprise.guide.ai.GuideCreationService;
import com.ssafy.enterprise.guide.ai.GuideGenerationException;
import com.ssafy.enterprise.guide.ai.GuideInputValidator;

@RestController
@Profile("guide-api")
public class GuideController {

    private final GuideCreationService service;
    private final boolean persistenceEnabled;

    public GuideController(GuideCreationService service,
                           @Value("${guide.persistence.enabled:false}") boolean persistenceEnabled) {
        this.service = service;
        this.persistenceEnabled = persistenceEnabled;
    }

    @PostMapping(value = "/api/v1/applications/{application_id}/guides",
            consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<ObjectNode> create(@PathVariable("application_id") Long applicationId,
                                             @RequestBody String body) {
        var input = GuideRequestParser.parse(body);
        GuideInputValidator.validate(input);
        if (applicationId == null || applicationId <= 0 || !applicationId.equals(input.applicationId())) {
            throw new GuideGenerationException("ERR_INVALID_INPUT", "Path and body application_id must match and be positive.");
        }
        if (!persistenceEnabled) {
            throw new GuideGenerationException("ERR_DB_UNAVAILABLE", "MySQL persistence must be enabled for this API.");
        }
        ObjectNode result = service.create(input);
        if (result == null || !result.path("generation").path("savedToDatabase").asBoolean()
                || !result.path("guideId").isIntegralNumber() || result.path("guideId").asLong() <= 0) {
            throw new GuideGenerationException("ERR_DB_UNAVAILABLE", "Guide was not saved to the database.");
        }
        return ResponseEntity.status(HttpStatus.CREATED).body(result);
    }
}
