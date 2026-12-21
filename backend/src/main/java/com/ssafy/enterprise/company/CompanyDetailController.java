package com.ssafy.enterprise.company;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.util.List;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

@RestController
@RequestMapping("/api/v1/companies")
@Tag(name = "기업")
@ApiResponses({
        @ApiResponse(responseCode = "400", description = "경로 ID 또는 요청 옵션이 유효하지 않음",
                content = @Content(mediaType = "application/json", schema = @Schema(implementation = CompanySearchController.ApiError.class))),
        @ApiResponse(responseCode = "404", description = "해당 기업 또는 해당 기업에 저장된 공시 원문이 없음",
                content = @Content(mediaType = "application/json", schema = @Schema(implementation = CompanySearchController.ApiError.class)))
})
public class CompanyDetailController {
    private static final MediaType UTF8_TEXT = new MediaType("text", "plain", StandardCharsets.UTF_8);
    private final CompanyDetailService service;
    private final CompanyRefreshService refreshService;

    private final CompanyDisclosureComparisonService comparisons;

    public CompanyDetailController(CompanyDetailService service, CompanyRefreshService refreshService,
                                   CompanyDisclosureComparisonService comparisons) {
        this.service = service;
        this.refreshService = refreshService;
        this.comparisons = comparisons;
    }

