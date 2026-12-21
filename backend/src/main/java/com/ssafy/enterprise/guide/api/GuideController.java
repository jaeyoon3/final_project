package com.ssafy.enterprise.guide.api;

import java.security.Principal;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;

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
import com.ssafy.enterprise.guide.dto.GuideGenerationInput;

@Tag(name = "지원 가이드")
@SecurityRequirement(name = "memberJwt")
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

    @Operation(summary = "내 지원 건의 가이드 생성", requestBody = @io.swagger.v3.oas.annotations.parameters.RequestBody(
            required = true, content = @Content(schema = @Schema(implementation = GuideGenerationInput.class))))
    @ApiResponse(responseCode = "201", description = "가이드 생성 및 저장 성공")
    @PostMapping(value = "/api/v1/applications/{application_id}/guides",
            consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<ObjectNode> create(@PathVariable("application_id") Long applicationId,
                                             @RequestBody String body, Principal principal) {
        var input = GuideRequestParser.parse(body);
        GuideInputValidator.validate(input);
        if (applicationId == null || applicationId <= 0 || !applicationId.equals(input.applicationId())) {
            throw new GuideGenerationException("ERR_INVALID_INPUT", "Path and body application_id must match and be positive.");
        }
        if (!persistenceEnabled) {
            throw new GuideGenerationException("ERR_DB_UNAVAILABLE", "MySQL persistence must be enabled for this API.");
        }
        ObjectNode result = service.createOwned(input, Long.parseLong(principal.getName()));
        if (result == null || !result.path("generation").path("savedToDatabase").asBoolean()
                || !result.path("guideId").isIntegralNumber() || result.path("guideId").asLong() <= 0) {
            throw new GuideGenerationException("ERR_DB_UNAVAILABLE", "Guide was not saved to the database.");
        }
        return ResponseEntity.status(HttpStatus.CREATED).body(result);
    }
}
