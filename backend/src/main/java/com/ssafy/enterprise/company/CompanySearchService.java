package com.ssafy.enterprise.company;

import java.util.List;
import io.swagger.v3.oas.annotations.media.Schema;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class CompanySearchService {
    public record Page(List<CompanyMapper.Company> items, int page, int size, long totalElements) {}
    public record ScrollPage(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<CompanyMapper.Company> items,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean hasNext,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED, types = {"string", "null"},
                    description = "다음 요청에 넣을 커서. 마지막 묶음과 빈 결과에서는 null입니다.")
            String nextCursor) {}

    private final CompanyMapper mapper;
    private final CompanySearchCursor cursors;

    CompanySearchService(CompanyMapper mapper, CompanySearchCursor cursors) {
        this.mapper = mapper;
        this.cursors = cursors;
    }

    @Transactional(readOnly = true)
    public Page search(CompanyMapper.Filter filter, int page, int size) {
        return new Page(mapper.search(filter, (long) page * size, size), page, size, mapper.count(filter));
    }

    @Transactional(readOnly = true)
    public ScrollPage scroll(CompanyMapper.Filter filter, int size, String cursor) {
        var after = cursor == null ? null : cursors.decode(cursor, filter, size);
        var rows = mapper.scroll(filter, after, size + 1);
        if (rows.size() <= size) return new ScrollPage(rows, false, null);
        var page = rows.subList(0, size);
        return new ScrollPage(page, true, cursors.encode(page.getLast(), filter, size));
    }
}
