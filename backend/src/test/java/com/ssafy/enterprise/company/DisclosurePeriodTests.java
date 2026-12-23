package com.ssafy.enterprise.company;

import com.ssafy.enterprise.company.DartCalendarClient.Disclosure;
import com.ssafy.enterprise.company.DartReportXml.EvidencePassage;
import java.io.IOException;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.env.MockEnvironment;
import tools.jackson.databind.ObjectMapper;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class DisclosurePeriodTests {
    private static final Disclosure ANNUAL = filing("20260313001051", "사업보고서 (2025.12)");
    private static final Disclosure MAY = filing("20260515002912", "분기보고서 (2026.03)");
    private static final Disclosure AUG = filing("20260814004191", "반기보고서 (2026.06)");
    private static final Disclosure NOV = filing("20261113001567", "분기보고서 (2026.09)");
    private static final Disclosure PRIOR_HALF = filing("20250812004191", "반기보고서 (2025.06)");
    private static final Disclosure PRIOR_Q3 = filing("20251112004191", "분기보고서 (2025.09)");
    private static final List<EvidencePassage> BEFORE = product("개발");
    private static final List<EvidencePassage> NOW = product("양산");

    private final DisclosureCalendarController calendar = mock(DisclosureCalendarController.class);
    private final DartReportClient dart = mock(DartReportClient.class);
    private final DisclosureChangeController api = new DisclosureChangeController(calendar, dart);
    private final DisclosureChangeMapper mapper = mock(DisclosureChangeMapper.class);

    private DisclosureChangeController freshController(DartReportClient reports) {
        return new DisclosureChangeController(calendar, reports, new DisclosureChangeStore(mapper, new ObjectMapper()));
    }

    private static Disclosure filing(String number, String title) {
        var date = LocalDate.parse(number.substring(0, 8), DateTimeFormatter.BASIC_ISO_DATE);
        return new Disclosure(number, title, date, "https://dart.fss.or.kr/dsaf001/main.do?rcpNo=" + number);
    }

    private static List<EvidencePassage> product(String state) {
        return List.of(new EvidencePassage("6. 연구개발활동 · 제품", "제품 AB111 " + state));
    }

    private void year(int year, Disclosure... rows) {
        when(calendar.calendar(1, year)).thenReturn(new DisclosureCalendarController.Calendar(
                year, OffsetDateTime.now(), List.of(rows)));
    }

    @Test
    void sixReceiptsIncludeTwoCorrectionsOfOneAnnualReportAndMayIsTheThirdPeriod() throws Exception {
        var mayCorrection = filing("20260515002626", "[기재정정]사업보고서 (2025.12)");
        var augustCorrection = filing("20260814002787", "[기재정정]사업보고서 (2025.12)");
        var rows = List.of(ANNUAL, mayCorrection, NOV, MAY, augustCorrection, AUG);
        assertEquals(List.of(NOV, AUG, MAY, augustCorrection),
                ReportPeriod.forYear(rows, 2026).stream().map(ReportPeriod::filing).toList());

        year(2026, rows.toArray(Disclosure[]::new));
        when(dart.comparisonPassages(AUG.rceptNo(), NOV.rceptNo()))
                .thenReturn(new DartReportClient.PassagePair(NOW, NOW));
        when(dart.earlierPassages(MAY.rceptNo())).thenReturn(BEFORE);
        var changes = api.changes(1, 2026);
        assertEquals(NOV, changes.current());
        assertEquals(AUG, changes.previous());
        assertEquals(MAY, changes.wider().previous());
        assertEquals(NOV, changes.wider().current());
        assertEquals(MAY, changes.earlier().previous());
        assertEquals(AUG, changes.earlier().current());
        verify(dart).comparisonPassages(AUG.rceptNo(), NOV.rceptNo());
        verify(dart).earlierPassages(MAY.rceptNo());
        verifyNoMoreInteractions(dart);
        verify(calendar, never()).calendar(1, 2025);
    }

    @Test
    void lateAndSameDayCorrectionsCannotBecomeTheLatestPeriodOrDisplaceNewerAmendments() {
        var older = filing("20261213000001", "[기재정정] 반기보고서 (2026.06)");
        var latest = filing("20261213000002", "[기재정정] 반기 보고서 (2026.06)");
        var rows = List.of(ANNUAL, NOV, latest, older, AUG,
                filing("20261214000001", "[첨부정정]분기보고서 (2026.09)"),
                filing("20261214000002", "사업보고서 (2026.12) 철회"),
                filing("20261214000003", "분기보고서 (2026.13)"),
                filing("20261214000004", "분기보고서 (2027.03)"),
                filing("20261214000005", "[기재정정]사업보고서"),
                filing("20261214000006", "분기보고서 제출 지연 공지"),
                PRIOR_Q3);
        assertEquals(List.of(NOV, latest, ANNUAL),
                ReportPeriod.forYear(rows, 2026).stream().map(ReportPeriod::filing).toList());
    }

    @Test
    void updatedThirdPeriodInvalidatesTheCacheWithoutChangingTheLatestPair() throws Exception {
        var correction = filing("20261204000001", "[기재정정]분기보고서 (2026.03)");
        year(2026, NOV, AUG, MAY);
        when(dart.comparisonPassages(AUG.rceptNo(), NOV.rceptNo()))
                .thenReturn(new DartReportClient.PassagePair(NOW, NOW));
        when(dart.earlierPassages(MAY.rceptNo())).thenReturn(BEFORE);
        when(dart.earlierPassages(correction.rceptNo())).thenReturn(NOW);
        assertEquals(MAY, api.changes(1, 2026).wider().previous());

        year(2026, NOV, correction, AUG, MAY);
        var changed = api.changes(1, 2026);
        assertEquals(NOV, changed.current());
        assertEquals(AUG, changed.previous());
        assertNull(changed.wider());
        assertSame(changed, api.changes(1, 2026));
        verify(dart).earlierPassages(correction.rceptNo());
        verify(calendar, never()).calendar(1, 2025);
    }

    @Test
    void aPriorYearCannotReplaceTheSelectedYearOrCompareAnAmendmentToItsOwnOriginal() throws Exception {
        var correction = filing("20260212000001", "[기재정정]반기보고서 (2025.06)");
        year(2026, correction);
        year(2025, PRIOR_HALF, PRIOR_Q3);
        var result = api.changes(1, 2026);
        assertEquals(correction, result.current());
        assertNull(result.previous());
        assertEquals("INSUFFICIENT", result.status());
        verify(dart, never()).comparisonPassages(anyString(), anyString());
    }

    @Test
    void commonBusinessTextCanSupplyWiderComparisonWithoutSectorKeywords() throws Exception {
        year(2026, NOV, AUG, MAY);
        String scope = "2. 주요 제품 · 공통 본문 · 설계";
        var quote = "당사는 선박용 신호장치를 자체 설계하여 국내외 항만 고객에게 제공하고 있습니다.";
        var before = List.of(new EvidencePassage(scope, quote));
        var now = List.of(new EvidencePassage(scope, quote.replace("자체 설계하여", "협력사와 공동으로 설계하여")));
        when(dart.comparisonPassages(AUG.rceptNo(), NOV.rceptNo()))
                .thenReturn(new DartReportClient.PassagePair(now, now));
        when(dart.earlierPassages(MAY.rceptNo())).thenReturn(before);
        var result = api.changes(1, 2026);
        assertEquals(List.of(AUG, MAY), result.checkedAgainst());
        assertTrue(result.highlights().isEmpty());
        assertEquals(MAY, result.wider().previous());
        assertEquals(quote, result.wider().highlights().getFirst().previousQuote());
        assertTrue(result.wider().highlights().getFirst().description().contains("협력사와 공동"));
    }

    @Test
    void marchFiscalYearShowsSuccessfulChecksEvenWhenAllRulesFindNothing() throws Exception {
        var current = filing("20261109000267", "반기보고서 (2026.09)");
        var quarter = filing("20260810000423", "분기보고서 (2026.06)");
        var annual = filing("20260611000685", "사업보고서 (2026.03)");
        var correction = filing("20260409002920", "[기재정정]반기보고서 (2025.09)");
        var otherQuarter = filing("20260213002177", "분기보고서 (2025.12)");
        year(2026, current, quarter, annual, correction, otherQuarter);
        when(dart.comparisonPassages(quarter.rceptNo(), current.rceptNo()))
                .thenReturn(new DartReportClient.PassagePair(NOW, NOW));
        when(dart.earlierPassages(annual.rceptNo())).thenReturn(NOW);
        when(dart.earlierPassages(correction.rceptNo())).thenReturn(NOW);
        var result = api.changes(1, 2026);
        assertEquals(List.of(quarter, annual, correction), result.checkedAgainst());
        assertEquals("NO_MATCH", result.status());
        assertNull(result.wider());
        verify(dart, never()).earlierPassages(otherQuarter.rceptNo());
    }

    @Test
    void riskWordingRequiresAnUnambiguousCompanyAndMatchingPolicy() {
        String section = "1. 사업의 개요 · 본문";
        var company = new EvidencePassage(section, "■ 가상증권㈜");
        var prior = new EvidencePassage(section, "리스크 관리와 효율적인 자산 배분을 통해 안정적인 성장을 이어가겠습니다.");
        var next = new EvidencePassage(section, "리스크 관리와 자산 배분에 힘쓰고 AI 기반 불완전판매 모니터링 시스템을 활용한 내부통제 강화에 힘쓰겠습니다.");
        var old = List.of(company, prior);
        var latest = List.of(company, next);
        var change = DisclosureHighlights.controlWording(old, latest).getFirst();
        assertEquals("CHANGED", change.kind());
        assertEquals(prior.text(), change.previousQuote());
        assertEquals(next.text(), change.currentQuote());
        assertEquals("AI 기반 불완전판매 모니터링", ResearchChanges.interests(latest).getFirst().topic());
        assertTrue(DisclosureHighlights.controlWording(List.of(new EvidencePassage(section, "■ 다른증권㈜"), prior), latest).isEmpty());
        assertTrue(DisclosureHighlights.controlWording(List.of(company, prior, prior), latest).isEmpty());
        assertTrue(DisclosureHighlights.controlWording(latest, latest).isEmpty());
    }

    @Test
    void sameTypeFromPriorCalendarCanSupplyEvidenceBeyondTheThirdPeriod() throws Exception {
        year(2026, AUG, MAY, ANNUAL);
        year(2025, PRIOR_Q3, PRIOR_HALF);
        when(dart.comparisonPassages(MAY.rceptNo(), AUG.rceptNo()))
                .thenReturn(new DartReportClient.PassagePair(NOW, NOW));
        when(dart.earlierPassages(ANNUAL.rceptNo())).thenReturn(NOW);
        when(dart.earlierPassages(PRIOR_HALF.rceptNo())).thenReturn(BEFORE);
        var result = api.changes(1, 2026);
        assertEquals("NO_MATCH", result.status());
        assertEquals(PRIOR_HALF, result.wider().previous());
        assertEquals(AUG, result.wider().current());
        assertNull(result.earlier());
        assertSame(result, api.changes(1, 2026));
        verify(calendar).calendar(1, 2025);
        verify(dart).comparisonPassages(MAY.rceptNo(), AUG.rceptNo());
        verify(dart).earlierPassages(ANNUAL.rceptNo());
        verify(dart).earlierPassages(PRIOR_HALF.rceptNo());
        verifyNoMoreInteractions(dart);
    }

    @Test
    void anOlderCorrectionDoesNotSkipTheLatestPeriodInThePreviousCalendar() throws Exception {
        var old = filing("20260415000001", "[기재정정]사업보고서 (2024.12)");
        year(2026, old, ANNUAL);
        year(2025, PRIOR_Q3, PRIOR_HALF);
        when(dart.comparisonPassages(PRIOR_Q3.rceptNo(), ANNUAL.rceptNo()))
                .thenReturn(new DartReportClient.PassagePair(BEFORE, NOW));
        var result = api.changes(1, 2026);
        assertEquals(ANNUAL, result.current());
        assertEquals(PRIOR_Q3, result.previous());
        assertEquals("CHANGED", result.status());
        verify(calendar).calendar(1, 2025);
        verify(dart).earlierPassages(PRIOR_HALF.rceptNo());
        verify(dart, never()).earlierPassages(old.rceptNo());
    }

    @Test
    void optionalSameTypeFailurePreservesAnEarlierFinding() throws Exception {
        year(2026, AUG, MAY, ANNUAL);
        year(2025, PRIOR_Q3, PRIOR_HALF);
        when(dart.comparisonPassages(MAY.rceptNo(), AUG.rceptNo()))
                .thenReturn(new DartReportClient.PassagePair(NOW, List.of()));
        when(dart.earlierPassages(ANNUAL.rceptNo())).thenReturn(BEFORE);
        when(dart.earlierPassages(PRIOR_HALF.rceptNo())).thenThrow(new IOException("unavailable"));
        var result = api.changes(1, 2026);
        assertEquals(ANNUAL, result.earlier().previous());
        assertEquals(MAY, result.earlier().current());
        assertNull(result.wider());
    }

    @Test
    void aSingleReportCannotPublishAPermanentComparison() throws Exception {
        year(2026, NOV);
        year(2025);
        when(dart.earlierPassages(NOV.rceptNo())).thenReturn(NOW);
        assertEquals("INSUFFICIENT", freshController(dart).changes(1, 2026).status());
        verifyNoInteractions(mapper);
    }

    @Test
    void failedThirdDownloadIsNotPersistedAsNoMatchAndCanRecoverAfterRestart() throws Exception {
        year(2026, NOV, AUG, MAY);
        when(dart.comparisonPassages(AUG.rceptNo(), NOV.rceptNo()))
                .thenReturn(new DartReportClient.PassagePair(NOW, NOW));
        when(dart.earlierPassages(MAY.rceptNo())).thenThrow(new IOException("temporary")).thenReturn(BEFORE);
        var partial = freshController(dart).changes(1, 2026);
        assertEquals("NO_MATCH", partial.status());
        assertNull(partial.wider());
        verify(mapper, never()).save(any(), anyString());

        var complete = freshController(dart).changes(1, 2026);
        assertEquals(MAY, complete.wider().previous());
        verify(mapper).save(any(), anyString());
    }

    @Test
    void missingPriorCalendarKeepsThePrimaryEvidenceWithoutPublishingAnIncompleteResult() throws Exception {
        year(2026, NOV, AUG);
        when(calendar.calendar(1, 2025)).thenThrow(new IllegalStateException("temporary"));
        when(dart.comparisonPassages(AUG.rceptNo(), NOV.rceptNo()))
                .thenReturn(new DartReportClient.PassagePair(BEFORE, NOW));
        var result = freshController(dart).changes(1, 2026);
        assertEquals("CHANGED", result.status());
        assertFalse(result.highlights().isEmpty());
        verify(mapper, never()).save(any(), anyString());
    }

    @Test
    void storageReadAndWriteOutageStillReturnsLiveVerifiedChanges() throws Exception {
        year(2026, NOV, AUG, MAY);
        when(mapper.find(any())).thenThrow(new IllegalStateException("read failed"));
        doThrow(new IllegalStateException("write failed")).when(mapper).save(any(), anyString());
        when(dart.comparisonPassages(AUG.rceptNo(), NOV.rceptNo()))
                .thenReturn(new DartReportClient.PassagePair(BEFORE, NOW));
        when(dart.earlierPassages(MAY.rceptNo())).thenReturn(BEFORE);
        var live = freshController(dart).changes(1, 2026);
        assertEquals("CHANGED", live.status());
        assertEquals(BEFORE.getFirst().text(), live.highlights().getFirst().previousQuote());
        assertEquals(NOW.getFirst().text(), live.highlights().getFirst().currentQuote());
        verify(mapper).find(any());
        verify(mapper).save(any(), anyString());
    }

    @Test
    void coldLookupRecoversSameTypeComparisonFromPriorYearWithoutDownloadingAnyXml() throws Exception {
        year(2026, AUG, MAY, ANNUAL);
        year(2025, PRIOR_Q3, PRIOR_HALF);
        when(dart.comparisonPassages(MAY.rceptNo(), AUG.rceptNo()))
                .thenReturn(new DartReportClient.PassagePair(NOW, NOW));
        when(dart.earlierPassages(ANNUAL.rceptNo())).thenReturn(NOW);
        when(dart.earlierPassages(PRIOR_HALF.rceptNo())).thenReturn(BEFORE);
        var first = freshController(dart).changes(1, 2026);
        assertEquals(PRIOR_HALF, first.wider().previous());
        var savedKey = ArgumentCaptor.forClass(DisclosureChangeMapper.Key.class);
        var savedJson = ArgumentCaptor.forClass(String.class);
        verify(mapper).save(savedKey.capture(), savedJson.capture());

        // Only the key including both calendars can hit. A new controller has no in-memory result.
        when(mapper.hasHistory(1, 2026, DisclosureChangeStore.VERSION)).thenReturn(true);
        when(mapper.find(savedKey.getValue())).thenReturn(savedJson.getValue());
        var offline = mock(DartReportClient.class);
        var restored = freshController(offline).changes(1, 2026);
        assertEquals(first, restored);
        verifyNoInteractions(offline);
        verify(calendar, times(2)).calendar(1, 2025);
        verify(mapper).save(any(), anyString());
    }

    @Test
    void aManualPriorYearRefreshInvalidatesOnlyTheCachedCrossYearComparison() throws Exception {
        var clock = mock(Clock.class);
        when(clock.getZone()).thenReturn(ZoneId.of("Asia/Seoul"));
        var now = Instant.parse("2026-12-22T00:00:00Z");
        when(clock.instant()).thenReturn(now);
        var client = mock(DartCalendarClient.class);
        var companies = mock(CompanyProfileMapper.class);
        when(companies.target(1)).thenReturn(new CompanyProfileMapper.Target(1, "12345678", "테스트"));
        var local = new DisclosureCalendarController(companies, client,
                new MockEnvironment().withProperty("OPENDART_API_KEY", "fixture"), clock);
        var controller = new DisclosureChangeController(local, dart);
        var amendment = filing("20251212000001", "[기재정정]분기보고서 (2025.09)");
        when(client.fetch("fixture", "12345678", LocalDate.of(2026, 12, 22))).thenReturn(List.of(ANNUAL));
        var end = LocalDate.of(2025, 12, 31);
        when(client.fetch("fixture", "12345678", end)).thenReturn(List.of(PRIOR_Q3, PRIOR_HALF))
                .thenReturn(List.of(amendment, PRIOR_Q3, PRIOR_HALF));
        when(dart.comparisonPassages(anyString(), eq(ANNUAL.rceptNo())))
                .thenReturn(new DartReportClient.PassagePair(BEFORE, NOW));
        var old = controller.changes(1, 2026);
        assertEquals(PRIOR_Q3, old.previous());
        assertSame(old, controller.changes(1, 2026));
        verify(client).fetch("fixture", "12345678", end);
        when(clock.instant()).thenReturn(now.plusSeconds(1));
        local.check(1, 2025);
        assertEquals(amendment, controller.changes(1, 2026).previous());
        verify(client, times(2)).fetch("fixture", "12345678", end);
        verify(dart).comparisonPassages(amendment.rceptNo(), ANNUAL.rceptNo());
    }
}
