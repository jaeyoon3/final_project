package com.ssafy.enterprise.company;

import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class CompanySearchService {
    public record Page(List<CompanyMapper.Company> items, int page, int size, long totalElements) {}

    private final CompanyMapper mapper;

    public CompanySearchService(CompanyMapper mapper) {
        this.mapper = mapper;
    }

    @Transactional(readOnly = true)
    public Page search(CompanyMapper.Filter filter, int page, int size) {
        return new Page(mapper.search(filter, (long) page * size, size), page, size, mapper.count(filter));
    }
}
