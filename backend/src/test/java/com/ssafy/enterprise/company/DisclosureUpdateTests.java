package com.ssafy.enterprise.company;

import com.ssafy.enterprise.company.DartCalendarClient.Disclosure;
import com.ssafy.enterprise.company.DartReportXml.EvidencePassage;
import java.io.IOException;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class DisclosureUpdateTests {
    private static final String OVERVIEW = "1. 사업의 개요 · 본문";
    private static final String MARKET = "7. 기타 참고사항 · [기술 부문] · (영업의 개황)";
    private static final String RESEARCH = "6. 연구개발활동 · 모바일";
    private static final String ANCHOR = "당사는 산업용 장비를 제조합니다.";
    private static final String ADDED = "클라우드 기반 분석 서비스를 도입했습니다.";
    private static final Disclosure FIRST = filing("20250813000001");
    private static final Disclosure SECOND = filing("20251113000001");
    private static final Disclosure THIRD = filing("20260331000001");
    private static final Disclosure FOURTH = filing("20260513000001");
    private static final Disclosure FIFTH = filing("20260813000001");
    private final DisclosureCalendarController calendar = mock(DisclosureCalendarController.class);
    private final DartReportClient dart = mock(DartReportClient.class);
    private final DisclosureChangeController api = new DisclosureChangeController(calendar, dart);

    private static Disclosure filing(String receipt) {
        var date = LocalDate.parse(receipt.substring(0, 8), DateTimeFormatter.BASIC_ISO_DATE);
        return new Disclosure(receipt, "분기보고서", date, "https://dart.fss.or.kr/dsaf001/main.do?rcpNo=" + receipt);
    }

    private void year(int year, Disclosure... filings) {
        when(calendar.calendar(1, year)).thenReturn(new DisclosureCalendarController.Calendar(
                year, OffsetDateTime.now(), List.of(filings)));
    }

    private static List<EvidencePassage> text(String section, String message) {
        return List.of(new EvidencePassage(section, message));
    }

    private static List<EvidencePassage> products(String first, String second, String third) {
        return List.of(new EvidencePassage(RESEARCH, "제품 AB111 " + first),
                new EvidencePassage(RESEARCH + " 부품", "제품 AB222 " + second),
                new EvidencePassage(RESEARCH + " 기기", "제품 AB333 " + third));
    }

    @Test
    void sentenceInsertionAndOmissionKeepQuotesOnTheCorrectSide() {
        var shortText = text(OVERVIEW, ANCHOR);
        var longText = text(OVERVIEW, ANCHOR + " " + ADDED);
        var added = DisclosureHighlights.compare(shortText, longText).getFirst();
        assertEquals("ADDED", added.kind());
        assertEquals(ANCHOR, added.previousQuote());
        assertEquals(ADDED, added.currentQuote());
        var removed = DisclosureHighlights.compare(longText, shortText).getFirst();
        assertEquals("REMOVED", removed.kind());
        assertEquals(ADDED, removed.previousQuote());
        assertEquals(ANCHOR, removed.currentQuote());
        assertFalse(removed.description().contains("중단"));
        assertTrue(DisclosureHighlights.compare(longText, List.of()).isEmpty());
        assertTrue(DisclosureHighlights.compare(longText, text(MARKET, ANCHOR)).isEmpty());
        assertTrue(DisclosureHighlights.compare(longText, text(OVERVIEW, "당사는 수출을 확대했습니다.")).isEmpty());
    }

    @Test
    void productListRequiresRetainedSeriesAndOrder() {
        var old = text(RESEARCH, "ㆍA01, A02 출시");
        var now = text(RESEARCH, "ㆍA01, A02, A03 출시");
        assertEquals("ADDED", DisclosureHighlights.compare(old, now).getFirst().kind());
        assertEquals("REMOVED", DisclosureHighlights.compare(now, old).getFirst().kind());
        assertTrue(DisclosureHighlights.compare(old, text(RESEARCH, "ㆍA01, B01, B02 출시")).isEmpty());
        assertTrue(DisclosureHighlights.compare(old, text(RESEARCH, "ㆍA02, A01, A03 출시")).isEmpty());
    }

    @Test
    void modelOmissionChecksAllParagraphsEvenLongOrReformattedOnes() {
        String full = "메모리 AB12 및 AB13을 공급하고 있습니다.";
        String shorter = "메모리 AB12를 공급하고 있습니다.";
        var before = text(MARKET, full);
        var after = text(MARKET, shorter);
        assertEquals("REMOVED", DisclosureHighlights.compare(before, after).getFirst().kind());
        assertEquals("ADDED", DisclosureHighlights.compare(after, before).getFirst().kind());
        for (String retained : List.of("AB 13", "AB13", "ab13")) {
            var note = new ArrayList<>(after);
            note.add(new EvidencePassage(MARKET, "장비 ".repeat(130) + retained + "을 공급합니다."));
            assertTrue(DisclosureHighlights.compare(before, note).isEmpty());
        }
    }

    @Test
    void oneFilingUsesPriorYearAndReturnsEarlierUpdatesEvenWhenLatestHasNoMatch() throws Exception {
        year(2026, THIRD);
        year(2025, FIRST, SECOND);
        var current = text(OVERVIEW, ANCHOR + " " + ADDED);
        when(dart.comparisonPassages(SECOND.rceptNo(), THIRD.rceptNo()))
                .thenReturn(new DartReportClient.PassagePair(current, current));
        when(dart.earlierPassages(FIRST.rceptNo())).thenReturn(text(OVERVIEW, ANCHOR));
        var result = api.changes(1, 2026);
        assertEquals("NO_MATCH", result.status());
        assertEquals(THIRD, result.current());
        assertEquals(SECOND, result.previous());
        assertTrue(result.highlights().isEmpty());
        assertEquals(FIRST, result.earlier().previous());
        assertEquals(SECOND, result.earlier().current());
        assertEquals(ADDED, result.earlier().highlights().getFirst().currentQuote());
        assertSame(result, api.changes(1, 2026));
        verify(calendar).calendar(1, 2025);
        verify(dart).comparisonPassages(SECOND.rceptNo(), THIRD.rceptNo());
        verify(dart).earlierPassages(FIRST.rceptNo());
        verifyNoMoreInteractions(dart);
    }

    @Test
    void oneEarlierPairOnlyFillsMissingHighlightsAndCountsDoNotUseASlot() throws Exception {
        year(2026, FOURTH, THIRD);
        year(2025, FIRST, SECOND);
        var before = new ArrayList<>(products("양산", "양산", "개발"));
        var after = new ArrayList<>(products("양산", "양산", "양산"));
        before.add(new EvidencePassage("1. 사업의 개요", "해외 12개의 종속기업을 운영합니다."));
        after.add(new EvidencePassage("1. 사업의 개요", "해외 11개의 종속기업을 운영합니다."));
        when(dart.comparisonPassages(THIRD.rceptNo(), FOURTH.rceptNo()))
                .thenReturn(new DartReportClient.PassagePair(before, after));
        when(dart.earlierPassages(SECOND.rceptNo())).thenReturn(products("개발", "개발", "개발"));
        var result = api.changes(1, 2026);
        assertEquals(1, result.issues().size());
        assertEquals(1, result.highlights().size());
        assertEquals("CHANGED", result.highlights().getFirst().kind());
        assertEquals(2, result.earlier().highlights().size());
        assertEquals(SECOND, result.earlier().previous());
        assertEquals(THIRD, result.earlier().current());
        verify(dart, never()).earlierPassages(FIRST.rceptNo());
    }

    @Test
    void enoughCurrentChangesNeedNoEarlierDownloadOrCalendar() throws Exception {
        year(2026, THIRD, FOURTH);
        when(dart.comparisonPassages(THIRD.rceptNo(), FOURTH.rceptNo())).thenReturn(
                new DartReportClient.PassagePair(products("개발", "개발", "개발"), products("양산", "출시", "양산")));
        var result = api.changes(1, 2026);
        assertEquals(3, result.highlights().size());
        assertNull(result.earlier());
        verify(calendar, never()).calendar(1, 2025);
        verify(dart, never()).earlierPassages(anyString());
    }

    @Test
    void extraDownloadFailurePreservesLatestAndDoesNotTryOtherYears() throws Exception {
        year(2026, FOURTH, FIFTH, THIRD);
        when(dart.comparisonPassages(FOURTH.rceptNo(), FIFTH.rceptNo())).thenReturn(
                new DartReportClient.PassagePair(text(OVERVIEW, ANCHOR), text(OVERVIEW, ANCHOR + " " + ADDED)));
        when(dart.earlierPassages(THIRD.rceptNo())).thenThrow(new IOException("supplier offline"));
        var result = api.changes(1, 2026);
        assertEquals("CHANGED", result.status());
        assertEquals(ADDED, result.highlights().getFirst().currentQuote());
        assertNull(result.earlier());
        verify(calendar, never()).calendar(1, 2025);
    }

    @Test
    void emptySelectedYearNeverPresentsPriorYearAsCurrent() {
        year(2026);
        assertEquals("INSUFFICIENT", api.changes(1, 2026).status());
        verify(calendar, never()).calendar(1, 2025);
        verifyNoInteractions(dart);
    }
}
