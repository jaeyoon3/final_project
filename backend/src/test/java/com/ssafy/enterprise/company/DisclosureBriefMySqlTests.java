package com.ssafy.enterprise.company;

import com.ssafy.enterprise.company.DisclosureBriefStore.Item;
import com.ssafy.enterprise.company.DisclosureBriefStore.Key;
import com.ssafy.enterprise.company.DisclosureBriefStore.Snapshot;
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

@Tag("integration")
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@EnabledIfEnvironmentVariable(named = "DISCLOSURE_MYSQL_TEST_URL", matches = "jdbc:mysql:.*")
class DisclosureBriefMySqlTests {
    private static final String HASH = "a".repeat(64);
    private static final Key KEY = new Key(1, 2025, "BUSINESS", "model", "v1", HASH);
    private static final Key INTERVIEW = new Key(1, 2025, "INTERVIEW", "model", "v1", HASH);
    private static final List<String> REVIEWED = List.of("20251230000001", "20251101000001", "20251015000001", "20250606000001");
    private final ObjectMapper json = new ObjectMapper();
    private JdbcTemplate jdbc;
    private SqlSessionFactory sessions;
    private boolean installed;

    @BeforeAll
    void installInEmptyTestDatabase() {
        var db = new UnpooledDataSource("com.mysql.cj.jdbc.Driver", System.getenv("DISCLOSURE_MYSQL_TEST_URL"),
                System.getenv().getOrDefault("GUIDE_MYSQL_TEST_USERNAME", "root"),
                System.getenv().getOrDefault("GUIDE_MYSQL_TEST_PASSWORD", ""));
        jdbc = new JdbcTemplate(db);
        assertThat(jdbc.queryForObject("SELECT DATABASE()", String.class)).isEqualTo("career_disclosure_test");
        assertThat(jdbc.queryForList("SHOW TABLES")).isEmpty();
        var ddl = new ResourceDatabasePopulator(new FileSystemResource("db/001-company-directory.sql"),
                new FileSystemResource("db/013-disclosure-briefs.sql"));
        ddl.setSqlScriptEncoding("UTF-8");
        ddl.execute(db);
        installed = true;
        jdbc.update("INSERT INTO companies(company_id,name) VALUES(1,'물류사'),(2,'제조사')");
        var config = new Configuration(new Environment("test", new SpringManagedTransactionFactory(), db));
        config.addMapper(DisclosureBriefMapper.class);
        sessions = new SqlSessionFactoryBuilder().build(config);
    }

    @AfterAll
    void removeTestTables() {
        if (!installed) return;
        jdbc.execute("DROP TABLE company_disclosure_briefs");
        jdbc.execute("DROP TABLE company_sources");
        jdbc.execute("DROP TABLE companies");
    }

    @BeforeEach
    void clearResults() {
        jdbc.update("DELETE FROM company_disclosure_briefs");
    }

    private DisclosureBriefStore store() {
        return new DisclosureBriefStore(new SqlSessionTemplate(sessions).getMapper(DisclosureBriefMapper.class), json);
    }

    private static Item paragraph(String quote) {
        return new Item("20251230000001", "반기보고서 (2025.10)", "2025-12-30",
                "https://dart.fss.or.kr/dsaf001/main.do?rcpNo=20251230000001",
                "사업의 개요", quote, "보고서는 물류 거점에서 수행하는 업무를 설명합니다.", "업무 절차를 어떻게 검증하시겠어요?");
    }

    @Test
    void distinguishesAnEmptyReviewFromMissingKeysAndRetainsTheFirstAnswer() {
        var store = store();
        assertThat(store.find(KEY)).isEmpty();
        store.save(KEY, REVIEWED, List.of());
        store.save(KEY, List.of("20251230000001"), List.of(paragraph("두 곳의 거점에서 배송을 진행합니다.")));
        assertThat(store().find(KEY)).contains(new Snapshot(REVIEWED, List.of()));
        for (var other : List.of(
                new Key(2, 2025, "BUSINESS", "model", "v1", HASH),
                new Key(1, 2024, "BUSINESS", "model", "v1", HASH),
                INTERVIEW,
                new Key(1, 2025, "BUSINESS", "MODEL", "v1", HASH),
                new Key(1, 2025, "BUSINESS", "model", "V1", HASH),
                new Key(1, 2025, "BUSINESS", "model", "v1", "b".repeat(64)))) {
            assertThat(store.find(other)).isEmpty();
        }
    }

    @Test
    void reloadsThreeOriginalParagraphsOfOneReportWithoutTheOriginalFile() {
        var selected = List.of(paragraph("창고별 재고를 파악합니다."), paragraph("발주한 물품을 포장합니다."),
                paragraph("전국 배송 거점으로 운송합니다."));
        store().save(KEY, REVIEWED, selected);
        store().save(KEY, REVIEWED, List.of());
        store().save(INTERVIEW, REVIEWED, List.of());
        assertThat(store().find(KEY)).contains(new Snapshot(REVIEWED, selected));
        assertThat(store().find(INTERVIEW)).contains(new Snapshot(REVIEWED, List.of()));
        jdbc.update("""
                UPDATE company_disclosure_briefs
                   SET result_json=JSON_SET(result_json, '$[0].sourceUrl', 'https://example.org')
                 WHERE focus='BUSINESS'
                """);
        assertThrows(IllegalStateException.class, () -> store().find(KEY));
    }

    @Test
    void rejectsBrokenForeignKeysUnsupportedFocusInvalidYearAndUnsupportedPayloads() {
        store().save(KEY, REVIEWED, List.of());
        for (String invalid : List.of("company_id=999", "calendar_year=999", "focus='OTHERS'", "focus='business'",
                "model=' '", "prompt_version=''", "source_hash='bad'", "result_json='{}'", "result_json='[1,2,3,4]'",
                "reviewed_receipts='{}'", "reviewed_receipts='[]'", "reviewed_receipts='[1,2,3,4,5]'")) {
            assertThrows(DataAccessException.class,
                    () -> jdbc.update("UPDATE company_disclosure_briefs SET " + invalid));
        }
        assertThat(store().find(KEY)).contains(new Snapshot(REVIEWED, List.of()));
    }
}