    @GetMapping(value = "/{companyId}", produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(operationId = "getCompany", summary = "기업 상세와 저장된 공시 조회",
            description = "검색 결과의 companyId를 입력하세요. disclosures에서 접수번호, 사업 내용 발췌와 저장된 원문 경로를 확인할 수 있습니다.",
            responses = @ApiResponse(responseCode = "200", description = "저장된 기업 상세와 최근 공시 최대 20건", useReturnTypeSchema = true))
    public CompanyDetailService.Detail company(
            @Parameter(description = "검색 결과의 내부 기업 ID", schema = @Schema(type = "integer", format = "int64", minimum = "1"))
            @PathVariable long companyId) {
        requirePositive(companyId, "companyId");
        var detail = service.detail(companyId);
        if (detail == null) throw new MissingData("기업을 찾을 수 없습니다.");
        return detail;
    }

    @PostMapping(value = "/{companyId}/refresh", produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(operationId = "refreshCompany", summary = "기업 공시 자료 갱신",
            description = "최근 2년의 OpenDART 사업·반기·분기보고서와 본문 정정을 확인합니다. 성공 후 24시간 동안 CACHED를 반환하고 "
                    + "공급처 오류는 FAILED와 마지막 성공 시각·출처·저장 내용을 함께 반환합니다.",
            responses = {
                @ApiResponse(responseCode = "200", description = "갱신·캐시·공급처 실패 결과를 포함한 기업 상세", useReturnTypeSchema = true),
                @ApiResponse(responseCode = "429", description = "서버의 동시 수집 한도 초과. Retry-After 뒤 재시도",
                        content = @Content(mediaType = "application/json", schema = @Schema(implementation = CompanySearchController.ApiError.class))),
                @ApiResponse(responseCode = "503", description = "이미 실행 중인 갱신의 결과를 기다릴 수 없음",
                        content = @Content(mediaType = "application/json", schema = @Schema(implementation = CompanySearchController.ApiError.class)))
            })
    public CompanyDetailService.Detail refresh(
            @Parameter(description = "검색 결과의 내부 기업 ID", schema = @Schema(type = "integer", format = "int64", minimum = "1"))
            @PathVariable long companyId) {
        requirePositive(companyId, "companyId");
        var detail = refreshService.refresh(companyId);
        if (detail == null) throw new MissingData("기업을 찾을 수 없습니다.");
        return detail;
    }

    public record CompanySelection(long companyId, String refreshStatus, String refreshErrorCode,
                                   OffsetDateTime lastCheckedAt, OffsetDateTime lastSuccessfulAt,
                                   String comparisonStatus, String comparisonErrorCode,
                                   CompanyDisclosureComparisonService.Comparison comparison) {}

    @PostMapping(value = "/{companyId}/select", produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(operationId = "selectCompany", summary = "검색에서 선택한 기업의 공시 요약·변경점 확인",
            description = "선택 시 최신 접수번호를 확인합니다. 첫 공시는 요약을 저장하고 새 공시는 서버의 직전 성공 요약과 비교합니다. "
                    + "같은 공시의 저장 결과를 재사용하고 수집 실패 시 마지막 성공 비교와 오류 상태를 반환합니다.",
            responses = {
                @ApiResponse(responseCode = "200", description = "최신 확인 결과와 저장된 공시 비교", useReturnTypeSchema = true),
                @ApiResponse(responseCode = "429", description = "서버 동시 수집 한도 초과", content = @Content(schema = @Schema(implementation = CompanySearchController.ApiError.class))),
                @ApiResponse(responseCode = "503", description = "동시 요청의 갱신 완료 대기 시간 초과", content = @Content(schema = @Schema(implementation = CompanySearchController.ApiError.class)))
            })
    public CompanySelection select(@PathVariable long companyId) {
        requirePositive(companyId, "companyId");
        var detail = refreshService.refreshOnSelection(companyId);
        if (detail == null) throw new MissingData("기업을 찾을 수 없습니다.");
        boolean collectionFailed = "FAILED".equals(detail.refreshStatus());
        var view = collectionFailed ? comparisons.get(companyId) : comparisons.refresh(companyId);
        if (view == null) throw new MissingData("기업을 찾을 수 없습니다.");
        return new CompanySelection(companyId, detail.refreshStatus(), detail.refreshErrorCode(),
                detail.lastCheckedAt(), detail.lastSuccessfulAt(), collectionFailed ? "SKIPPED" : view.status(),
                collectionFailed ? null : view.errorCode(), view.comparison());
    }

    @GetMapping(value = "/{companyId}/disclosure-comparisons", produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(operationId = "listDisclosureComparisons", summary = "기업의 저장된 공시 요약·비교 이력",
            responses = @ApiResponse(responseCode = "200", description = "최신 성공 결과부터 조회", useReturnTypeSchema = true))
    public List<CompanyDisclosureComparisonService.Version> comparisonHistory(@PathVariable long companyId) {
        requirePositive(companyId, "companyId");
        var history = comparisons.versions(companyId);
        if (history == null) throw new MissingData("기업을 찾을 수 없습니다.");
        return history;
    }

    @GetMapping(value = "/{companyId}/disclosure-comparisons/{comparisonId}", produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(operationId = "getDisclosureComparison", summary = "저장 당시의 공시 요약·변경점과 근거",
            responses = @ApiResponse(responseCode = "200", description = "공시 비교 고정본", useReturnTypeSchema = true))
    public CompanyDisclosureComparisonService.Comparison comparison(@PathVariable long companyId,
                                                                    @PathVariable long comparisonId) {
        requirePositive(companyId, "companyId");
        requirePositive(comparisonId, "comparisonId");
        var snapshot = comparisons.byId(companyId, comparisonId);
        if (snapshot == null) throw new MissingData("이 기업에 저장된 공시 비교를 찾을 수 없습니다.");
        return snapshot;
    }

    @GetMapping(value = "/{companyId}/disclosures/{sourceId}/original", produces = MediaType.TEXT_PLAIN_VALUE)
    @Operation(operationId = "getDisclosureOriginal", summary = "저장된 공시 원문 열기",
            description = "기업 상세의 sourceId를 입력하면 DB에 저장된 XML 전체를 받습니다. "
                    + "브라우저에서 텍스트로 읽으려면 originalUrl 뒤에 ?download=false를 붙이세요.",
            responses = @ApiResponse(responseCode = "200", description = "저장된 XML 원문의 UTF-8 바이트",
                    content = @Content(mediaType = "text/plain", schema = @Schema(type = "string", format = "binary"))))
    public ResponseEntity<byte[]> original(
            @Parameter(description = "공시를 보유한 내부 기업 ID", schema = @Schema(type = "integer", format = "int64", minimum = "1"))
            @PathVariable long companyId,
            @Parameter(description = "상세 응답 disclosures의 sourceId", schema = @Schema(type = "integer", format = "int64", minimum = "1"))
            @PathVariable long sourceId,
            @Parameter(description = "파일 다운로드(true) 또는 브라우저에서 텍스트 보기(false)")
            @RequestParam(defaultValue = "true") boolean download) {
        requirePositive(companyId, "companyId");
        requirePositive(sourceId, "sourceId");
        var original = service.original(companyId, sourceId);
        if (original == null) throw new MissingData("이 기업에 저장된 공시 원문을 찾을 수 없습니다.");
        var disposition = download ? ContentDisposition.attachment() : ContentDisposition.inline();
        return ResponseEntity.ok().contentType(UTF8_TEXT)
                .header("X-Content-Type-Options", "nosniff")
                .header(HttpHeaders.CONTENT_DISPOSITION, disposition.filename("disclosure-" + sourceId + ".xml").build().toString())
                .body(original.content());
    }

    private static void requirePositive(long id, String field) {
        if (id <= 0) throw new InvalidId(field);
    }

    @ExceptionHandler({InvalidId.class, MethodArgumentTypeMismatchException.class})
    public ResponseEntity<CompanySearchController.ApiError> invalidInput(Exception ex) {
        String field = ex instanceof MethodArgumentTypeMismatchException mismatch ? mismatch.getName() : ex.getMessage();
        return ResponseEntity.badRequest().contentType(MediaType.APPLICATION_JSON)
                .body(new CompanySearchController.ApiError("ERR_INVALID_INPUT", "입력값을 확인해 주세요.", field, false));
    }

    @ExceptionHandler(MissingData.class)
    public ResponseEntity<CompanySearchController.ApiError> notFound(MissingData ex) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND).contentType(MediaType.APPLICATION_JSON)
                .body(new CompanySearchController.ApiError("ERR_NOT_FOUND", ex.getMessage(), null, false));
    }

    @ExceptionHandler(CompanyRefreshService.RateLimited.class)
    public ResponseEntity<CompanySearchController.ApiError> rateLimited() {
        return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS).header(HttpHeaders.RETRY_AFTER, "5")
                .contentType(MediaType.APPLICATION_JSON)
                .body(new CompanySearchController.ApiError("ERR_RATE_LIMITED", "5초 후 다시 요청해 주세요.", null, true));
    }

    @ExceptionHandler(CompanyRefreshService.PendingRefresh.class)
    public ResponseEntity<CompanySearchController.ApiError> pending() {
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).contentType(MediaType.APPLICATION_JSON)
                .body(new CompanySearchController.ApiError("ERR_REFRESH_PENDING", "갱신 결과를 잠시 뒤 다시 확인하세요.", null, true));
    }

    private static final class InvalidId extends RuntimeException {
        InvalidId(String field) { super(field); }
    }

    private static final class MissingData extends RuntimeException {
        MissingData(String message) { super(message); }
    }
}
