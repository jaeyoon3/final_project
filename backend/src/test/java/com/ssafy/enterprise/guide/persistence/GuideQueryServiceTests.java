package com.ssafy.enterprise.guide.persistence;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.dao.DataAccessResourceFailureException;
import tools.jackson.databind.ObjectMapper;

import com.ssafy.enterprise.guide.ai.GuideGenerationException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class GuideQueryServiceTests {

    private final GuideMapper mapper = mock(GuideMapper.class);
    private final GuideQueryService service = new GuideQueryService(mapper);

    @Test
    void parsesStoredTextAndRestoresAuthoritativeRowMetadataWithoutWriting() throws Exception {
        var json = new ObjectMapper();
        var original = Files.readString(Path.of("docs/examples/guide-result-json.txt"));
        var row = row(original);
        when(mapper.findByIdAndOwner(1001L, 7L)).thenReturn(row);

        var result = service.findById(1001L, 7L);

        assertThat(result.path("guideId").asLong()).isEqualTo(1001);
        assertThat(result.path("applicationId").asLong()).isEqualTo(31);
        assertThat(result.path("generatedAt").asString()).isEqualTo("2026-12-14T01:02:03Z");
        assertThat(result.path("recommendedExperiences")).isEqualTo(json.readTree(original).path("recommendedExperiences"));
        assertThat(result.path("interviewQuestions").isArray()).isTrue();
        assertThat(row.getResultJson()).isEqualTo(original);
        verify(mapper).findByIdAndOwner(1001L, 7L);
        verifyNoMoreInteractions(mapper);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(longs = {0, -1})
    void rejectsInvalidIdBeforeDatabase(Long id) {
        assertCode(() -> service.findById(id, 7L), "ERR_INVALID_INPUT");
        verifyNoInteractions(mapper);
    }

    @Test
    void missingGuideReturnsNotFound() {
        assertCode(() -> service.findById(1001L, 7L), "ERR_NOT_FOUND");
    }

    @Test
    void hidesDatabaseErrorDetails() {
        when(mapper.findByIdAndOwner(1001L, 7L)).thenThrow(new DataAccessResourceFailureException("private SQL and credentials"));
        assertCode(() -> service.findById(1001L, 7L), "ERR_DB_UNAVAILABLE");
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "private malformed text", "null", "[]", "\"private JSON string\"", "{} {}", "{\"x\":1,\"x\":2}"})
    void rejectsMalformedOrNonObjectTextWithoutLeakingIt(String text) {
        when(mapper.findByIdAndOwner(1001L, 7L)).thenReturn(row(text));
        assertCode(() -> service.findById(1001L, 7L), "ERR_INTERNAL_ERROR");
    }

    private static GuideRecord row(String text) {
        var row = new GuideRecord(31L, text, LocalDateTime.of(2026, 12, 14, 1, 2, 3));
        row.setGuideId(1001L);
        return row;
    }

    private static void assertCode(Runnable action, String code) {
        assertThatThrownBy(action::run).isInstanceOfSatisfying(GuideGenerationException.class,
                exception -> assertThat(exception.code()).isEqualTo(code))
                .hasNoCause().hasMessageNotContaining("private");
    }
}
