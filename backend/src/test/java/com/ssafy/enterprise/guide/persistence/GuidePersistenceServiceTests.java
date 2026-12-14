package com.ssafy.enterprise.guide.persistence;

import java.time.LocalDateTime;

import org.junit.jupiter.api.Test;
import org.springframework.dao.DuplicateKeyException;
import tools.jackson.databind.ObjectMapper;

import com.ssafy.enterprise.guide.ai.GuideGenerationException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class GuidePersistenceServiceTests {

    @Test
    void retriesIdCollisionWithoutChangingGenerationTimeOrInput() {
        var mapper = mock(GuideMapper.class);
        var ids = mock(GuideIdGenerator.class);
        var json = new ObjectMapper();
        var service = new GuidePersistenceService(mapper, json, ids);
        var generated = json.createObjectNode().put("schemaVersion", "guide-response-v4")
                .put("applicationId", 31).put("generatedAt", "2026-12-14T01:02:03Z");
        generated.putObject("generation").put("savedToDatabase", false);
        when(mapper.lockApplication(31L)).thenReturn(31L);
        when(ids.nextId()).thenReturn(1L, 2L);
        when(mapper.insert(any())).thenThrow(new DuplicateKeyException("private collision details")).thenAnswer(call -> {
            GuideRecord row = call.getArgument(0);
            assertThat(row.getGuideId()).isEqualTo(2);
            assertThat(row.getApplicationId()).isEqualTo(31);
            assertThat(row.getCreatedAt()).isEqualTo(LocalDateTime.of(2026, 12, 14, 1, 2, 3));
            return 1;
        });
        var saved = service.save(31L, generated);
        assertThat(saved.path("guideId").asLong()).isEqualTo(2);
        assertThat(generated.at("/generation/savedToDatabase").asBoolean()).isFalse();
        verify(mapper, times(2)).insert(any());
    }

    @Test
    void failsSafelyIfAllGeneratedIdsCollide() {
        var mapper = mock(GuideMapper.class);
        var ids = mock(GuideIdGenerator.class);
        var json = new ObjectMapper();
        var generated = json.createObjectNode().put("schemaVersion", "guide-response-v4")
                .put("applicationId", 31).put("generatedAt", "2026-12-14T01:02:03Z");
        when(mapper.lockApplication(31L)).thenReturn(31L);
        when(ids.nextId()).thenReturn(1L);
        when(mapper.insert(any())).thenThrow(new DuplicateKeyException("private collision details"));
        assertThatThrownBy(() -> new GuidePersistenceService(mapper, json, ids).save(31L, generated))
                .isInstanceOf(GuideGenerationException.class).hasNoCause().hasMessageNotContaining("private collision details");
        verify(mapper, times(3)).insert(any());
    }
}
