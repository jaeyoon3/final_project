package com.ssafy.enterprise.company;

import com.ssafy.enterprise.company.DisclosureChangeController.Highlight;
import com.ssafy.enterprise.company.DisclosureInterpretationController.Item;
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
class DeepComparisonMySqlTests {
    private static final String BEFORE = "20260814000001";
    private static final String AFTER = "20261116000001";
    private static final String OTHER = "20261116000002";
    private static final String MODEL = "model";
    private static final String VERSION = "v1";
    private static final List<Highlight> EVIDENCE = List.of(
            new Highlight("물류", "운영 센터", "영업 현황", "동부 센터 운영", "동부와 서부 센터 운영", List.of("물류")),
            new Highlight("제품", "제품 설명", "주요 제품", "국내 공급", "국내 및 해외 공급", List.of("수출"), "ADDED"),
            new Highlight("포장", "공정 설명", "사업의 개요", "포장 검수", "포장 전수 검수", List.of("품질")));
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
                new FileSystemResource("db/012-disclosure-deep-comparisons.sql"));
        ddl.setSqlScriptEncoding("UTF-8");
        ddl.execute(db);
        installed = true;
        jdbc.update("INSERT INTO companies(company_id,name) VALUES(1,'물류사'),(2,'제조사')");
        var config = new Configuration(new Environment("test", new SpringManagedTransactionFactory(), db));
        config.addMapper(DeepComparisonMapper.class);
        sessions = new SqlSessionFactoryBuilder().build(config);
    }

    @AfterAll
    void removeTestTables() {
        if (!installed) return;
        jdbc.execute("DROP TABLE company_disclosure_deep_comparisons");
        jdbc.execute("DROP TABLE company_sources");
        jdbc.execute("DROP TABLE companies");
    }

    @BeforeEach
    void clearResults() {
        jdbc.update("DELETE FROM company_disclosure_deep_comparisons");
    }

    private DeepComparisonStore store() {
        return new DeepComparisonStore(new SqlSessionTemplate(sessions).getMapper(DeepComparisonMapper.class), json);
    }

    private static Item answer(Highlight source) {
        return new Item(source.topic(), source.kind(), source.section(), source.previousQuote(), source.currentQuote(),
                "이번 보고서의 " + source.topic() + " 항목에서 관련 문구가 달라졌습니다.",
                "어떤 자료로 변경 내용을 확인하시겠어요?");
    }

    @Test
    void aCompletedEmptyReviewIsDifferentFromAMissAndSurvivesTheNextSession() {
        var store = store();
        assertThat(store.exists(1, BEFORE, AFTER, MODEL, VERSION)).isFalse();
        assertThat(store.find(1, BEFORE, AFTER, MODEL, VERSION, EVIDENCE)).isEmpty();
        store.save(1, BEFORE, AFTER, MODEL, VERSION, EVIDENCE, List.of());
        store.save(1, BEFORE, AFTER, MODEL, VERSION, EVIDENCE, List.of(answer(EVIDENCE.getFirst())));
        assertThat(store().exists(1, BEFORE, AFTER, MODEL, VERSION)).isTrue();
        assertThat(store().find(1, BEFORE, AFTER, MODEL, VERSION, EVIDENCE)).contains(List.<Item>of());
        assertThat(jdbc.queryForObject("SELECT JSON_LENGTH(result_json) FROM company_disclosure_deep_comparisons",
                Integer.class)).isZero();
    }

    @Test
    void reattachesTheThreeOriginalPassagesInModelOrderAndRejectsDamagedRows() {
        var ordered = List.of(answer(EVIDENCE.get(2)), answer(EVIDENCE.get(0)), answer(EVIDENCE.get(1)));
        store().save(1, BEFORE, AFTER, MODEL, VERSION, EVIDENCE, ordered);
        store().save(1, BEFORE, AFTER, MODEL, VERSION, EVIDENCE, List.of());
        assertThat(store().find(1, BEFORE, AFTER, MODEL, VERSION, EVIDENCE)).contains(ordered);
        jdbc.update("""
                UPDATE company_disclosure_deep_comparisons
                   SET result_json=JSON_SET(result_json, '$[0].sourceHash', 'wrong')
                """);
        assertThrows(IllegalStateException.class, () -> store().find(1, BEFORE, AFTER, MODEL, VERSION, EVIDENCE));
    }

    @Test
    void existenceUsesFiveFieldsWhileReuseAlsoRequiresTheSameOrderedEvidence() {
        var store = store();
        store.save(1, BEFORE, AFTER, MODEL, VERSION, EVIDENCE, List.of());
        assertThat(store.exists(2, BEFORE, AFTER, MODEL, VERSION)).isFalse();
        assertThat(store.exists(1, OTHER, AFTER, MODEL, VERSION)).isFalse();
        assertThat(store.exists(1, BEFORE, OTHER, MODEL, VERSION)).isFalse();
        assertThat(store.exists(1, BEFORE, AFTER, "MODEL", VERSION)).isFalse();
        assertThat(store.exists(1, BEFORE, AFTER, MODEL, "V1")).isFalse();
        var changed = EVIDENCE.reversed();
        assertThat(store.find(1, BEFORE, AFTER, MODEL, VERSION, changed)).isEmpty();
        var items = List.of(answer(changed.getFirst()));
        store.save(1, BEFORE, AFTER, MODEL, VERSION, changed, items);
        assertThat(store().find(1, BEFORE, AFTER, MODEL, VERSION, changed)).contains(items);
        assertThat(store().find(1, BEFORE, AFTER, MODEL, VERSION, EVIDENCE)).contains(List.<Item>of());
    }

    @Test
    void schemaRejectsInvalidReceiptsForeignKeysMetadataAndNonReviewJson() {
        store().save(1, BEFORE, AFTER, MODEL, VERSION, EVIDENCE, List.of());
        for (String invalid : List.of("company_id=999", "previous_rcept_no=current_rcept_no",
                "current_rcept_no='malformed'", "model=' '", "prompt_version=''", "evidence_hash='bad'",
                "result_json='{}'", "result_json='[1,2,3,4]'")) {
            assertThrows(DataAccessException.class,
                    () -> jdbc.update("UPDATE company_disclosure_deep_comparisons SET " + invalid));
        }
        assertThat(store().find(1, BEFORE, AFTER, MODEL, VERSION, EVIDENCE)).contains(List.<Item>of());
    }
}
