package com.ssafy.enterprise.application;

import java.security.Principal;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.*;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.MapperFeature;
import tools.jackson.databind.cfg.CoercionAction;
import tools.jackson.databind.cfg.CoercionInputShape;
import tools.jackson.databind.type.LogicalType;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.core.StreamReadFeature;
import tools.jackson.databind.node.ObjectNode;
import com.ssafy.enterprise.guide.ai.GuideGenerationException;

@RestController
@Tag(name = "지원 건 및 지원 기록")
@SecurityRequirement(name = "memberJwt")
public class ApplicationController {
    private static final JsonMapper JSON = JsonMapper.builder()
            .enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
            .enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
            .disable(MapperFeature.ALLOW_COERCION_OF_SCALARS)
            .disable(DeserializationFeature.ACCEPT_FLOAT_AS_INT)
            .withCoercionConfig(LogicalType.Textual, config -> config
                    .setCoercion(CoercionInputShape.Integer, CoercionAction.Fail)
                    .setCoercion(CoercionInputShape.Float, CoercionAction.Fail)
                    .setCoercion(CoercionInputShape.Boolean, CoercionAction.Fail))
            .build();
    private final ApplicationService service;

    public ApplicationController(ApplicationService service) { this.service = service; }

    @Operation(summary = "내 지원 건 생성",
            description = "본인 PDF 1~3개와 선택한 공시 최대 20건, 키워드 12개(각 50자), 최근 이슈 6개(각 450자)를 저장합니다.",
            requestBody = @io.swagger.v3.oas.annotations.parameters.RequestBody(
            required = true, content = @Content(schema = @Schema(implementation = ApplicationService.CreateRequest.class))))
    @PostMapping(value = "/api/v1/applications", consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    public ObjectNode create(@RequestBody String body, Principal principal) {
        ApplicationService.CreateRequest request;
        try { request = JSON.readValue(body, ApplicationService.CreateRequest.class); }
        catch (RuntimeException exception) { throw invalid(); }
        return service.create(owner(principal), request);
    }

    @Operation(summary = "내 지원 기록 목록")
    @GetMapping("/api/v1/applications")
    public ObjectNode list(@RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size, Principal principal) {
        return service.list(owner(principal), page, size);
    }

    @Operation(summary = "내 지원 건 상세 및 가이드 기록")
    @GetMapping("/api/v1/applications/{id}")
    public ObjectNode detail(@PathVariable long id, Principal principal) {
        return service.detail(id, owner(principal));
    }

    @Operation(summary = "내 지원 입력 수정", description = "생략한 선택은 유지됩니다. 빈 배열로 해당 항목을 지울 수 있습니다.",
            requestBody = @io.swagger.v3.oas.annotations.parameters.RequestBody(
            required = true, content = @Content(schema = @Schema(implementation = ApplicationService.PatchRequest.class))))
    @PatchMapping(value = "/api/v1/applications/{id}", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ObjectNode patch(@PathVariable long id, @RequestBody String body, Principal principal) {
        JsonNode node;
        try { node = JSON.readTree(body); }
        catch (RuntimeException exception) { throw invalid(); }
        if (!(node instanceof ObjectNode object)) throw invalid();
        ApplicationService.PatchRequest request;
        try { request = JSON.treeToValue(object, ApplicationService.PatchRequest.class); }
        catch (RuntimeException exception) { throw invalid(); }
        return service.patch(id, owner(principal), request, object.propertyNames());
    }

    @Operation(summary = "내 지원 건 및 연결 가이드 삭제")
    @DeleteMapping("/api/v1/applications/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable long id, Principal principal) { service.delete(id, owner(principal)); }

    @Operation(summary = "내 가이드 삭제")
    @DeleteMapping("/api/v1/guides/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteGuide(@PathVariable long id, Principal principal) { service.deleteGuide(id, owner(principal)); }

    private static long owner(Principal principal) { return Long.parseLong(principal.getName()); }
    private static GuideGenerationException invalid() { return new GuideGenerationException("ERR_INVALID_INPUT", "Invalid application JSON."); }
}
