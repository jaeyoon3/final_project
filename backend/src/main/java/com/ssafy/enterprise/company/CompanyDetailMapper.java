package com.ssafy.enterprise.company;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface CompanyDetailMapper {
    record CompanyRow(long companyId, String name, String corpCode, String address, String industryCode,
                      String homepage, boolean hasProfile, String analysisJson, LocalDateTime lastSuccessfulAt,
                      String lastStatus, LocalDateTime lastCheckedAt, String lastErrorCode, String financialStatus) {}
    record ReportRow(long sourceId, String rceptNo, String title, LocalDate publishedOn, String sourceUrl,
                     String businessHeading, String businessExcerpt, boolean hasOriginal) {}
    record Original(byte[] content) {}

    @Select("""
            SELECT c.company_id AS companyId, c.name, c.corp_code AS corpCode, c.address,
                   c.industry_code AS industryCode, c.homepage,
                   (NULLIF(c.address, '') IS NOT NULL OR NULLIF(c.homepage, '') IS NOT NULL
                    OR NULLIF(c.industry_code, '') IS NOT NULL OR EXISTS (
                        SELECT 1 FROM company_sources s WHERE s.company_id = c.company_id
                          AND s.source_type IN ('DART_PROFILE', 'FSC_PROFILE'))) AS hasProfile,
                   c.analysis_json AS analysisJson, COALESCE(r.last_successful_at, c.last_collected_at) AS lastSuccessfulAt,
                   COALESCE(r.last_status, 'NOT_CHECKED') AS lastStatus, r.last_checked_at AS lastCheckedAt,
                   r.last_error_code AS lastErrorCode,
                   (SELECT f.comparison_json ->> '$.status'
                      FROM company_financial_comparisons f WHERE f.company_id = c.company_id
                      ORDER BY f.checked_at DESC, f.snapshot_id DESC LIMIT 1) AS financialStatus
            FROM companies c LEFT JOIN company_refresh_state r ON r.company_id=c.company_id
            WHERE c.company_id = #{companyId}
            """)
    CompanyRow company(@Param("companyId") long companyId);

    @Select("""
            SELECT source_id AS sourceId, external_key AS rceptNo, title, DATE(published_at) AS publishedOn,
                   source_url AS sourceUrl, structured_data ->> '$.businessHeading' AS businessHeading,
                   structured_data ->> '$.businessExcerpt' AS businessExcerpt,
                   COALESCE(OCTET_LENGTH(raw_data), 0) > 0 AS hasOriginal
            FROM company_sources
            WHERE company_id = #{companyId} AND source_type = 'DART_REPORT'
            ORDER BY published_at DESC, external_key DESC LIMIT 20
            """)
    List<ReportRow> disclosures(@Param("companyId") long companyId);

    @Select("""
            SELECT CAST(raw_data AS BINARY) AS content
            FROM company_sources
            WHERE company_id = #{companyId} AND source_id = #{sourceId} AND source_type = 'DART_REPORT'
              AND OCTET_LENGTH(raw_data) > 0
            """)
    Original original(@Param("companyId") long companyId, @Param("sourceId") long sourceId);
}
