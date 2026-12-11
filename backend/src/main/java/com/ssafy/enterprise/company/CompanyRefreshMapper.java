package com.ssafy.enterprise.company;

import java.time.LocalDateTime;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

@Mapper
public interface CompanyRefreshMapper {
    record Target(long companyId, String corpCode) {}
    record State(String lastStatus, LocalDateTime lastCheckedAt, LocalDateTime lastSuccessfulAt,
                 String activeToken, LocalDateTime claimedAt) {}

    @Select("SELECT company_id AS companyId, corp_code AS corpCode FROM companies WHERE company_id=#{id} FOR UPDATE")
    Target lockCompany(@Param("id") long id);

    @Select("""
            SELECT last_status AS lastStatus, last_checked_at AS lastCheckedAt,
                   last_successful_at AS lastSuccessfulAt, active_token AS activeToken, claimed_at AS claimedAt
            FROM company_refresh_state WHERE company_id=#{id}
            """)
    State state(@Param("id") long id);

    @Insert("""
            INSERT INTO company_refresh_state (company_id, active_token, claimed_at)
            VALUES (#{id}, #{token}, #{now}) AS incoming
            ON DUPLICATE KEY UPDATE active_token=incoming.active_token, claimed_at=incoming.claimed_at
            """)
    void claim(@Param("id") long id, @Param("token") String token, @Param("now") LocalDateTime now);

    @Update("""
            UPDATE company_refresh_state
            SET last_status=#{status}, last_error_code=#{errorCode}, last_checked_at=#{now},
                last_successful_at=CASE WHEN #{status}='FAILED' THEN last_successful_at ELSE #{now} END,
                active_token=NULL, claimed_at=NULL
            WHERE company_id=#{id} AND active_token=#{token}
            """)
    int finish(@Param("id") long id, @Param("token") String token, @Param("status") String status,
               @Param("now") LocalDateTime now, @Param("errorCode") String errorCode);

    @Update("UPDATE companies SET last_collected_at=#{now} WHERE company_id=#{id}")
    void markCollected(@Param("id") long id, @Param("now") LocalDateTime now);
}
