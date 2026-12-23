package com.ssafy.enterprise.company;

import com.ssafy.enterprise.company.DisclosureBriefMapper.Row;
import com.ssafy.enterprise.company.DisclosureBriefStore.Item;
import com.ssafy.enterprise.company.DisclosureBriefStore.Key;
import com.ssafy.enterprise.company.DisclosureBriefStore.Snapshot;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.*;

class DisclosureBriefStoreTests {
    private static final Key KEY = new Key(1, 2025, "BUSINESS", "model", "v1", "a".repeat(64));
    private static final String RECEIPT = "20251230000001";
    private static final List<String> REVIEWED = List.of(RECEIPT, "20251015000001");
    private static final String URL = "https://dart.fss.or.kr/dsaf001/main.do?rcpNo=" + RECEIPT;
    private static final Item SOURCE = new Item(RECEIPT, "반기보고서 (2025.10)", "2025-12-30", URL,
            "사업의 개요", "배송 거점을 지역별로 운영합니다.", "보고서는 지역별 배송 거점 운영을 설명합니다.",
            "지역별로 배송 품질을 어떻게 측정하겠어요?");
    private final DisclosureBriefMapper mapper = mock(DisclosureBriefMapper.class);
    private final ObjectMapper json = new ObjectMapper();
    private final String receiptsJson = json.writeValueAsString(REVIEWED);
    private final DisclosureBriefStore store = new DisclosureBriefStore(mapper, json);

    private Item changed(String field, String value) {
        ObjectNode row = json.valueToTree(SOURCE);
        row.put(field, value);
        return json.treeToValue(row, Item.class);
    }

    @Test
    void missingSnapshotAndCompletedEmptyReviewAreDistinct() {
        assertThat(store.find(KEY)).isEmpty();
        store.save(KEY, REVIEWED, List.of());
        verify(mapper).save(KEY, receiptsJson, "[]");
        when(mapper.find(KEY)).thenReturn(new Row(receiptsJson, "[]"));
        assertThat(store.find(KEY)).contains(new Snapshot(REVIEWED, List.of()));
    }

    @Test
    void severalPassagesOfOneReportRoundTripWithTheirOriginalText() {
        var passages = List.of(SOURCE, changed("quote", "제품의 포장 상태를 출고 전에 확인합니다."),
                changed("quote", "가".repeat(700)));
        store.save(KEY, REVIEWED, passages);
        var captured = ArgumentCaptor.forClass(String.class);
        verify(mapper).save(eq(KEY), eq(receiptsJson), captured.capture());
        when(mapper.find(KEY)).thenReturn(new Row(receiptsJson, captured.getValue()));
        assertThat(store.find(KEY)).contains(new Snapshot(REVIEWED, passages));
        assertThrows(IllegalStateException.class, () -> store.save(KEY, REVIEWED, List.of(SOURCE, SOURCE)));
        assertThrows(IllegalStateException.class, () -> store.save(KEY, REVIEWED,
                List.of(SOURCE, changed("title", "다른 보고서"))));
    }

    @Test
    void verifiesReviewedReceiptsEvenWhenThereAreNoFindingsAndRejectsUnreviewedSources() {
        for (var receipts : List.of(List.<String>of(), List.of("bad"), List.of("20250230000001"),
                List.of("20241230000001"), List.of(RECEIPT, RECEIPT),
                List.of(RECEIPT, "20250101000001", "20250101000002", "20250101000003", "20250101000004"))) {
            assertThrows(IllegalStateException.class, () -> store.save(KEY, receipts, List.of()));
            when(mapper.find(KEY)).thenReturn(new Row(json.writeValueAsString(receipts), "[]"));
            assertThrows(IllegalStateException.class, () -> store.find(KEY));
        }
        for (String damaged : List.of("null", "{}", "[null]", "[" + RECEIPT + "]")) {
            when(mapper.find(KEY)).thenReturn(new Row(damaged, "[]"));
            assertThrows(IllegalStateException.class, () -> store.find(KEY));
        }
        var other = List.of("20251015000001");
        assertThrows(IllegalStateException.class, () -> store.save(KEY, other, List.of(SOURCE)));
        when(mapper.find(KEY)).thenReturn(new Row(json.writeValueAsString(other), json.writeValueAsString(List.of(SOURCE))));
        assertThrows(IllegalStateException.class, () -> store.find(KEY));
        verify(mapper, never()).save(any(), any(), any());
    }

    @Test
    void invalidCitationsAndAnswersAreRejectedWhenWritingAndReading() {
        for (var invalid : List.of(
                changed("rceptNo", "broken"), changed("publishedOn", "2025-02-30"),
                changed("publishedOn", "2025-12-29"), changed("sourceUrl", URL + "0"),
                changed("sourceUrl", URL.replace("dart.fss.or.kr", "example.org")),
                changed("title", " "), changed("section", "가".repeat(181)), changed("quote", "나".repeat(701)),
                changed("quote", ""), changed("summary", "http://example.com"), changed("question", "이 문장은 질문이 아닙니다."))) {
            var items = List.of(invalid);
            assertThrows(IllegalStateException.class, () -> store.save(KEY, REVIEWED, items));
            when(mapper.find(KEY)).thenReturn(new Row(receiptsJson, json.writeValueAsString(items)));
            assertThrows(IllegalStateException.class, () -> store.find(KEY));
        }
        var wrongYear = new Key(1, 2024, KEY.focus(), KEY.model(), KEY.version(), KEY.sourceHash());
        assertThrows(IllegalStateException.class, () -> store.save(wrongYear, REVIEWED, List.of(SOURCE)));
        verify(mapper, never()).save(any(), any(), any());
    }

    @Test
    void malformedSnapshotsDoNotBecomeChargeableMisses() {
        ObjectNode number = json.valueToTree(SOURCE);
        number.put("title", 1234);
        ObjectNode extra = json.valueToTree(SOURCE);
        extra.put("unexpected", true);
        for (var damaged : List.of("not json", "null", "{}", "[null]", "[{}]",
                json.writeValueAsString(List.of(number)), json.writeValueAsString(List.of(extra)),
                json.writeValueAsString(List.of(SOURCE, SOURCE)))) {
            when(mapper.find(KEY)).thenReturn(new Row(receiptsJson, damaged));
            assertThrows(IllegalStateException.class, () -> store.find(KEY));
        }
    }
}
