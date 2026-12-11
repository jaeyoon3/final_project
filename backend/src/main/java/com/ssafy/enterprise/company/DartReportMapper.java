package com.ssafy.enterprise.company;

import java.time.LocalDate;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

@Mapper
public interface DartReportMapper {
    record Filing(long companyId, String receipt, String title, LocalDate filedOn, String viewer,
                  String xml, String evidence, String subtype) {}
    record Stored(long sourceId, long utf8Bytes, String digest) {}

    record Head(long sourceId, String receipt, LocalDate filedOn, String title, String basis, boolean hasPassages) {
        boolean isNewerThan(DartReportClient.Entry entry) {
            int dateOrder = filedOn.compareTo(entry.filedOn());
            return dateOrder > 0 || (dateOrder == 0 && receipt.compareTo(entry.receipt()) > 0);
        }
    }

    @Select("""
            SELECT source_id AS sourceId, external_key AS receipt, DATE(published_at) AS filedOn, title,
                   structured_data ->> '$.comparisonBasis' AS basis,
                   IFNULL(JSON_LENGTH(structured_data -> '$.comparisonPassages'),0)>0 AS hasPassages
            FROM company_sources
            WHERE company_id=#{id} AND source_type='DART_REPORT' AND raw_data IS NOT NULL
              AND REGEXP_LIKE(external_key, '^[0-9]{14}$')
              AND BINARY source_url=CONCAT('https://dart.fss.or.kr/dsaf001/main.do?rcpNo=',external_key)
              AND published_at IS NOT NULL AND title IS NOT NULL
            ORDER BY published_at DESC, external_key DESC LIMIT 1
            """)
    Head latestStored(@Param("id") long companyId);

    @Select("SELECT raw_data FROM company_sources WHERE company_id=#{id} AND source_id=#{source} AND source_type='DART_REPORT'")
    String original(@Param("id") long companyId, @Param("source") long sourceId);

    @Update("""
            UPDATE company_sources
            SET structured_data=JSON_SET(COALESCE(structured_data, JSON_OBJECT()), '$.comparisonPassages', CAST(#{passages} AS JSON))
            WHERE company_id=#{id} AND source_id=#{source} AND source_type='DART_REPORT'
            """)
    void addPassages(@Param("id") long companyId, @Param("source") long sourceId, @Param("passages") String passages);

    @Update("""
            UPDATE company_sources SET previous_source_id=#{previous},
                 structured_data=JSON_SET(COALESCE(structured_data, JSON_OBJECT()), '$.comparisonBasis', #{basis})
            WHERE company_id=#{id} AND source_id=#{source} AND source_type='DART_REPORT'
            """)
    void linkPrevious(@Param("id") long companyId, @Param("source") long sourceId,
                      @Param("previous") Long previousSourceId, @Param("basis") String basis);

    @Select("SELECT company_id FROM companies WHERE corp_code = #{code}")
    Long companyId(@Param("code") String code);

    @Insert("""
            INSERT INTO company_sources
                (company_id, source_type, source_subtype, external_key, title, published_at, source_url,
                 raw_data, structured_data)
            VALUES (#{companyId}, 'DART_REPORT', #{subtype}, #{receipt}, #{title}, #{filedOn}, #{viewer},
                    #{xml}, #{evidence})
            AS incoming ON DUPLICATE KEY UPDATE
                title = COALESCE(company_sources.title, incoming.title),
                published_at = COALESCE(company_sources.published_at, incoming.published_at),
                source_url = COALESCE(company_sources.source_url, incoming.source_url),
                source_subtype = COALESCE(company_sources.source_subtype, incoming.source_subtype),
                structured_data = JSON_MERGE_PATCH(COALESCE(company_sources.structured_data, JSON_OBJECT()),
                                                   incoming.structured_data),
                raw_data = COALESCE(company_sources.raw_data, incoming.raw_data)
            """)
    void save(Filing filing);

    @Select("""
            SELECT source_id AS sourceId, COALESCE(OCTET_LENGTH(raw_data), 0) AS utf8Bytes,
                   SHA2(raw_data, 256) AS digest FROM company_sources
            WHERE company_id = #{companyId} AND source_type = 'DART_REPORT' AND external_key = #{receipt}
            """)
    Stored stored(@Param("companyId") long companyId, @Param("receipt") String receipt);

    /** Execute within the caller's write transaction so a mismatched original rolls back. */
    default Stored saveVerified(DartReportClient.Report report) {
        Filing filing = report.filing();
        save(filing);
        var stored = stored(filing.companyId(), filing.receipt());
        if (stored == null || report.byteLength() != stored.utf8Bytes() || !report.sha256().equals(stored.digest())) {
            throw new IllegalStateException("저장본과 공시 XML이 일치하지 않아 해당 쓰기를 취소했습니다.");
        }
        return stored;
    }
}
