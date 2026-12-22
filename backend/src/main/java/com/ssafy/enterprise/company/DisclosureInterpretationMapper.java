package com.ssafy.enterprise.company;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
interface DisclosureInterpretationMapper {
    record Key(long companyId, String previous, String current, String model, String version, String hash) {}

    @Select("""
            SELECT result_json FROM company_disclosure_interpretations
             WHERE company_id=#{companyId} AND previous_rcept_no=#{previous} AND current_rcept_no=#{current}
               AND model=#{model} AND prompt_version=#{version} AND evidence_hash=#{hash}
            """)
    String find(Key key);

    // Keep the first validated answer even if two different servers publish concurrently.
    @Insert("""
            INSERT INTO company_disclosure_interpretations
                (company_id, previous_rcept_no, current_rcept_no, model, prompt_version, evidence_hash, result_json)
            VALUES (#{key.companyId}, #{key.previous}, #{key.current}, #{key.model}, #{key.version}, #{key.hash}, #{result})
            ON DUPLICATE KEY UPDATE result_json=result_json
            """)
    void save(@Param("key") Key key, @Param("result") String result);
}
