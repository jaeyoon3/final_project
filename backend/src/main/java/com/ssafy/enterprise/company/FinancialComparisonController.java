package com.ssafy.enterprise.company;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

@RestController
@RequestMapping(value = "/api/v1/companies/{companyId}/financials", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "기업 재무")
@ApiResponses({
        @ApiResponse(responseCode = "400", description = "유효하지 않은 기업 ID", content = @Content(schema = @Schema(implementation = CompanySearchController.ApiError.class))),
        @ApiResponse(responseCode = "404", description = "기업을 찾을 수 없음", content = @Content(schema = @Schema(implementation = CompanySearchController.ApiError.class)))
})
public class FinancialComparisonController {
    private final FinancialComparisonService service;

    FinancialComparisonController(FinancialComparisonService service) { this.service = service; }

    @GetMapping
    @Operation(operationId = "getCompanyFinancials", summary = "보관된 연간 재무 비교 조회")
    public FinancialComparisonService.View get(@PathVariable long companyId) {
        requirePositive(companyId);
        return requireCompany(service.get(companyId));
    }

    @PostMapping("/refresh")
    @Operation(operationId = "refreshCompanyFinancials", summary = "OpenDART 두 사업연도의 매출·영업이익 비교",
            description = "현재 연도부터 최근 3년에 제출된 최신 사업연도를 찾고 바로 전 사업연도와 비교합니다. "
                    + "같은 연결·별도 범위, 통화, 연속된 연간 기간에서만 증감을 계산합니다. 24시간 안의 성공본은 캐시에서 반환합니다.")
    public FinancialComparisonService.View refresh(@PathVariable long companyId) {
        requirePositive(companyId);
        return requireCompany(service.refresh(companyId));
    }

    private static void requirePositive(long companyId) {
        if (companyId <= 0) throw new InvalidId();
    }

    private static FinancialComparisonService.View requireCompany(FinancialComparisonService.View result) {
        if (result == null) throw new MissingCompany();
        return result;
    }

    @ExceptionHandler({InvalidId.class, MethodArgumentTypeMismatchException.class})
    public ResponseEntity<CompanySearchController.ApiError> invalidId() {
        return ResponseEntity.badRequest().body(new CompanySearchController.ApiError(
                "ERR_INVALID_INPUT", "유효한 기업 ID를 입력하세요.", "companyId", false));
    }

    @ExceptionHandler(MissingCompany.class)
    public ResponseEntity<CompanySearchController.ApiError> notFound() {
        return ResponseEntity.status(404).body(new CompanySearchController.ApiError(
                "ERR_NOT_FOUND", "기업을 찾을 수 없습니다.", null, false));
    }

    private static final class InvalidId extends RuntimeException {}
    private static final class MissingCompany extends RuntimeException {}
}
