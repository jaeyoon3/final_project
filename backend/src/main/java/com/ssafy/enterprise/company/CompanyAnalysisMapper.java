package com.ssafy.enterprise.company;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

@Mapper
public interface CompanyAnalysisMapper {
    record Company(long companyId, String name, String corpCode) {}
    record Source(long sourceId, String title, String sourceUrl, String rceptNo, LocalDate publishedOn,
                  String locator, String quote, String sourceSha256) {}
    record Reservation(long analysisId, String ownerToken, LocalDateTime claimedAt, String resultJson) {}
    record Version(long companyAnalysisId, int version, LocalDate asOfDate) {}

    @Select("SELECT company_id AS companyId, name, corp_code AS corpCode FROM companies WHERE company_id=#{id} FOR UPDATE")
    Company lock(@Param("id") long id);

    @Select("SELECT EXISTS(SELECT 1 FROM companies WHERE company_id=#{id})")
    boolean exists(@Param("id") long id);

    @Select("""
            SELECT source_id AS sourceId, title, source_url AS sourceUrl, external_key AS rceptNo,
                   DATE(published_at) AS publishedOn, structured_data ->> '$.businessHeading' AS locator,
                   structured_data ->> '$.businessExcerpt' AS quote, structured_data ->> '$.sourceSha256' AS sourceSha256
            FROM company_sources WHERE company_id=#{id} AND source_type='DART_REPORT' AND OCTET_LENGTH(raw_data) > 0
              AND REGEXP_LIKE(external_key, '^[0-9]{14}$')
              AND BINARY source_url = CONCAT('https://dart.fss.or.kr/dsaf001/main.do?rcpNo=', external_key)
              AND title IS NOT NULL AND published_at IS NOT NULL
              AND CHAR_LENGTH(TRIM(structured_data ->> '$.businessHeading')) > 0
              AND CHAR_LENGTH(TRIM(structured_data ->> '$.businessExcerpt')) >= 12
            ORDER BY published_at DESC, external_key DESC LIMIT 5
            """)
    List<Source> sources(@Param("id") long id);

    @Select("""
            SELECT analysis_id AS analysisId, owner_token AS ownerToken, claimed_at AS claimedAt, result_json AS resultJson
            FROM company_analysis_versions WHERE company_id=#{id} AND input_hash=#{hash}
            """)
    Reservation byInput(@Param("id") long id, @Param("hash") String hash);

    @Insert("""
            INSERT INTO company_analysis_versions(company_id,input_hash,input_json,model,owner_token,claimed_at)
            VALUES(#{id},#{hash},#{input},#{model},#{token},#{now})
            """)
    void reserve(@Param("id") long id, @Param("hash") String hash, @Param("input") String input,
                 @Param("model") String model, @Param("token") String token, @Param("now") LocalDateTime now);

    @Update("UPDATE company_analysis_versions SET owner_token=#{token}, claimed_at=#{now} WHERE analysis_id=#{key} AND version_num IS NULL")
    void takeOver(@Param("key") long key, @Param("token") String token, @Param("now") LocalDateTime now);

    @Delete("DELETE FROM company_analysis_versions WHERE company_id=#{id} AND input_hash=#{hash} AND owner_token=#{token} AND version_num IS NULL")
    void abandon(@Param("id") long id, @Param("hash") String hash, @Param("token") String token);

    @Select("SELECT COALESCE(MAX(version_num),0)+1 FROM company_analysis_versions WHERE company_id=#{id}")
    int nextVersion(@Param("id") long id);

    @Update("""
            UPDATE company_analysis_versions SET version_num=#{version},result_json=#{result},owner_token=NULL
            WHERE analysis_id=#{key} AND owner_token=#{token} AND version_num IS NULL
            """)
    int publish(@Param("key") long key, @Param("version") int version, @Param("token") String token,
                @Param("result") String result);

    @Update("UPDATE companies SET analysis_json=#{result},analysis_status='COMPLETED',analyzed_at=#{now} WHERE company_id=#{id}")
    void updateLatest(@Param("id") long id,@Param("result") String result,@Param("now") LocalDateTime now);

    @Select("""
            SELECT analysis_id AS companyAnalysisId,version_num AS version,
                   CAST(result_json ->> '$.asOfDate' AS DATE) AS asOfDate
            FROM company_analysis_versions WHERE company_id=#{id} AND version_num IS NOT NULL ORDER BY version_num DESC
            """)
    List<Version> versions(@Param("id") long id);

    @Select("SELECT result_json FROM company_analysis_versions WHERE company_id=#{id} AND version_num=#{version}")
    String version(@Param("id") long id,@Param("version") int version);
}
