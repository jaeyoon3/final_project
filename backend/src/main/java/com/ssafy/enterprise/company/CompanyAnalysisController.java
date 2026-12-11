package com.ssafy.enterprise.company;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import org.springframework.http.HttpStatus;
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
@RequestMapping(value = "/api/v1/companies/{companyId}/analyses", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "기업")
@ApiResponses({
        @ApiResponse(responseCode = "400", description = "경로 ID 오류", content = @Content(schema = @Schema(implementation = CompanySearchController.ApiError.class))),
        @ApiResponse(responseCode = "404", description = "기업 또는 분석 버전 없음", content = @Content(schema = @Schema(implementation = CompanySearchController.ApiError.class)))
})
public class CompanyAnalysisController {
    private final CompanyAnalysisService service;

    CompanyAnalysisController(CompanyAnalysisService service) { this.service = service; }

    @GetMapping
    @Operation(operationId = "listCompanyAnalyses", summary = "저장된 기업 분석 버전 목록")
    public List<CompanyAnalysisMapper.Version> versions(@PathVariable long companyId) {
        requirePositive(companyId);
        return service.versions(companyId);
    }

    @GetMapping("/{version}")
    @Operation(operationId = "getCompanyAnalysis", summary = "특정 버전의 분석·인용문·재무 수치 조회")
    public CompanyAnalysisService.Analysis version(@PathVariable long companyId, @PathVariable int version) {
        requirePositive(companyId);
        requirePositive(version);
        return service.version(companyId, version);
    }

    @PostMapping
    @Operation(operationId = "generateCompanyAnalysis", summary = "저장된 사업보고서로 기업 분석 생성",
            description = "GMS가 고른 사업보고서 발췌를 저장 자료에서 대조합니다. 같은 입력·모델·프롬프트로 만든 버전이 있으면 재사용합니다.",
            responses = {
                @ApiResponse(responseCode = "201", description = "분석 버전 생성", useReturnTypeSchema = true),
                @ApiResponse(responseCode = "200", description = "동일 입력의 기존 버전", useReturnTypeSchema = true),
                @ApiResponse(responseCode = "409", description = "같은 입력 생성 중 또는 생성 중 입력 변경", content = @Content(schema = @Schema(implementation = CompanySearchController.ApiError.class))),
                @ApiResponse(responseCode = "422", description = "분석할 사업보고서가 없음", content = @Content(schema = @Schema(implementation = CompanySearchController.ApiError.class))),
                @ApiResponse(responseCode = "502", description = "인용 검증 실패", content = @Content(schema = @Schema(implementation = CompanySearchController.ApiError.class))),
                @ApiResponse(responseCode = "503", description = "GMS 요청 실패", content = @Content(schema = @Schema(implementation = CompanySearchController.ApiError.class)))
            })
    public ResponseEntity<CompanyAnalysisService.Analysis> generate(@PathVariable long companyId) {
        requirePositive(companyId);
        var result = service.generate(companyId);
        return ResponseEntity.status(result.created() ? HttpStatus.CREATED : HttpStatus.OK).body(result.analysis());
    }

    private static void requirePositive(long value) {
        if (value < 1) throw new CompanyAnalysisFailure(HttpStatus.BAD_REQUEST, "ERR_INVALID_INPUT",
                "양의 정수를 입력해 주세요.", false);
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    ResponseEntity<CompanySearchController.ApiError> invalid(MethodArgumentTypeMismatchException ex) {
        return ResponseEntity.badRequest().body(new CompanySearchController.ApiError(
                "ERR_INVALID_INPUT", "양의 정수를 입력해 주세요.", ex.getName(), false));
    }

    @ExceptionHandler(CompanyAnalysisFailure.class)
    ResponseEntity<CompanySearchController.ApiError> failure(CompanyAnalysisFailure failure) {
        return ResponseEntity.status(failure.status).body(new CompanySearchController.ApiError(
                failure.code, failure.getMessage(), null, failure.retryable));
    }
}
