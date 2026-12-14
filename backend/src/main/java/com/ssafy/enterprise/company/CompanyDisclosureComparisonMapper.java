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
interface CompanyDisclosureComparisonMapper {
    record Filing(long sourceId, Long previousSourceId, String rceptNo, String title, LocalDate publishedOn,
                  String sourceUrl, String basis, String passages, String heading, String excerpt) {}
    record Row(long comparisonId, long currentSourceId, Long previousSourceId, String token, LocalDateTime claimedAt,
               String resultJson) {}

    String FILING = """
            SELECT source_id AS sourceId, previous_source_id AS previousSourceId, external_key AS rceptNo,
                   title, DATE(published_at) AS publishedOn, source_url AS sourceUrl,
                   structured_data ->> '$.comparisonBasis' AS basis,
                   structured_data -> '$.comparisonPassages' AS passages,
                   structured_data ->> '$.businessHeading' AS heading, structured_data ->> '$.businessExcerpt' AS excerpt
              FROM company_sources WHERE company_id=#{id} AND source_type='DART_REPORT'
               AND REGEXP_LIKE(external_key,'^[0-9]{14}$')
               AND BINARY source_url=CONCAT('https://dart.fss.or.kr/dsaf001/main.do?rcpNo=',external_key)
               AND raw_data IS NOT NULL AND published_at IS NOT NULL AND title IS NOT NULL
            """;
    String SNAPSHOT = """
            SELECT comparison_id AS comparisonId, current_source_id AS currentSourceId, previous_source_id AS previousSourceId,
                   owner_token AS token, claimed_at AS claimedAt, result_json AS resultJson
              FROM company_disclosure_comparisons WHERE company_id=#{id}
            """;

    @Select(FILING + " ORDER BY published_at DESC, external_key DESC LIMIT 1")
    Filing current(@Param("id") long id);

    @Select(FILING + " AND source_id=#{key}")
    Filing source(@Param("id") long id, @Param("key") long key);

    @Select(SNAPSHOT + " AND result_json IS NOT NULL ORDER BY comparison_id DESC LIMIT 1")
    Row latest(@Param("id") long id);

    @Select(SNAPSHOT + " AND current_source_id=#{sourceId}")
    Row byFiling(@Param("id") long id, @Param("sourceId") long sourceId);

    @Select(SNAPSHOT + " AND comparison_id=#{key} AND result_json IS NOT NULL")
    Row byId(@Param("id") long id, @Param("key") long key);

    @Select("""
            SELECT comparison_id AS comparisonId, result_json ->> '$.current.rceptNo' AS currentRceptNo,
                   result_json ->> '$.previous.rceptNo' AS previousRceptNo
            FROM company_disclosure_comparisons WHERE company_id=#{id} AND result_json IS NOT NULL
            ORDER BY comparison_id DESC
            """)
    List<CompanyDisclosureComparisonService.Version> versions(@Param("id") long id);

    @Insert("""
            INSERT INTO company_disclosure_comparisons(company_id,current_source_id,previous_source_id,owner_token,claimed_at)
            VALUES(#{id},#{current},#{previous},#{token},#{now})
            """)
    void reserve(@Param("id") long id, @Param("current") long current, @Param("previous") Long previous,
                 @Param("token") String token, @Param("now") LocalDateTime now);

    @Update("""
            UPDATE company_disclosure_comparisons SET owner_token=#{token}, claimed_at=#{now}, previous_source_id=#{previous}
            WHERE comparison_id=#{key} AND result_json IS NULL
            """)
    void reclaim(@Param("key") long key, @Param("token") String token, @Param("now") LocalDateTime now, @Param("previous") Long previous);

    @Update("""
            UPDATE company_disclosure_comparisons c
            JOIN company_sources s ON s.company_id=c.company_id AND s.source_id=c.current_source_id
            SET c.result_json=#{result}, c.owner_token=NULL,
                s.summary=#{summary}, s.change_summary=#{changeSummary,jdbcType=LONGVARCHAR}
            WHERE c.company_id=#{id} AND c.comparison_id=#{key} AND c.current_source_id=#{sourceId}
              AND c.owner_token=#{token} AND c.result_json IS NULL AND s.source_type='DART_REPORT'
            """)
    int publish(@Param("id") long id, @Param("key") long key, @Param("sourceId") long sourceId,
                @Param("token") String token, @Param("result") String result,
                @Param("summary") String summary, @Param("changeSummary") String changeSummary);

    @Delete("DELETE FROM company_disclosure_comparisons WHERE comparison_id=#{key} AND owner_token=#{token} AND result_json IS NULL")
    void abandon(@Param("key") long key, @Param("token") String token);
}
