package com.ssafy.enterprise.company;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import com.ssafy.enterprise.company.DartCalendarClient.Disclosure;
import com.ssafy.enterprise.company.DisclosureCalendarController.Calendar;
import com.ssafy.enterprise.company.DisclosureChangeController.Changes;
import com.ssafy.enterprise.company.DisclosureChangeController.Highlight;
import com.ssafy.enterprise.company.DisclosureChangeController.Interest;
import com.ssafy.enterprise.company.DisclosureChangeController.Wider;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

class GuideDisclosureEvidenceTest {
    private final DisclosureCalendarController calendars = mock(DisclosureCalendarController.class);
    private final DisclosureChangeController changes = mock(DisclosureChangeController.class);
    private final GuideDisclosureEvidence resolver = new GuideDisclosureEvidence(calendars, changes);
    private final Disclosure now = report("20261116001319", "분기보고서", "2026-11-16");
    private final Disclosure previous = report("20260814002448", "반기보고서", "2026-08-14");
    private final Disclosure older = report("20260514002448", "분기보고서", "2026-05-14");
    private final Disclosure event = report("20261117000010", "단일판매ㆍ공급계약체결", "2026-11-17");
    private final Highlight change = new Highlight("클라우드", "통합 제공 문구 추가", "연구개발", "가속기",
            "가속기 통합 제공", List.of("GPU"), "ADDED");
    private final Interest interest = new Interest("AI", "연구개발", "저전력 모델 연구");

    private static Disclosure report(String id, String title, String published) {
        return new Disclosure(id, title, LocalDate.parse(published), "https://dart.fss.or.kr/dsaf001/main.do?rcpNo=" + id);
    }

    private void calendar() {
        when(calendars.calendar(12, 2026, true)).thenReturn(new Calendar(2026, OffsetDateTime.now(),
                List.of(now, previous, older, event)));
    }

    @Test
    void usesIssuerCalendarInSelectionOrderAndOnlyQuotesSelectedPairs() {
        calendar();
        when(changes.changes(12, 2026)).thenReturn(new Changes("CHANGED", previous, now,
                List.of(), List.of(change), null, null, List.of(interest)));
        var result = resolver.resolve(12, List.of(previous.rceptNo(), now.rceptNo(), event.rceptNo(), "20260101000009"));
        assertThat(result.filings()).extracting(GuideDisclosureEvidence.Filing::rceptNo)
                .containsExactly(previous.rceptNo(), now.rceptNo(), event.rceptNo());
        assertThat(result.unverifiedCount()).isOne();
        assertThat(result.summary()).contains(now.rceptNo(), event.title(), "2026-11-16", "저전력 모델 연구")
                .doesNotContain(older.rceptNo(), "20260101000009");
        assertThat(result.changeSummary()).contains(previous.rceptNo(), now.rceptNo(), "가속기 통합 제공", "ADDED");
        verify(calendars).calendar(12, 2026, true);
        verify(changes).changes(12, 2026);
    }

    @Test
    void includesTheVerifiedCurrentTopicWithoutInventingAComparisonForOneReport() {
        calendar();
        when(changes.changes(12, 2026)).thenReturn(new Changes("INSUFFICIENT", null, now,
                List.of(), List.of(), null, null, List.of(interest)));
        var result = resolver.resolve(12, List.of(now.rceptNo()));
        assertThat(result.summary()).contains(now.rceptNo(), interest.quote()).doesNotContain(previous.rceptNo());
        assertThat(result.changeSummary()).isNull();
    }

    @Test
    void separatesNestedTopicAndSectionLabelsFromVerbatimEvidence() {
        calendar();
        var nested = new Interest("금융 · 결제", "사업 · 카드 · 서비스", "처리 대기 · 장애 대응 체계 개선");
        when(changes.changes(12, 2026)).thenReturn(new Changes("INSUFFICIENT", null, now,
                List.of(), List.of(), null, null, List.of(nested)));
        var excerpt = resolver.resolve(12, List.of(now.rceptNo())).summary().lines().toList().getLast();
        assertThat(excerpt.split(" · ", 4)).containsExactly("[보고서 발췌] " + now.rceptNo(),
                "금융·결제", "사업·카드·서비스", nested.quote());
    }

    @Test
    void doesNotLeakAnotherFilingsPassageWhenOnlyTheLatestIsSelected() {
        calendar();
        when(changes.changes(12, 2026)).thenReturn(new Changes("CHANGED", previous, now,
                List.of(), List.of(change), null, null, List.of(interest)));
        var result = resolver.resolve(12, List.of(now.rceptNo()));
        assertThat(result.summary()).contains(interest.quote()).doesNotContain(previous.rceptNo());
        assertThat(result.changeSummary()).isNull();
    }

    @Test
    void acceptsTheSelectedWiderPairWithoutIncludingTheIntermediateFiling() {
        calendar();
        var wider = new Wider(older, now, List.of(), List.of(change));
        when(changes.changes(12, 2026)).thenReturn(new Changes("NO_MATCH", previous, now,
                List.of(), List.of(), null, wider, List.of()));
        var result = resolver.resolve(12, List.of(now.rceptNo(), older.rceptNo()));
        assertThat(result.changeSummary()).contains(older.rceptNo(), now.rceptNo()).doesNotContain(previous.rceptNo());
    }

    @Test
    void preservesVerifiedTitlesOnComparisonFailureAndNeverInventsUnavailableEvidence() {
        calendar();
        when(changes.changes(12, 2026)).thenThrow(new ResponseStatusException(HttpStatus.BAD_GATEWAY));
        var partial = resolver.resolve(12, List.of(now.rceptNo()));
        assertThat(partial.summary()).contains(now.title());
        assertThat(partial.changeSummary()).isNull();
        when(calendars.calendar(99, 2026, true)).thenThrow(new ResponseStatusException(HttpStatus.NOT_FOUND));
        var missing = resolver.resolve(99, List.of(now.rceptNo()));
        assertThat(missing.unverifiedCount()).isOne();
        assertThat(missing.filings()).isEmpty();
        assertThat(missing.summary()).isNull();
        verify(changes, never()).changes(99, 2026);
    }
}
