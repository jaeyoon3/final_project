package com.ssafy.enterprise.guide.persistence;

import java.io.IOException;
import java.nio.file.Path;
import java.time.LocalDateTime;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;

import com.ssafy.enterprise.guide.ai.GuideGenerationException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@Tag("integration")
@ActiveProfiles("mysql")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
@EnabledIfEnvironmentVariable(named = "GUIDE_MYSQL_TEST_URL", matches = "jdbc:mysql:.*")
class GuidePersistenceMySqlTests {

    @Autowired GuidePersistenceService service;
    @Autowired GuideMapper mapper;
    @Autowired JdbcTemplate jdbc;
    @Autowired ObjectMapper json;

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", () -> System.getenv("GUIDE_MYSQL_TEST_URL"));
        registry.add("spring.datasource.username", () -> System.getenv().getOrDefault("GUIDE_MYSQL_TEST_USERNAME", "root"));
        registry.add("spring.datasource.password", () -> System.getenv().getOrDefault("GUIDE_MYSQL_TEST_PASSWORD", ""));
    }

    @BeforeEach
    void prepareIsolatedTables() {
        // Refuse to reset any database except the explicitly named throwaway test database.
        assertThat(jdbc.queryForObject("SELECT DATABASE()", String.class)).isEqualTo("career_guide_test");
        jdbc.execute("CREATE TABLE IF NOT EXISTS applications (application_id BIGINT NOT NULL PRIMARY KEY) ENGINE=InnoDB");
        jdbc.execute("""
                CREATE TABLE IF NOT EXISTS guides (
                    guide_id BIGINT NOT NULL PRIMARY KEY,
                    application_id BIGINT NOT NULL,
                    result_json JSON NOT NULL,
                    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP
                ) ENGINE=InnoDB
                """);
        jdbc.update("DELETE FROM guides");
        jdbc.update("DELETE FROM applications");
        jdbc.update("INSERT INTO applications(application_id) VALUES (31)");
    }

    @Test
    void insertsFourColumnsAndReadsBackExactGuideAndGenerationTime() throws IOException {
        var generated = generated();
        service.requireApplication(31L);
        var saved = service.save(31L, generated);
        long id = saved.path("guideId").asLong();
        var row = mapper.findById(id);
        assertThat(id).isPositive();
        assertThat(row.getApplicationId()).isEqualTo(31);
        assertThat(row.getCreatedAt()).isEqualTo(LocalDateTime.of(2026, 12, 14, 1, 2, 3));
        var storedJson = json.readTree(row.getResultJson());
        assertThat(storedJson.path("recommendedExperiences")).isEqualTo(generated.path("recommendedExperiences"));
        assertThat(storedJson.path("companyIssues")).isEqualTo(generated.path("companyIssues"));
        assertThat(storedJson.path("interviewQuestions")).isEqualTo(generated.path("interviewQuestions"));
        assertThat(storedJson.path("generatedAt").asString()).isEqualTo("2026-12-14T01:02:03Z");
        assertThat(storedJson.at("/generation/savedToDatabase").asBoolean()).isTrue();
        assertThat(generated.at("/generation/savedToDatabase").asBoolean()).isFalse();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM information_schema.columns WHERE table_schema=DATABASE() AND table_name='guides'", Integer.class)).isEqualTo(4);
    }

    @Test
    void assignsDistinctIdsWithoutAutoIncrement() throws IOException {
        long first = service.save(31L, generated()).path("guideId").asLong();
        long second = service.save(31L, generated()).path("guideId").asLong();
        assertThat(first).isNotEqualTo(second);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM guides", Integer.class)).isEqualTo(2);
    }

    @Test
    void rejectsMissingApplicationWithoutCreatingGuide() throws IOException {
        var generated = generated();
        generated.put("applicationId", 999);
        assertThatThrownBy(() -> service.save(999L, generated)).isInstanceOf(GuideGenerationException.class)
                .satisfies(error -> assertThat(((GuideGenerationException) error).code()).isEqualTo("ERR_NOT_FOUND"));
        assertEmpty();
    }

    @Test
    void rechecksApplicationDeletedDuringGeneration() throws IOException {
        service.requireApplication(31L);
        jdbc.update("DELETE FROM applications WHERE application_id=31");
        assertThatThrownBy(() -> service.save(31L, generated())).isInstanceOf(GuideGenerationException.class);
        assertEmpty();
    }

    @Test
    void rejectsDifferentApplicationId() {
        assertThatThrownBy(() -> service.save(999L, generated())).isInstanceOf(GuideGenerationException.class);
        assertEmpty();
    }

    @Test
    void rejectsInvalidGenerationTime() throws IOException {
        var generated = generated();
        generated.put("generatedAt", "invalid time");
        assertThatThrownBy(() -> service.save(31L, generated)).isInstanceOf(GuideGenerationException.class);
        assertEmpty();
    }

    @Test
    void mysqlJsonColumnRejectsInvalidJson() {
        var invalid = new GuideRecord(31L, "not-json", LocalDateTime.of(2026, 12, 14, 1, 2, 3));
        invalid.setGuideId(123L);
        assertThatThrownBy(() -> mapper.insert(invalid)).isInstanceOf(DataAccessException.class);
        assertEmpty();
    }

    private ObjectNode generated() throws IOException {
        ObjectNode result = (ObjectNode) json.readTree(Path.of("docs/examples/guide-response.json").toFile());
        result.remove("guideId");
        result.put("applicationId", 31).put("generatedAt", "2026-12-14T01:02:03Z");
        result.putObject("generation").put("savedToDatabase", false);
        return result;
    }

    private void assertEmpty() {
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM guides", Integer.class)).isZero();
    }
}
