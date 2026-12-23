package com.ssafy.enterprise.company;

import com.ssafy.enterprise.company.DartCalendarClient.Disclosure;
import com.ssafy.enterprise.company.DartReportXml.EvidencePassage;
import com.ssafy.enterprise.company.DisclosureChangeController.Changes;
import com.ssafy.enterprise.company.DisclosureChangeController.Highlight;
import com.ssafy.enterprise.company.DisclosureChangeController.Interest;
import com.ssafy.enterprise.company.DisclosureChangeMapper.Key;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import org.apache.ibatis.datasource.unpooled.UnpooledDataSource;
import org.apache.ibatis.mapping.Environment;
import org.apache.ibatis.session.Configuration;
import org.apache.ibatis.session.SqlSessionFactory;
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
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import tools.jackson.databind.ObjectMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.*;

@Tag("integration")
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@EnabledIfEnvironmentVariable(named = "DISCLOSURE_MYSQL_TEST_URL", matches = "jdbc:mysql:.*")
class DisclosureChangesMySqlTests {
    private static final Disclosure MARCH = filing("20260515002912", "분기보고서 (2026.03)");
    private static final Disclosure JUNE = filing("20260814004191", "반기보고서 (2026.06)");
    private static final Disclosure SEPTEMBER = filing("20261113001567", "분기보고서 (2026.09)");
    private static final List<Disclosure> FILINGS = List.of(SEPTEMBER, JUNE, MARCH);
    private static final List<ReportPeriod> PERIODS = ReportPeriod.forYear(FILINGS, 2026);
    private static final Changes NO_MATCH = new Changes("NO_MATCH", JUNE, SEPTEMBER, List.of(), List.of(), null);
    private final ObjectMapper json = new ObjectMapper();
    private JdbcTemplate jdbc;
    private SqlSessionFactory sessions;
    private boolean created;

    private static Disclosure filing(String number, String title) {
        return new Disclosure(number, title, LocalDate.parse(number.substring(0, 8), DateTimeFormatter.BASIC_ISO_DATE),
                "https://dart.fss.or.kr/dsaf001/main.do?rcpNo=" + number);
    }

    @BeforeAll
    void installInEmptyTestDatabase() {
        var db = new UnpooledDataSource("com.mysql.cj.jdbc.Driver", System.getenv("DISCLOSURE_MYSQL_TEST_URL"),
                System.getenv().getOrDefault("GUIDE_MYSQL_TEST_USERNAME", "root"),
                System.getenv().getOrDefault("GUIDE_MYSQL_TEST_PASSWORD", ""));
        jdbc = new JdbcTemplate(db);
        assertThat(jdbc.queryForObject("SELECT DATABASE()", String.class)).isEqualTo("career_disclosure_test");
        assertThat(jdbc.queryForList("SHOW TABLES")).isEmpty();
        var ddl = new ResourceDatabasePopulator(new FileSystemResource("db/001-company-directory.sql"),
                new FileSystemResource("db/010-disclosure-changes.sql"));
        ddl.setSqlScriptEncoding("UTF-8");
        ddl.execute(db);
        created = true;
        jdbc.update("INSERT INTO companies(company_id,name) VALUES(1,'테스트 기업 A'),(2,'테스트 기업 B')");
        var config = new Configuration(new Environment("test", new SpringManagedTransactionFactory(), db));
        config.addMapper(DisclosureChangeMapper.class);
        sessions = new SqlSessionFactoryBuilder().build(config);
    }

    @AfterAll
    void removeTestTables() {
        if (!created) return;
        jdbc.execute("DROP TABLE company_disclosure_changes");
        jdbc.execute("DROP TABLE company_sources");
        jdbc.execute("DROP TABLE companies");
    }

    @BeforeEach
    void clearResults() {
        jdbc.update("DELETE FROM company_disclosure_changes");
    }

    // Each mapper call opens a new unpooled connection. No MyBatis session cache survives.
    private DisclosureChangeMapper mapper() {
        return new SqlSessionTemplate(sessions).getMapper(DisclosureChangeMapper.class);
    }

    private DisclosureChangeStore store() {
        return new DisclosureChangeStore(mapper(), json);
    }

    @Test
    void preservesFirstVerifiedResultAndRoundTripsKoreanEvidence() {
        var store = store();
        var key = store.key(1, 2026, PERIODS, false);
        var change = new Highlight("모바일", "모바일 서비스 확대", "영업의 현황",
                "모바일 서비스 운영", "모바일 서비스 확대", List.of("모바일", "인터넷뱅킹"));
        var first = new Changes("CHANGED", JUNE, SEPTEMBER, List.of(), List.of(change), null, null,
                List.of(new Interest("모바일", change.section(), change.currentQuote())));
        store.save(key, PERIODS, first);
        store.save(key, PERIODS, NO_MATCH);
        assertThat(store().find(key, PERIODS)).contains(first);
        assertThat(jdbc.queryForObject("SELECT JSON_TYPE(result_json) FROM company_disclosure_changes", String.class))
                .isEqualTo("OBJECT");
    }

