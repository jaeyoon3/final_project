package com.ssafy.enterprise.company;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
interface DisclosureChangeMapper {
    record Key(long companyId, int year, String hash, String version) {}

    @Select("""
            SELECT result_json FROM company_disclosure_changes
             WHERE company_id=#{companyId} AND calendar_year=#{year}
               AND input_hash=#{hash} AND algorithm_version=#{version}
            """)
    String find(Key key);

    @Select("""
            SELECT EXISTS(SELECT 1 FROM company_disclosure_changes
                WHERE company_id=#{companyId} AND calendar_year=#{year} AND algorithm_version=#{version})
            """)
    boolean hasHistory(@Param("companyId") long companyId, @Param("year") int year, @Param("version") String version);

    // A retry, including another instance completing concurrently, cannot overwrite a verified version.
    @Insert("""
            INSERT INTO company_disclosure_changes
                (company_id, calendar_year, input_hash, algorithm_version, result_json)
            VALUES (#{key.companyId}, #{key.year}, #{key.hash}, #{key.version}, #{result})
            ON DUPLICATE KEY UPDATE result_json=result_json
            """)
    void save(@Param("key") Key key, @Param("result") String result);
}
