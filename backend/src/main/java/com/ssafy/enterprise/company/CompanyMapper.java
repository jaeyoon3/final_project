package com.ssafy.enterprise.company;

import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface CompanyMapper {
    record Entry(String corpCode, String name) {}
    record Company(long companyId, String name, String corpCode, String address,
                   String industryCode, String homepage) {}
    record Filter(String keyword, String region, String infoType) {
        public String getCompactKeyword() { return CompanySearchKeyword.compact(keyword); }
        public List<String> getPhoneticKeywords() { return CompanySearchKeyword.phoneticVariants(getCompactKeyword()); }
    }
    record SearchAfter(String name, long companyId) {}

    void upsert(@Param("rows") List<Entry> rows);
    List<Company> search(@Param("filter") Filter filter, @Param("offset") long offset, @Param("size") int size);
    List<Company> scroll(@Param("filter") Filter filter, @Param("after") SearchAfter after, @Param("limit") int limit);
    long count(@Param("filter") Filter filter);
}