    @Test
    void separatesCompaniesAndCalendarYearsEvenForTheSameDigest() {
        var store = store();
        var key = store.key(1, 2026, PERIODS, false);
        store.save(key, PERIODS, NO_MATCH);
        assertThat(store.find(new Key(2, 2026, key.hash(), key.version()), PERIODS)).isEmpty();
        assertThat(store.find(new Key(1, 2025, key.hash(), key.version()), PERIODS)).isEmpty();
        var other = store.key(2, 2026, PERIODS, false);
        store.save(other, PERIODS, NO_MATCH);
        assertThat(store().find(other, PERIODS)).contains(NO_MATCH);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM company_disclosure_changes", Integer.class)).isEqualTo(2);
    }

    @Test
    void keepsOriginalWhenTheReceiptOrAlgorithmChanges() {
        var store = store();
        var key = store.key(1, 2026, PERIODS, false);
        store.save(key, PERIODS, NO_MATCH);
        var corrected = filing("20261116001234", "[기재정정]분기보고서 (2026.09)");
        var periods = ReportPeriod.forYear(List.of(corrected, SEPTEMBER, JUNE, MARCH), 2026);
        var revision = store.key(1, 2026, periods, false);
        var legacy = new Key(1, 2026, key.hash(), "legacy-test-version");
        assertThat(revision.hash()).isNotEqualTo(key.hash());
        assertThat(store.find(revision, periods)).isEmpty();
        assertThat(mapper().find(legacy)).isNull();
        var revised = new Changes("NO_MATCH", JUNE, corrected, List.of(), List.of(), null);
        store.save(revision, periods, revised);
        // A different release wrote this row. The running store accepts only its own version.
        mapper().save(legacy, json.writeValueAsString(NO_MATCH));
        var fresh = store();
        assertThat(fresh.find(key, PERIODS)).contains(NO_MATCH);
        assertThat(fresh.find(revision, periods)).contains(revised);
        assertThat(json.readValue(mapper().find(legacy), Changes.class)).isEqualTo(NO_MATCH);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM company_disclosure_changes", Integer.class)).isEqualTo(3);
    }

    @Test
    void freshControllerReadsCompletedComparisonWithoutDownloadingXmlAgain() throws Exception {
        var calendar = mock(DisclosureCalendarController.class);
        when(calendar.calendar(1, 2026)).thenReturn(new DisclosureCalendarController.Calendar(
                2026, OffsetDateTime.now(), FILINGS));
        var reports = mock(DartReportClient.class);
        var before = List.of(new EvidencePassage("1. 사업의 개요", "당사는 12개의 종속기업으로 구성된 기업입니다."));
        var after = List.of(new EvidencePassage("1. 사업의 개요", "당사는 13개의 종속기업으로 구성된 기업입니다."));
        when(reports.comparisonPassages(JUNE.rceptNo(), SEPTEMBER.rceptNo()))
                .thenReturn(new DartReportClient.PassagePair(before, after));
        when(reports.earlierPassages(MARCH.rceptNo())).thenReturn(before);
        var first = new DisclosureChangeController(calendar, reports, store()).changes(1, 2026);
        assertThat(first.status()).isEqualTo("CHANGED");
        assertThat(first.issues()).hasSize(1);
        var offline = mock(DartReportClient.class);
        assertThat(new DisclosureChangeController(calendar, offline, store()).changes(1, 2026)).isEqualTo(first);
        verifyNoInteractions(offline);
    }

    @Test
    void rejectsInvalidKeysIncompleteResultsAndInvalidReceiptPairsInMySql() {
        var hash = "a".repeat(64);
        var valid = json.writeValueAsString(NO_MATCH);
        reject(1452, 999, 2026, hash, "v1", valid);
        reject(3819, 1, 999, hash, "v1", valid);
        reject(3819, 1, 2026, "G".repeat(64), "v1", valid);
        reject(3819, 1, 2026, hash, " ", valid);
        reject(3819, 1, 2026, hash, "v1", valid.replace("NO_MATCH", "INSUFFICIENT"));
        reject(3819, 1, 2026, hash, "v1", valid.replace(JUNE.rceptNo(), SEPTEMBER.rceptNo()));
        reject(3819, 1, 2026, hash, "v1", "[]");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM company_disclosure_changes", Integer.class)).isZero();
    }

    private void reject(int code, long company, int year, String hash, String version, String value) {
        var error = assertThrows(DataAccessException.class, () -> jdbc.update("""
                INSERT INTO company_disclosure_changes(company_id,calendar_year,input_hash,algorithm_version,result_json)
                VALUES(?,?,?,?,?)
                """, company, year, hash, version, value));
        assertThat(error.getCause()).isInstanceOfSatisfying(SQLException.class, sql -> assertThat(sql.getErrorCode()).isEqualTo(code));
    }
}
