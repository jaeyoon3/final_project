package com.ssafy.enterprise.company;

import com.ssafy.enterprise.company.DartCalendarClient.Disclosure;
import com.ssafy.enterprise.company.DisclosureCompanyQueueMapper.Target;
import java.io.IOException;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;
import tools.jackson.databind.ObjectMapper;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class DisclosureCompanyWorkTests {
    private static final LocalDate DAY = LocalDate.of(2026, 11, 10);
    private static final Target FIRST = new Target(1, "00000001", 2026);
    private static final Target SECOND = new Target(2, "00000008", 2026);
    private static final Disclosure LATEST = filing("20261110000003", "분기보고서 (2026.09)", DAY);
    private static final Disclosure PRIOR = filing("20251231000002", "반기보고서 (2025.06)", DAY.minusYears(1));
    private final DisclosureCompanyQueueMapper queue = mock(DisclosureCompanyQueueMapper.class);
    private final DartCalendarClient dart = mock(DartCalendarClient.class);
    private final DartReportClient reports = mock(DartReportClient.class);
    private final DisclosureCalendarController ui = mock(DisclosureCalendarController.class);
    private final DisclosureChangeMapper results = mock(DisclosureChangeMapper.class);
    private final DisclosureChangeController comparisons = new DisclosureChangeController(ui, reports,
            new DisclosureChangeStore(results, new ObjectMapper()));
    private final DisclosureCompanyWork work = new DisclosureCompanyWork(queue, comparisons, dart,
            new MockEnvironment().withProperty("OPENDART_API_KEY", "fixture"));

    private static Disclosure filing(String receipt, String title, LocalDate day) {
        return new Disclosure(receipt, title, day, "https://dart.fss.or.kr/dsaf001/main.do?rcpNo=" + receipt);
    }

    private void pending(Target... targets) {
        when(queue.pending(DAY, -1, 5, false)).thenReturn(List.of(targets));
        when(queue.claim(anyLong(), any(), any(), anyString())).thenReturn(1);
        when(queue.finish(anyString(), anyString())).thenReturn(1);
    }

    @Test
    void missingDailyCoverageDoesNotAllowAStaleProviderListToRetireAnAmendment() throws Exception {
        pending(FIRST);
        when(queue.activeReceipts(anyString())).thenReturn(List.of("20261110000004"));
        when(dart.fetchRange("fixture", FIRST.corpCode(), DAY.withDayOfYear(1), DAY, "A", null))
                .thenReturn(List.of(LATEST));
        assertThatThrownBy(() -> work.process(DAY, -1, Instant.MAX, 5)).hasMessage("COMPANY_RETRY");
        verify(queue).finish(anyString(), eq("RETRY"));
        verifyNoInteractions(results, reports, ui);
    }

    @Test
    void quotaStopsTheShardWithoutClaimingAnotherCompany() throws Exception {
        pending(FIRST, SECOND);
        when(dart.fetchRange("fixture", FIRST.corpCode(), DAY.withDayOfYear(1), DAY, "A", null))
                .thenThrow(new DartCalendarClient.QuotaExceeded());
        assertThatThrownBy(() -> work.process(DAY, -1, Instant.MAX, 5)).hasMessage("DART_LIMIT").hasNoCause();
        verify(queue, never()).claim(eq(SECOND.companyId()), any(), any(), anyString());
        verify(queue).finish(anyString(), eq("RETRY"));
        verifyNoInteractions(results, reports, ui);
    }

    @Test
    void crossYearComparisonReadsClosedDaysAndContinuesPastOneTransientFailure() throws Exception {
        pending(FIRST, SECOND);
        when(queue.complete(any(), any())).thenReturn(true);
        when(queue.archived(anyString(), eq(DAY.withDayOfYear(1)), eq(DAY))).thenReturn(List.of(LATEST));
        when(queue.archived(anyString(), eq(LocalDate.of(2025, 1, 1)), eq(LocalDate.of(2025, 12, 31))))
                .thenReturn(List.of(PRIOR));
        when(reports.comparisonPassages(PRIOR.rceptNo(), LATEST.rceptNo())).thenThrow(new IOException("private"))
                .thenReturn(new DartReportClient.PassagePair(List.of(), List.of()));
        assertThatThrownBy(() -> work.process(DAY, -1, Instant.MAX, 5)).hasMessage("COMPANY_RETRY").hasNoCause();
        verify(queue).finish(anyString(), eq("RETRY"));
        verify(queue).finish(anyString(), eq("NO_MATCH"));
        verify(results).save(argThat(key -> key.companyId() == SECOND.companyId() && key.year() == 2026), anyString());
        verify(ui, never()).calendar(anyLong(), anyInt());
        verifyNoInteractions(dart);
    }

    @Test
    void failureToSaveAComparisonDoesNotMarkAReceiptComplete() throws Exception {
        pending(FIRST);
        when(queue.complete(any(), any())).thenReturn(true);
        when(queue.archived(anyString(), eq(DAY.withDayOfYear(1)), eq(DAY))).thenReturn(List.of(LATEST));
        when(queue.archived(anyString(), eq(LocalDate.of(2025, 1, 1)), eq(LocalDate.of(2025, 12, 31))))
                .thenReturn(List.of(PRIOR));
        when(reports.comparisonPassages(anyString(), anyString()))
                .thenReturn(new DartReportClient.PassagePair(List.of(), List.of()));
        doThrow(new IllegalStateException()).when(results).save(any(), anyString());
        assertThatThrownBy(() -> work.process(DAY, -1, Instant.MAX, 5)).hasMessage("COMPANY_RETRY");
        verify(queue).finish(anyString(), eq("RETRY"));
        verify(queue, never()).finish(anyString(), eq("NO_MATCH"));
    }
}
