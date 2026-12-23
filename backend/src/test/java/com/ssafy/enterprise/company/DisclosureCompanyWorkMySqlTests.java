package com.ssafy.enterprise.company;

import com.ssafy.enterprise.company.DisclosureCompanyQueueMapper.Target;
import java.io.IOException;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.apache.ibatis.datasource.unpooled.UnpooledDataSource;
import org.apache.ibatis.mapping.Environment;
import org.apache.ibatis.session.Configuration;
import org.apache.ibatis.session.SqlSessionFactoryBuilder;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.mybatis.spring.SqlSessionTemplate;
import org.mybatis.spring.transaction.SpringManagedTransactionFactory;
import org.springframework.core.io.FileSystemResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.mock.env.MockEnvironment;
import tools.jackson.databind.ObjectMapper;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

@Tag("integration")
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@EnabledIfEnvironmentVariable(named = "DISCLOSURE_MYSQL_TEST_URL", matches = "jdbc:mysql:.*")
class DisclosureCompanyWorkMySqlTests {
    private static final LocalDate DAY = LocalDate.of(2026, 11, 10);
    private static final String MARCH = "20261110000001", JUNE = "20261110000002", SEPTEMBER = "20261110000003";
    private JdbcTemplate jdbc;
    private DisclosureCompanyQueueMapper queue;
    private DisclosureChangeStore store;
    private DisclosureCalendarController calendars;
    private DartReportClient reports;
    private DartCalendarClient dart;
    private DisclosureCompanyWork work;
    private boolean created;

    @BeforeAll
    void install() {
        var db = new UnpooledDataSource("com.mysql.cj.jdbc.Driver", System.getenv("DISCLOSURE_MYSQL_TEST_URL"),
                System.getenv().getOrDefault("GUIDE_MYSQL_TEST_USERNAME", "root"),
                System.getenv().getOrDefault("GUIDE_MYSQL_TEST_PASSWORD", ""));
        jdbc = new JdbcTemplate(db);
        assertThat(jdbc.queryForObject("SELECT DATABASE()", String.class)).isEqualTo("career_disclosure_test");
        assertThat(jdbc.queryForList("SHOW TABLES")).isEmpty();
        var ddl = new ResourceDatabasePopulator(new FileSystemResource("db/001-company-directory.sql"),
                new FileSystemResource("db/010-disclosure-changes.sql"), new FileSystemResource("db/011-disclosure-days.sql"),
                new FileSystemResource("db/015-disclosure-company-queue.sql"));
        ddl.setSqlScriptEncoding("UTF-8");
        ddl.execute(db);
        created = true;
        jdbc.update("INSERT INTO companies(company_id,corp_code,name) VALUES(1,'00000001','가'),(2,'00000008','나')");
        var config = new Configuration(new Environment("test", new SpringManagedTransactionFactory(), db));
        config.addMapper(DisclosureCompanyQueueMapper.class);
        config.addMapper(DisclosureChangeMapper.class);
        var session = new SqlSessionTemplate(new SqlSessionFactoryBuilder().build(config));
        queue = session.getMapper(DisclosureCompanyQueueMapper.class);
        store = new DisclosureChangeStore(session.getMapper(DisclosureChangeMapper.class), new ObjectMapper());
    }

    @AfterAll
    void remove() {
        if (!created) return;
        for (var table : List.of("disclosure_company_queue", "disclosure_day_items", "disclosure_days",
                "company_disclosure_changes", "company_sources", "companies")) jdbc.execute("DROP TABLE " + table);
    }

    @BeforeEach
    void resetQueue() {
        jdbc.update("DELETE FROM disclosure_company_queue");
        jdbc.update("DELETE FROM company_disclosure_changes");
        jdbc.update("DELETE FROM disclosure_days");
        jdbc.update("""
                INSERT INTO disclosure_days(receipt_date, filing_count, checked_at, version)
                WITH RECURSIVE dates(d) AS (
                  SELECT DATE('2026-01-01') UNION ALL SELECT DATE_ADD(d, INTERVAL 1 DAY) FROM dates WHERE d < ?
                ) SELECT d, 0, UTC_TIMESTAMP(), UUID() FROM dates
                """, DAY);
        calendars = mock(DisclosureCalendarController.class);
        reports = mock(DartReportClient.class);
        dart = mock(DartCalendarClient.class);
        work = worker(reports);
    }

    private DisclosureCompanyWork worker(DartReportClient client) {
        return new DisclosureCompanyWork(queue, new DisclosureChangeController(calendars, client, store), dart,
                new MockEnvironment().withProperty("OPENDART_API_KEY", "fixture"));
    }

    private void file(int no, String code, String title) {
        jdbc.update("INSERT INTO disclosure_day_items VALUES (?,?,?,?,?,?)", DAY, no,
                "2026111000000" + no, code, "테스트", title);
        jdbc.update("UPDATE disclosure_days SET filing_count = filing_count+1 WHERE receipt_date=?", DAY);
    }

