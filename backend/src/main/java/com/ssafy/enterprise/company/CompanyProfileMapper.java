package com.ssafy.enterprise.company;

import java.time.LocalDateTime;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

@Mapper
public interface CompanyProfileMapper {
    record Target(long companyId, String corpCode, String name) {}
    record State(Long dartSourceId, Long fscSourceId, LocalDateTime lastAttemptAt, String dartStatus, String fscStatus) {}
    record Source(long sourceId, String sourceUrl, LocalDateTime fetchedAt, String profileJson) {}

    String TARGET = "SELECT company_id, corp_code, name FROM companies WHERE company_id=#{companyId}";

    @Select(TARGET)
    Target target(long companyId);

    @Select(TARGET + " FOR UPDATE")
    Target lock(long companyId);

    @Select("SELECT dart_source_id,fsc_source_id,last_attempt_at,dart_status,fsc_status FROM company_profile_state WHERE company_id=#{companyId}")
    State state(long companyId);

    @Select("""
            SELECT source_id,source_url,fetched_at, CAST(structured_data AS CHAR CHARACTER SET utf8mb4) AS profile_json
            FROM company_sources WHERE company_id=#{companyId} AND source_id=#{sourceId} AND source_type=#{type}
            """)
    Source source(long companyId, long sourceId, String type);

    @Insert("""
            INSERT INTO company_sources(company_id,source_type,source_subtype,external_key,title,source_url,structured_data,
                                        process_status,processed_at)
            VALUES (#{companyId}, #{type}, 'COMPANY_OVERVIEW', #{key}, #{title}, #{url}, #{profile}, 'DONE', CURRENT_TIMESTAMP)
            ON DUPLICATE KEY UPDATE source_id=company_sources.source_id
            """)
    void saveSource(long companyId, String type, String key, String title, String url, String profile);

    @Select("SELECT source_id FROM company_sources WHERE company_id=#{companyId} AND source_type=#{type} AND external_key=#{key}")
    long sourceId(long companyId, String type, String key);

    @Update("""
            UPDATE companies SET address=COALESCE(#{address},address),homepage=COALESCE(#{homepage},homepage),
                                 industry_code=COALESCE(#{industryCode},industry_code)
            WHERE company_id=#{companyId}
            """)
    void updateDirectory(long companyId, String address, String homepage, String industryCode);

    @Insert("""
            INSERT INTO company_profile_state(company_id,dart_source_id,fsc_source_id,last_attempt_at,dart_status,fsc_status)
            VALUES (#{companyId},#{state.dartSourceId},#{state.fscSourceId},#{state.lastAttemptAt},#{state.dartStatus},#{state.fscStatus})
            ON DUPLICATE KEY UPDATE dart_source_id=#{state.dartSourceId},fsc_source_id=#{state.fscSourceId},
                      last_attempt_at=#{state.lastAttemptAt},dart_status=#{state.dartStatus},fsc_status=#{state.fscStatus}
            """)
    void saveState(long companyId, State state);
}
