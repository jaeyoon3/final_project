package com.ssafy.enterprise.company;

import com.ssafy.enterprise.company.DisclosureChangeController.Highlight;
import com.ssafy.enterprise.company.DisclosureInterpretationController.Item;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import tools.jackson.databind.ObjectMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.*;

class DeepComparisonStoreTests {
    private static final String BEFORE = "20260814000001";
    private static final String AFTER = "20261116000001";
    private static final Highlight SOURCE = new Highlight("물류", "센터 수 변경", "영업 현황",
            "물류 센터 한 곳을 운영합니다.", "물류 센터 두 곳을 운영합니다.", List.of("물류"));
    private static final List<Highlight> EVIDENCE = List.of(SOURCE);
    private static final String MEANING = "보고서에 기재된 물류 센터 수가 한 곳에서 두 곳으로 늘었습니다.";
    private static final String QUESTION = "센터별 배송 품질은 어떻게 비교하시겠어요?";
    private static final Item RESULT = new Item(SOURCE.topic(), SOURCE.kind(), SOURCE.section(),
            SOURCE.previousQuote(), SOURCE.currentQuote(), MEANING, QUESTION);
    private final DeepComparisonMapper mapper = mock(DeepComparisonMapper.class);
    private final DeepComparisonStore store = new DeepComparisonStore(mapper, new ObjectMapper());

    private void save(Item... items) {
        store.save(1, BEFORE, AFTER, "model", "v1", EVIDENCE, List.of(items));
    }

    @Test
    void rejectsChangedAttributionAndDuplicateOrUnsafeAnswers() {
        for (var forged : List.of(
                new Item("다른 주제", RESULT.kind(), RESULT.section(), RESULT.previousQuote(), RESULT.currentQuote(), MEANING, QUESTION),
                new Item(RESULT.topic(), "ADDED", RESULT.section(), RESULT.previousQuote(), RESULT.currentQuote(), MEANING, QUESTION),
                new Item(RESULT.topic(), RESULT.kind(), "다른 절", RESULT.previousQuote(), RESULT.currentQuote(), MEANING, QUESTION),
                new Item(RESULT.topic(), RESULT.kind(), RESULT.section(), "가공한 인용", RESULT.currentQuote(), MEANING, QUESTION),
                new Item(RESULT.topic(), RESULT.kind(), RESULT.section(), RESULT.previousQuote(), "가공한 인용", MEANING, QUESTION),
                new Item(RESULT.topic(), RESULT.kind(), RESULT.section(), RESULT.previousQuote(), RESULT.currentQuote(), MEANING, "질문 아님"))) {
            assertThrows(IllegalStateException.class, () -> save(forged));
        }
        assertThrows(IllegalStateException.class, () -> save(RESULT, RESULT));
        assertThrows(IllegalStateException.class, () -> store.save(1, BEFORE, AFTER, "model", "v1", List.of(), List.of()));
        verifyNoInteractions(mapper);
    }

    @Test
    void verifiesTheStoredReferenceBeforeReattachingBothOriginalQuotes() {
        save(RESULT);
        var json = ArgumentCaptor.forClass(String.class);
        verify(mapper).save(any(), json.capture());
        String saved = json.getValue();
        assertThat(saved).contains(QUESTION).doesNotContain(SOURCE.previousQuote(), SOURCE.currentQuote());
        when(mapper.find(any())).thenReturn(saved);
        assertThat(store.find(1, BEFORE, AFTER, "model", "v1", EVIDENCE)).contains(List.of(RESULT));
        var other = new Highlight(SOURCE.topic(), SOURCE.description(), "다른 절",
                SOURCE.previousQuote(), SOURCE.currentQuote(), SOURCE.tags());
        // Even if a record was copied to the wrong key, the individual citation must match.
        assertThrows(IllegalStateException.class, () -> store.find(1, BEFORE, AFTER, "model", "v1", List.of(other)));
    }

    @Test
    void aCorruptRowIsNeverAChargeableMissOrACompletedEmptyReview() {
        save(RESULT);
        var json = ArgumentCaptor.forClass(String.class);
        verify(mapper).save(any(), json.capture());
        String row = json.getValue().substring(1, json.getValue().length() - 1);
        for (var damaged : List.of("{", "{}", "null", "[null]", "[{}]", "[" + row + "," + row + "]",
                json.getValue().replace(QUESTION, "질문 형식 오류"),
                json.getValue().replace("\"id\":1", "\"id\":\"1\""),
                json.getValue().replace("\"id\":1", "\"id\":2"),
                json.getValue().replace("\"id\":1", "\"id\":1,\"extra\":true"))) {
            when(mapper.find(any())).thenReturn(damaged);
            assertThrows(IllegalStateException.class, () -> store.find(1, BEFORE, AFTER, "model", "v1", EVIDENCE));
        }
    }
}
