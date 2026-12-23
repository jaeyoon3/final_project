package com.ssafy.enterprise.company;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
interface DeepComparisonMapper {
    record Key(long companyId, String previous, String current, String model, String version, String hash) {}

    // This prefix lookup can skip a missing pair without fetching the two report bodies.
    @Select("""
            SELECT EXISTS(SELECT 1 FROM company_disclosure_deep_comparisons
                WHERE company_id=#{companyId} AND previous_rcept_no=#{previous} AND current_rcept_no=#{current}
                  AND model=#{model} AND prompt_version=#{version})
            """)
    boolean exists(@Param("companyId") long companyId, @Param("previous") String previous,
                   @Param("current") String current, @Param("model") String model, @Param("version") String version);

    @Select("""
            SELECT result_json FROM company_disclosure_deep_comparisons
             WHERE company_id=#{companyId} AND previous_rcept_no=#{previous} AND current_rcept_no=#{current}
               AND model=#{model} AND prompt_version=#{version} AND evidence_hash=#{hash}
            """)
    String find(Key key);

    // A concurrent writer cannot replace an already verified result, including [].
    @Insert("""
            INSERT INTO company_disclosure_deep_comparisons
                (company_id, previous_rcept_no, current_rcept_no, model, prompt_version, evidence_hash, result_json)
            VALUES (#{key.companyId}, #{key.previous}, #{key.current}, #{key.model}, #{key.version}, #{key.hash}, #{result})
            ON DUPLICATE KEY UPDATE result_json=result_json
            """)
    void save(@Param("key") Key key, @Param("result") String result);
}
