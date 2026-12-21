package com.ssafy.enterprise.company;

import com.ssafy.enterprise.company.DisclosureChangeController.Highlight;
import com.ssafy.enterprise.company.DisclosureInterpretationController.Item;
import java.sql.SQLException;
import java.util.List;
import org.apache.ibatis.datasource.unpooled.UnpooledDataSource;
import org.apache.ibatis.mapping.Environment;
import org.apache.ibatis.session.Configuration;
import org.apache.ibatis.session.SqlSession;
import org.apache.ibatis.session.SqlSessionFactoryBuilder;
import org.apache.ibatis.transaction.jdbc.JdbcTransactionFactory;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

@Tag("integration")
class DisclosureInterpretationStoreTests {
    private static final String PREVIOUS = "20260814002448";
    private static final String CURRENT = "20261116001319";
    private static final Highlight SOURCE = new Highlight("GPUaaS", "설명 변경", "연구개발활동",
            "학습과 추론을 위한 GPU", "여러 연산 자원을 단일 플랫폼에서 제공", List.of("GPUaaS"));
    private static final List<Highlight> EVIDENCE = List.of(SOURCE);
    private static final Item RESULT = new Item(SOURCE.topic(), SOURCE.kind(), SOURCE.section(),
            SOURCE.previousQuote(), SOURCE.currentQuote(), "제공 대상으로 설명한 연산 자원의 범위가 넓어졌습니다.",
            "중복 자원 요청은 어떻게 처리할까요?");
    private SqlSession session;
    private DisclosureInterpretationStore store;

    @BeforeEach
    void setup() throws SQLException {
        var db = new UnpooledDataSource("org.h2.Driver", "jdbc:h2:mem:;MODE=MySQL", "sa", "");
        var config = new Configuration(new Environment("test", new JdbcTransactionFactory(), db));
        config.addMapper(DisclosureInterpretationMapper.class);
        session = new SqlSessionFactoryBuilder().build(config).openSession();
        // H2 stores JSON strings as quoted JSON. Use text here to emulate MySQL getString().
        try (var statement = session.getConnection().createStatement()) {
            statement.execute("""
                    CREATE TABLE company_disclosure_interpretations (
                        company_id BIGINT, previous_rcept_no CHAR(14), current_rcept_no CHAR(14),
                        model VARCHAR(128), prompt_version VARCHAR(64), evidence_hash CHAR(64), result_json TEXT,
                        PRIMARY KEY (company_id, previous_rcept_no, current_rcept_no, model, prompt_version, evidence_hash))
                    """);
        }
        store = newStore();
    }

    private DisclosureInterpretationStore newStore() {
        return new DisclosureInterpretationStore(session.getMapper(DisclosureInterpretationMapper.class), new ObjectMapper());
    }

    @AfterEach
    void closeSession() {
        if (session != null) session.close();
    }

    private void save(Item... items) {
        store.save(1, PREVIOUS, CURRENT, "model", "v1", EVIDENCE, List.of(items));
    }

    @Test
    void readsPersistedAnswerWithOriginalSourcesAndKeepsFirstSuccess() throws SQLException {
        save(RESULT);
        save(new Item(SOURCE.topic(), SOURCE.kind(), SOURCE.section(), SOURCE.previousQuote(), SOURCE.currentQuote(),
                "다른 호출에서 반환한 해석은 저장본을 덮어쓰지 않습니다.", RESULT.question()));
        session.commit();
        var fresh = newStore();
        assertThat(fresh.find(1, PREVIOUS, CURRENT, "model", "v1", EVIDENCE)).contains(List.of(RESULT));
        try (var statement = session.getConnection().createStatement();
             var rows = statement.executeQuery("SELECT result_json FROM company_disclosure_interpretations")) {
            assertThat(rows.next()).isTrue();
            assertThat(rows.getString(1)).contains(RESULT.question())
                    .doesNotContain(SOURCE.previousQuote(), SOURCE.currentQuote(), SOURCE.topic());
            assertThat(rows.next()).isFalse();
        }
    }

    @Test
    void newReceiptModelPromptCompanyOrPassageDoesNotReusePreviousResult() {
        save(RESULT);
        var changed = new Highlight(SOURCE.topic(), SOURCE.description(), SOURCE.section(),
                SOURCE.previousQuote(), "원문을 정정함", SOURCE.tags());
        assertThat(store.find(2, PREVIOUS, CURRENT, "model", "v1", EVIDENCE)).isEmpty();
        assertThat(store.find(1, "20260515001191", CURRENT, "model", "v1", EVIDENCE)).isEmpty();
        assertThat(store.find(1, PREVIOUS, "20261117001320", "model", "v1", EVIDENCE)).isEmpty();
        assertThat(store.find(1, PREVIOUS, CURRENT, "other", "v1", EVIDENCE)).isEmpty();
        assertThat(store.find(1, PREVIOUS, CURRENT, "model", "v2", EVIDENCE)).isEmpty();
        assertThat(store.find(1, PREVIOUS, CURRENT, "model", "v1", List.of(changed))).isEmpty();
    }

    @Test
    void rejectsUnknownSourcesDuplicateItemsAndCorruptRowsWithoutTreatingThemAsCacheMisses() throws SQLException {
        assertThrows(IllegalStateException.class, () -> save(RESULT, RESULT));
        assertThrows(IllegalStateException.class, () -> save(new Item(SOURCE.topic(), SOURCE.kind(),
                SOURCE.section(), SOURCE.previousQuote(), "수정된 인용", RESULT.interpretation(), RESULT.question())));
        save(RESULT);
        try (var statement = session.getConnection().createStatement()) {
            statement.executeUpdate("UPDATE company_disclosure_interpretations SET result_json='[]'");
        }
        session.clearCache();
        assertThrows(IllegalStateException.class, () -> store.find(1, PREVIOUS, CURRENT, "model", "v1", EVIDENCE));
    }
}
