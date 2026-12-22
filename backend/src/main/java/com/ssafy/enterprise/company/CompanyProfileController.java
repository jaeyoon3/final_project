package com.ssafy.enterprise.company;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

@RestController
@RequestMapping(value = "/api/v1/companies/{companyId}/profile", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "기업")
@ApiResponses({
        @ApiResponse(responseCode = "400", description = "유효하지 않은 기업 ID", content = @Content(schema = @Schema(implementation = CompanySearchController.ApiError.class))),
        @ApiResponse(responseCode = "404", description = "기업을 찾을 수 없음", content = @Content(schema = @Schema(implementation = CompanySearchController.ApiError.class)))
})
public class CompanyProfileController {
    private final CompanyProfileService service;

    CompanyProfileController(CompanyProfileService service) { this.service = service; }

    @GetMapping
    @Operation(operationId = "getCompanyProfile", summary = "저장된 법인 개황·금융위 출처 조회",
            description = "마지막 수집 시도의 기관별 상태와 각 기관의 마지막 성공본을 조회합니다.")
    public CompanyProfileService.View get(@PathVariable long companyId) {
        return found(service.get(valid(companyId)));
    }

    @PostMapping("/refresh")
    @Operation(operationId = "refreshCompanyProfile", summary = "OpenDART 기업개황과 금융위 기업기본정보 갱신",
            description = "DART 법인등록번호 13자리로 금융위 자료를 대조합니다. 후보가 일치하지 않거나 여러 건이면 마지막 성공본과 시도 결과를 함께 표시합니다.")
    public CompanyProfileService.View refresh(@PathVariable long companyId) {
        return found(service.refresh(valid(companyId)));
    }

    private long valid(long id) {
        if (id < 1) throw new InvalidId();
        return id;
    }

    private CompanyProfileService.View found(CompanyProfileService.View view) {
        if (view == null) throw new MissingCompany();
        return view;
    }

    @ExceptionHandler({InvalidId.class, MethodArgumentTypeMismatchException.class})
    ResponseEntity<CompanySearchController.ApiError> invalid() {
        return ResponseEntity.badRequest().body(new CompanySearchController.ApiError("ERR_INVALID_INPUT", "기업 ID를 확인해 주세요.", "companyId", false));
    }

    @ExceptionHandler(MissingCompany.class)
    ResponseEntity<CompanySearchController.ApiError> missing() {
        return ResponseEntity.status(404).body(new CompanySearchController.ApiError("ERR_NOT_FOUND", "기업을 찾을 수 없습니다.", null, false));
    }

    private static final class InvalidId extends RuntimeException {}
    private static final class MissingCompany extends RuntimeException {}
}
