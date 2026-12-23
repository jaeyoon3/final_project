package com.ssafy.enterprise.company;

import com.ssafy.enterprise.company.DartCalendarClient.Filing;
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
interface DisclosureDayMapper {
    record DayRow(LocalDate date, int count, LocalDateTime checkedAt, String version) {}
    record ItemRow(int position, String corpCode, String companyName, String title, String rceptNo) {}

    @Select("""
            SELECT receipt_date, filing_count, checked_at, version FROM disclosure_days
            WHERE receipt_date BETWEEN #{start} AND #{end} ORDER BY receipt_date
            """)
    List<DayRow> range(@Param("start") LocalDate start, @Param("end") LocalDate end);

    // Lock the parent until both the header and its ordered children have been read.
    @Select("""
            SELECT receipt_date, filing_count, checked_at, version FROM disclosure_days
            WHERE receipt_date = #{date} FOR SHARE
            """)
    DayRow header(@Param("date") LocalDate date);

    @Select("""
            SELECT position_no, corp_code, company_name, report_title, rcept_no
            FROM disclosure_day_items WHERE receipt_date = #{date} ORDER BY position_no
            """)
    List<ItemRow> filings(@Param("date") LocalDate date);

    // This acquires the date's exclusive lock even when two first-time writers race.
    @Insert("""
            INSERT INTO disclosure_days (receipt_date, filing_count, checked_at, version)
            VALUES (#{date}, #{count}, #{checkedAt}, #{version})
            ON DUPLICATE KEY UPDATE receipt_date = receipt_date
            """)
    void claim(DayRow row);

    @Update("""
            UPDATE disclosure_days SET filing_count = #{count}, checked_at = #{checkedAt}, version = #{version}
            WHERE receipt_date = #{date}
            """)
    void update(DayRow row);

    @Delete("DELETE FROM disclosure_day_items WHERE receipt_date = #{date}")
    void clear(@Param("date") LocalDate date);

    @Insert("""
            <script>
            INSERT INTO disclosure_day_items
                (receipt_date, position_no, rcept_no, corp_code, company_name, report_title)
            VALUES
            <foreach collection="rows" item="f" index="i" separator=",">
                (#{date}, #{first} + #{i}, #{f.rceptNo}, #{f.corpCode}, #{f.companyName}, #{f.title})
            </foreach>
            </script>
            """)
    int insert(@Param("date") LocalDate date, @Param("first") int first, @Param("rows") List<Filing> rows);
}
