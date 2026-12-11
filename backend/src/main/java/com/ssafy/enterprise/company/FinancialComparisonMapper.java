package com.ssafy.enterprise.company;

import java.time.LocalDateTime;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface FinancialComparisonMapper {
    record Company(long companyId, String corpCode) {}
    record Snapshot(long snapshotId, String snapshotHash, String comparisonJson, LocalDateTime checkedAt) {}

    @Select("SELECT company_id AS companyId, corp_code AS corpCode FROM companies WHERE company_id = #{id}")
    Company company(long id);

    @Select("SELECT company_id FROM companies WHERE company_id = #{id} FOR UPDATE")
    Long lockCompany(long id);

    @Select("""
            SELECT snapshot_id AS snapshotId, snapshot_hash AS snapshotHash, comparison_json AS comparisonJson,
                   checked_at AS checkedAt FROM company_financial_comparisons WHERE company_id = #{id}
            ORDER BY checked_at DESC, snapshot_id DESC LIMIT 1
            """)
    Snapshot latest(long id);

    @Insert("""
            INSERT INTO company_financial_comparisons (company_id, snapshot_hash, comparison_json, checked_at)
            VALUES (#{id}, #{hash}, #{payload}, #{at}) AS incoming
            ON DUPLICATE KEY UPDATE checked_at = GREATEST(company_financial_comparisons.checked_at, incoming.checked_at)
            """)
    void save(@Param("id") long id, @Param("hash") String hash, @Param("payload") String payload,
              @Param("at") LocalDateTime at);
}
