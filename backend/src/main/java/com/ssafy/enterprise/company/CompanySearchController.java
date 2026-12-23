package com.ssafy.enterprise.company;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

@RestController
@RequestMapping("/api/v1/companies")
@Tag(name = "기업", description = "OpenDART 기업 검색, 기업 상세와 저장된 공시 원문 조회")
public class CompanySearchController {
    private static final Set<String> REGIONS = Set.of("11", "26", "27", "28", "29", "30",
            "31", "36", "41", "43", "44", "46", "47", "48", "50", "51", "52");
    private static final Set<String> TYPES = Set.of("PROFILE", "DISCLOSURE", "NEWS");

    private final CompanySearchService service;

    public CompanySearchController(CompanySearchService service) {
        this.service = service;
    }

    public record ApiError(String code, String message, String field, boolean retryable) {}

    @GetMapping
    @Operation(operationId = "searchCompanies", summary = "기업 검색",
            description = "회사명 부분 일치, 공백·대소문자 정규화, 영문 약칭의 한글 발음 또는 DART 고유번호 8자리 일치로 로컬 DB를 검색합니다. 결과에서 법인을 선택하면 같은 companyId로 POST /select를 호출해 최신 공시와 이전 저장본을 비교하세요.",
            parameters = {
                @Parameter(name = "keyword", description = "회사명, 영문 약칭 포함(예: 삼성SDS) 또는 DART 고유번호 8자리", schema = @Schema(maxLength = 200)),
                @Parameter(name = "region", description = "두 자리 시·도 코드"),
                @Parameter(name = "infoType", description = "보유 자료 유형",
                        schema = @Schema(allowableValues = {"PROFILE", "DISCLOSURE", "NEWS"})),
                @Parameter(name = "page", description = "페이지 번호 (0부터 시작)",
                        schema = @Schema(type = "integer", format = "int32", minimum = "0", defaultValue = "0")),
                @Parameter(name = "size", description = "페이지당 기업 수",
                        schema = @Schema(type = "integer", format = "int32", minimum = "1", maximum = "100", defaultValue = "20"))
            },
            responses = {
                @ApiResponse(responseCode = "200", description = "검색 결과와 전체 기업 수", useReturnTypeSchema = true),
                @ApiResponse(responseCode = "400", description = "검색어·필터·페이지 입력 오류",
                        content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiError.class)))
            })
    public CompanySearchService.Page search(@RequestParam(defaultValue = "") String keyword,
                       @RequestParam(required = false) String region,
                       @RequestParam(required = false) String infoType,
                       @RequestParam(defaultValue = "0") int page,
                       @RequestParam(defaultValue = "20") int size) {
        String term = normalizeKeyword(keyword);
        if (page < 0) throw new InvalidField("page");
        return service.search(filter(term, region, infoType, size), page, size);
    }

    @GetMapping("/scroll")
    @Operation(operationId = "scrollCompanies", summary = "기업 검색 이어보기",
            description = "첫 요청은 cursor를 생략합니다. 더 보려면 같은 검색어·지역·자료 유형·size와 nextCursor를 전달하세요. "
                    + "기업명과 ID 순서로 이어 읽으며 전체 건수는 계산하지 않습니다. 커서 오류 시 첫 요청부터 다시 시작하세요.",
            responses = {
                @ApiResponse(responseCode = "200", description = "기업 목록과 다음 커서", useReturnTypeSchema = true),
                @ApiResponse(responseCode = "400", description = "검색 조건이나 커서 오류",
                        content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiError.class)))
            })
    public CompanySearchService.ScrollPage scroll(
            @Parameter(description = "회사명 부분 일치와 영문 약칭 검색 또는 DART 고유번호 8자리", schema = @Schema(maxLength = 200))
            @RequestParam(defaultValue = "") String keyword,
            @Parameter(description = "두 자리 시·도 코드") @RequestParam(required = false) String region,
            @Parameter(description = "보유 자료 유형", schema = @Schema(allowableValues = {"PROFILE", "DISCLOSURE", "NEWS"}))
            @RequestParam(required = false) String infoType,
            @Parameter(description = "한 번에 읽을 기업 수", schema = @Schema(minimum = "1", maximum = "100"))
            @RequestParam(defaultValue = "20") int size,
            @Parameter(description = "직전 응답의 nextCursor", schema = @Schema(maxLength = CompanySearchCursor.MAX_LENGTH))
            @RequestParam(required = false) String cursor) {
        return service.scroll(filter(normalizeKeyword(keyword), region, infoType, size), size, cursor);
    }

    private String normalizeKeyword(String keyword) {
        String term = keyword.strip();
        if (term.codePointCount(0, term.length()) > 200) throw new InvalidField("keyword");
        return term;
    }

    private CompanyMapper.Filter filter(String term, String region, String infoType, int size) {
        if (size < 1 || size > 100) throw new InvalidField("size");
        if (region != null && !REGIONS.contains(region)) throw new InvalidField("region");
        if (infoType != null && !TYPES.contains(infoType)) throw new InvalidField("infoType");
        return new CompanyMapper.Filter(term, region, infoType);
    }

    private static class InvalidField extends RuntimeException {
        InvalidField(String field) { super(field); }
    }

    @ExceptionHandler({InvalidField.class, CompanySearchCursor.InvalidCursor.class, MethodArgumentTypeMismatchException.class})
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public ApiError invalidInput(Exception ex) {
        String field = ex instanceof MethodArgumentTypeMismatchException mismatch ? mismatch.getName() : ex.getMessage();
        return new ApiError("ERR_INVALID_INPUT", "검색 조건을 확인해 주세요.", field, false);
    }
}
