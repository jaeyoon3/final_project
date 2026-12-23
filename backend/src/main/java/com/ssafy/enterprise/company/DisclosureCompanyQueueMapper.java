package com.ssafy.enterprise.company;

import com.ssafy.enterprise.company.DartCalendarClient.Disclosure;
import java.time.LocalDate;
import java.util.List;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

@Mapper
interface DisclosureCompanyQueueMapper {
    record Candidate(long companyId, String receipt, String title, LocalDate day) {
        Disclosure filing() {
            return new Disclosure(receipt, title, day, "https://dart.fss.or.kr/dsaf001/main.do?rcpNo=" + receipt);
        }
    }

    record Target(long companyId, String corpCode, int year) {}

    // Use ReportPeriod in Java for the final eligibility check, as in the public API.
    @Select("""
            SELECT c.company_id, i.rcept_no, i.report_title, i.receipt_date
            FROM disclosure_day_items i JOIN companies c ON c.corp_code = i.corp_code
            WHERE i.receipt_date = #{date} AND i.report_title LIKE '%보%고%서%'
            """)
    List<Candidate> candidates(LocalDate date);

    @Insert("""
            <script>
            INSERT INTO disclosure_company_queue (company_id, rcept_no, receipt_date) VALUES
            <foreach collection="list" item="r" separator=",">
                (#{r.companyId}, #{r.receipt}, #{r.day})
            </foreach>
            ON DUPLICATE KEY UPDATE rcept_no = rcept_no
            </script>
            """)
    void enqueue(List<Candidate> rows);

    // A company-only installation has no application tables. Only test for membership.
    @Select("""
            SELECT EXISTS(SELECT 1 FROM information_schema.columns
                WHERE table_schema = DATABASE() AND table_name = 'applications' AND column_name = 'company_id')
            """)
    boolean hasApplications();

    @Select("""
            <script>
            SELECT c.company_id, c.corp_code, YEAR(q.receipt_date)
            FROM disclosure_company_queue q JOIN companies c ON c.company_id = q.company_id
            WHERE q.receipt_date &lt;= #{through} AND c.corp_code IS NOT NULL
              AND q.state IN ('PENDING','RETRY','RUNNING')
              <if test="shard >= 0">AND MOD(CAST(c.corp_code AS UNSIGNED), 6) = #{shard}</if>
            GROUP BY c.company_id, c.corp_code, c.is_managed, YEAR(q.receipt_date)
            HAVING MAX(COALESCE(q.claim_until &gt; UTC_TIMESTAMP(6), 0)) = 0
            ORDER BY (c.is_managed
              <if test="applications">OR EXISTS(SELECT 1 FROM applications a WHERE a.company_id = c.company_id)</if>
            ) DESC, MIN(q.attempts), MIN(q.receipt_date), c.company_id
            LIMIT #{limit}
            </script>
            """)
    List<Target> pending(LocalDate through, int shard, int limit, boolean applications);

    // No SQL transaction remains open during network calls. A crashed worker's
    // lease expires; the owner check prevents its late reply from completing a retry.
    @Update("""
            UPDATE disclosure_company_queue
               SET state = 'RUNNING', claim_id = #{claim}, attempts = attempts + 1,
                   claim_until = UTC_TIMESTAMP(6) + INTERVAL 5 MINUTE
             WHERE company_id = #{companyId} AND receipt_date BETWEEN #{start} AND #{end}
               AND (state IN ('PENDING','RETRY') OR (state = 'RUNNING' AND claim_until <= UTC_TIMESTAMP(6)))
            """)
    int claim(long companyId, LocalDate start, LocalDate end, String claim);

    @Select("""
            SELECT q.rcept_no FROM disclosure_company_queue q
              JOIN disclosure_day_items i ON i.rcept_no = q.rcept_no
             WHERE q.claim_id = #{claim}
            """)
    List<String> activeReceipts(String claim);

    @Update("""
            UPDATE disclosure_company_queue SET state = #{status}, claim_id = NULL, claim_until = NULL
             WHERE claim_id = #{claim}
            """)
    int finish(String claim, String status);

    @Select("""
            SELECT COUNT(*) = DATEDIFF(#{end}, #{start}) + 1 FROM disclosure_days
             WHERE receipt_date BETWEEN #{start} AND #{end}
            """)
    boolean complete(LocalDate start, LocalDate end);

    @Select("""
            SELECT rcept_no, report_title, receipt_date,
                   CONCAT('https://dart.fss.or.kr/dsaf001/main.do?rcpNo=', rcept_no)
              FROM disclosure_day_items
             WHERE corp_code = #{code} AND receipt_date BETWEEN #{start} AND #{end}
               AND report_title LIKE '%보%고%서%'
            """)
    List<Disclosure> archived(String code, LocalDate start, LocalDate end);
}
