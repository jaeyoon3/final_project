package com.ssafy.enterprise.company;

import com.ssafy.enterprise.company.DisclosureBriefStore.Key;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
interface DisclosureBriefMapper {
    record Row(String receipts, String result) {}

    @Select("""
            SELECT reviewed_receipts AS receipts, result_json AS result FROM company_disclosure_briefs
             WHERE company_id=#{companyId} AND calendar_year=#{year} AND focus=#{focus}
               AND model=#{model} AND prompt_version=#{version} AND source_hash=#{sourceHash}
            """)
    Row find(Key key);

    // A concurrent completion or retry must preserve the first verified snapshot.
    @Insert("""
            INSERT INTO company_disclosure_briefs
                (company_id, calendar_year, focus, model, prompt_version, source_hash, reviewed_receipts, result_json)
            VALUES (#{key.companyId}, #{key.year}, #{key.focus}, #{key.model}, #{key.version}, #{key.sourceHash},
                    #{receipts}, #{result})
            ON DUPLICATE KEY UPDATE result_json=result_json
            """)
    void save(@Param("key") Key key, @Param("receipts") String receipts, @Param("result") String result);
}
