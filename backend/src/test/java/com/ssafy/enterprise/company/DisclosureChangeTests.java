package com.ssafy.enterprise.company;

import com.ssafy.enterprise.company.DartCalendarClient.Disclosure;
import com.ssafy.enterprise.company.DartReportXml.EvidencePassage;
import java.io.IOException;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class DisclosureChangeTests {
    private final DisclosureCalendarController calendar = mock(DisclosureCalendarController.class);
    private final DartReportClient dart = mock(DartReportClient.class);
    private final DisclosureChangeController api = new DisclosureChangeController(calendar, dart);
    private final Disclosure half = filing("20260814003699", "반기보고서 (2026.06)");
    private final Disclosure quarter = filing("20261116001482", "[기재정정]분기보고서 (2026.09)");

    private static Disclosure filing(String number, String title) {
        return new Disclosure(number, title, LocalDate.parse(number.substring(0, 8),
                java.time.format.DateTimeFormatter.BASIC_ISO_DATE), "https://dart.fss.or.kr/dsaf001/main.do?rcpNo=" + number);
    }

    private void rows(Disclosure... rows) {
        when(calendar.calendar(1, 2026)).thenReturn(new DisclosureCalendarController.Calendar(
                2026, OffsetDateTime.now(), List.of(rows)));
    }

    private static List<EvidencePassage> text(String quote) {
        return List.of(new EvidencePassage("1. 사업의 개요", quote));
    }

    @Test
    void selectsLatestTwoIncludingCorrectionAndReusesTheirVerifiedQuotes() throws Exception {
        rows(half, filing("20260101000001", "사업보고서 (2025.12)"), quarter,
                filing("20261201000001", "임원ㆍ주요주주특정증권등소유상황보고서"));
        String original = "당사는 해외 9개 지역총괄과 309개의 종속기업으로 구성된 기업입니다.";
        String changed = original.replace("309", "305");
        when(dart.comparisonPassages(half.rceptNo(), quarter.rceptNo()))
                .thenReturn(new DartReportClient.PassagePair(text(original), text(changed)));
        var result = api.changes(1, 2026);
        assertEquals("CHANGED", result.status());
        assertEquals(half, result.previous());
        assertEquals(quarter, result.current());
        assertEquals(List.of(new DisclosureChangeController.Change("종속기업", "309개 → 305개", original, changed)),
                result.issues());
        assertEquals(result, api.changes(1, 2026));
        verify(dart).comparisonPassages(half.rceptNo(), quarter.rceptNo());
    }

    @Test
    void comparesOnlyUniqueExplicitTotalsAndKeepsBothOriginalSentences() {
        String first = "당사는 영상본부와 기획본부 등 총 5개의 사업본부와 7개의 종속회사를 운영하고 있습니다.";
        String next = "당사는 영상본부 등 총 4개의 사업본부와 7개의 종속회사를 운영하고 있습니다.";
        String patents = "현재 당사는 소프트웨어를 개발·운영 중이며, 총 6건의 특허 등록도 완료한 상태입니다.";
        String newer = patents.replace("개발·운영", "개발· 운영").replace("6건", "7건");
        String research = "6. 주요계약 및 연구개발활동";
        var old = List.of(text(first).getFirst(), new EvidencePassage(research, patents));
        var now = List.of(text(next).getFirst(), new EvidencePassage(research, newer));
        assertEquals(List.of(new DisclosureChangeController.Change("사업본부", "5개 → 4개", first, next),
                        new DisclosureChangeController.Change("특허 등록", "6건 → 7건", patents, newer)),
                DisclosureChangeController.compare(old, now));
        for (var other : List.of(next.replace("영상", "해외 영상"), next + " " + next, next.replace("7개", "9개")))
            assertTrue(DisclosureChangeController.compare(old, text(other)).isEmpty());
        for (var other : List.of(newer.replace("등록", "출원"), newer.replace("현재", "전년도에"),
                newer.replace("완료한 상태입니다", "계획 중입니다")))
            assertTrue(DisclosureChangeController.compare(old, List.of(new EvidencePassage(research, other))).isEmpty());
    }

    @Test
    void noDifferenceOrAmbiguousSentencesDoNotProduceAClaim() throws Exception {
        rows(half, quarter);
        var before = text("국내에서는 36개의 종속기업이 사업을 운영하고 있습니다.");
        when(dart.comparisonPassages(anyString(), anyString()))
                .thenReturn(new DartReportClient.PassagePair(before, before));
        assertEquals("NO_MATCH", api.changes(1, 2026).status());
        for (var after : List.of("해외에서는 37개의 종속기업이 사업을 운영하고 있습니다.",
                "국내에서는 37개의 종속기업이 사업을 운영하고 있습니다. 국내에서는 42개의 종속기업이 있습니다.",
                "국내에서는 37개의 종속기업이 사업을 운영하고 있", "국내에서는 2026년부터 사업을 운영합니다.")) {
            assertTrue(DisclosureChangeController.compare(before, text(after)).isEmpty());
        }
    }

    @Test
    void oneFilingCanSupplyCurrentTopicsButNeverAChange() throws Exception {
        rows(quarter);
        when(calendar.calendar(1, 2025)).thenReturn(new DisclosureCalendarController.Calendar(
                2025, OffsetDateTime.now(), List.of()));
        String quote = "기업 고객을 위한 클라우드 기반 데이터 분석 플랫폼을 개발하고 운영합니다.";
        when(dart.earlierPassages(quarter.rceptNo())).thenReturn(
                List.of(new EvidencePassage("1. 사업의 개요 · 본문", quote)));
        var result = api.changes(1, 2026);
        assertEquals("INSUFFICIENT", result.status());
        assertNull(result.previous());
        assertEquals(quarter, result.current());
        assertTrue(result.highlights().isEmpty());
        assertEquals(quote, result.interests().getFirst().quote());
        verify(dart).earlierPassages(quarter.rceptNo());
        verifyNoMoreInteractions(dart);
    }

    @Test
    void supplierFailureIsNotReportedAsNoChangeOrCached() throws Exception {
        rows(half, quarter);
        when(dart.comparisonPassages(anyString(), anyString())).thenThrow(new IOException("private"))
                .thenReturn(new DartReportClient.PassagePair(List.of(), List.of()));
        var failure = assertThrows(ResponseStatusException.class, () -> api.changes(1, 2026));
        assertEquals(502, failure.getStatusCode().value());
        assertFalse(failure.getMessage().contains("private"));
        assertEquals("NO_MATCH", api.changes(1, 2026).status());
    }
}
