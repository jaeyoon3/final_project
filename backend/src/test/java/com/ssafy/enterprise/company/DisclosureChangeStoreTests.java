package com.ssafy.enterprise.company;

import com.ssafy.enterprise.company.DartCalendarClient.Disclosure;
import com.ssafy.enterprise.company.DisclosureChangeController.*;
import com.ssafy.enterprise.company.DisclosureChangeMapper.Key;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import tools.jackson.databind.ObjectMapper;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class DisclosureChangeStoreTests {
    private static Disclosure filing(String receipt, String title) {
        return new Disclosure(receipt, title, LocalDate.parse(receipt.substring(0, 8), DateTimeFormatter.BASIC_ISO_DATE),
                "https://dart.fss.or.kr/dsaf001/main.do?rcpNo=" + receipt);
    }

    private static final Disclosure NOW = filing("20261113001567", "분기보고서 (2026.09)");
    private static final Disclosure PREV = filing("20260814004191", "반기보고서 (2026.06)");
    private static final Disclosure OLD = filing("20260515002912", "분기보고서 (2026.03)");
    private static final List<ReportPeriod> REPORTS = ReportPeriod.forYear(List.of(OLD, NOW, PREV), 2026);
    private static final Highlight EVENT = new Highlight("모바일", "개발 완료", "연구개발",
            "앱 개발", "앱 출시", List.of("서비스"), "CHANGED");
    private static final Changes EMPTY = new Changes("NO_MATCH", PREV, NOW, List.of(), List.of(), null);
    private final DisclosureChangeMapper mapper = mock(DisclosureChangeMapper.class);
    private final ObjectMapper json = new ObjectMapper();
    private final DisclosureChangeStore store = new DisclosureChangeStore(mapper, json);
    private final Key key = store.key(96680, 2026, REPORTS, false);

    private void roundTrip(Changes original) {
        store.save(key, REPORTS, original);
        var contents = ArgumentCaptor.forClass(String.class);
        verify(mapper).save(eq(key), contents.capture());
        when(mapper.find(key)).thenReturn(contents.getValue());
        var fresh = new DisclosureChangeStore(mapper, new ObjectMapper());
        assertEquals(original, fresh.find(key, REPORTS).orElseThrow());
    }

    @Test
    void distinguishesCacheMissFromConfirmedEmptyComparison() {
        assertTrue(store.find(key, REPORTS).isEmpty());
        roundTrip(EMPTY);
    }

    @Test
    void preservesBothSupplementalPairsAndLatestInterests() {
        var earlier = new Earlier(OLD, PREV, List.of(EVENT));
        var wider = new Wider(OLD, NOW, List.of(), List.of(EVENT));
        roundTrip(new Changes("NO_MATCH", PREV, NOW, List.of(), List.of(), earlier, wider,
                List.of(new Interest("모바일", "영업 현황", "앱을 운영합니다."))));
    }

    @Test
    void savesVerifiedCurrentEvidence() {
        roundTrip(new Changes("CHANGED", PREV, NOW,
                List.of(new Change("지점", "증가", "한 지점", "두 지점")), List.of(EVENT), null));
    }

    @Test
    void periodInputsAreStableUntilReceiptOrLookupScopeChanges() {
        assertEquals(key, store.key(96680, 2026, ReportPeriod.forYear(List.of(PREV, OLD, NOW), 2026), false));
        assertNotEquals(key.hash(), store.key(96680, 2026, REPORTS, true).hash());
        var revised = filing("20261203002522", "[기재정정]분기보고서 (2026.03)");
        var reports = ReportPeriod.forYear(List.of(revised, PREV, OLD, NOW), 2026);
        assertNotEquals(key.hash(), store.key(96680, 2026, reports, false).hash());
        assertThrows(IllegalStateException.class, () -> store.save(key, reports, EMPTY));
        when(mapper.hasHistory(96680, 2026, DisclosureChangeStore.VERSION)).thenReturn(true);
        assertTrue(store.hasHistory(96680, 2026));
    }

    @Test
    void invalidStatusAndUnverifiedPairsCannotBeWritten() {
        var bad = List.of(new Changes("CHANGED", PREV, NOW, List.of(), List.of(), null),
                new Changes("INSUFFICIENT", PREV, NOW, List.of(), List.of(), null),
                new Changes("NO_MATCH", OLD, NOW, List.of(), List.of(), null),
                new Changes("NO_MATCH", PREV, NOW, List.of(), List.of(), new Earlier(OLD, NOW, List.of(EVENT))),
                new Changes("NO_MATCH", PREV, NOW, List.of(), List.of(), null,
                        new Wider(PREV, NOW, List.of(), List.of(EVENT)), List.of()));
        for (var value : bad) assertThrows(IllegalStateException.class, () -> store.save(key, REPORTS, value));
        verifyNoInteractions(mapper);
    }

    @Test
    void corruptedEvidenceAndForeignLinksFailClosed() {
        String valid = json.writeValueAsString(new Changes("CHANGED", PREV, NOW, List.of(), List.of(EVENT), null));
        for (String corrupt : List.of("null", "{", "{}", valid.replace("dart.fss.or.kr", "invalid.example"),
                valid.replace("앱 출시", " "), valid.replace("20260814004191", "20260814004192"),
                valid.replace("CHANGED", "FORGED"), valid.replace("모바일", " "))) {
            when(mapper.find(key)).thenReturn(corrupt);
            assertThrows(IllegalStateException.class, () -> store.find(key, REPORTS));
        }
    }
}