    private void reports() {
        file(1, "00000001", "분기보고서 (2026.03)");
        file(2, "00000001", "반기보고서 (2026.06)");
        file(3, "00000001", "분기보고서 (2026.09)");
        work.enqueue(DAY);
    }

    @Test
    void groupsBodyReceiptsByCompanyAndYearAndOnlyReopensOnAnAmendment() throws Exception {
        reports();
        file(4, "00000001", "[첨부정정]분기보고서 (2026.09)");
        file(5, "00000001", "분기보고서 제출 지연 안내");
        file(6, "00000007", "사업보고서 (2025.12)");
        work.enqueue(DAY);
        assertThat(queue.hasApplications()).isFalse();
        assertThat(queue.pending(DAY, 1, 2, false)).containsExactly(new Target(1, "00000001", 2026));
        assertThat(work.process(DAY, 2, Instant.MAX, 5)).isZero();
        assertThat(work.process(DAY, 1, Instant.EPOCH, 5)).isZero();
        when(reports.comparisonPassages(anyString(), anyString())).thenReturn(new DartReportClient.PassagePair(List.of(), List.of()));
        assertThat(work.process(DAY, 1, Instant.MAX, 5)).isOne();
        verify(reports).comparisonPassages(JUNE, SEPTEMBER);
        verify(reports).batchPassages(MARCH);
        verifyNoInteractions(dart);
        assertThat(jdbc.queryForList("SELECT state FROM disclosure_company_queue", String.class))
                .containsExactly("NO_MATCH", "NO_MATCH", "NO_MATCH");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM company_disclosure_changes", Integer.class)).isOne();

        // A fresh worker sees both the durable queue and a comparison prepared by another instance.
        var cold = mock(DartReportClient.class);
        worker(cold).enqueue(DAY);
        assertThat(worker(cold).process(DAY, -1, Instant.MAX, 10)).isZero();
        jdbc.update("UPDATE disclosure_company_queue SET state = 'RETRY'");
        assertThat(worker(cold).process(DAY, -1, Instant.MAX, 10)).isOne();
        verifyNoInteractions(cold);
        file(7, "00000001", "[기재정정]반기보고서 (2026.06)");
        work.enqueue(DAY);
        assertThat(work.process(DAY, -1, Instant.MAX, 5)).isOne();
        verify(reports).comparisonPassages("20261110000007", SEPTEMBER);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM company_disclosure_changes", Integer.class)).isEqualTo(2);
    }

    @Test
    void prioritizesApplicationMembershipAndReclaimsExpiredButNotLiveWork() {
        reports();
        file(4, "00000008", "분기보고서 (2026.09)");
        work.enqueue(DAY);
        jdbc.execute("CREATE TABLE applications (company_id BIGINT)");
        try {
            jdbc.update("INSERT INTO applications VALUES (2),(2)");
            assertThat(queue.hasApplications()).isTrue();
            assertThat(queue.pending(DAY, -1, 1, true)).containsExactly(new Target(2, "00000008", 2026));
            String claim = UUID.randomUUID().toString();
            assertThat(queue.claim(2, DAY, DAY, claim)).isOne();
            assertThat(queue.claim(2, DAY, DAY, "duplicate")).isZero();
            assertThat(queue.pending(DAY, -1, 1, true)).containsExactly(new Target(1, "00000001", 2026));
            jdbc.update("UPDATE disclosure_company_queue SET claim_until = UTC_TIMESTAMP() - INTERVAL 1 SECOND WHERE claim_id=?", claim);
            assertThat(queue.claim(2, DAY, DAY, "new")).isOne();
            assertThat(queue.finish(claim, "NO_MATCH")).isZero();
            assertThat(queue.finish("new", "INSUFFICIENT")).isOne();
        } finally {
            jdbc.execute("DROP TABLE applications");
        }
    }

    @Test
    void retryIsBoundedAndMissingDailyCoverageOnlyRequestsRegularReports() throws Exception {
        reports();
        when(reports.comparisonPassages(JUNE, SEPTEMBER)).thenThrow(new IOException("must not leave the worker"));
        assertThatThrownBy(() -> work.process(DAY, -1, Instant.MAX, 10))
                .hasMessage("COMPANY_RETRY").hasNoCause();
        verify(reports).comparisonPassages(JUNE, SEPTEMBER);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM disclosure_company_queue WHERE state='RETRY' AND attempts=1",
                Integer.class)).isEqualTo(3);
        jdbc.update("DELETE FROM disclosure_days WHERE receipt_date='2026-01-02'");
        when(dart.fetchRange("fixture", "00000001", DAY.withDayOfYear(1), DAY, "A", null))
                .thenThrow(new DartCalendarClient.QuotaExceeded());
        assertThatThrownBy(() -> work.process(DAY, -1, Instant.MAX, 10)).hasMessage("DART_LIMIT").hasNoCause();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM disclosure_company_queue WHERE state='RETRY' AND attempts=2",
                Integer.class)).isEqualTo(3);
    }
}
