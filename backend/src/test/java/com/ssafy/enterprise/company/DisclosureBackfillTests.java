package com.ssafy.enterprise.company;

import com.ssafy.enterprise.company.DartCalendarClient.MarketDay;
import com.ssafy.enterprise.company.DisclosureBackfill.Input;
import com.ssafy.enterprise.company.DisclosureBackfill.Plan;
import com.ssafy.enterprise.company.DisclosureBackfill.State;
import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.ObjectMapper;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class DisclosureBackfillTests {
    private static final Instant NOW = Instant.parse("2026-12-21T15:05:00Z");
    private static final Clock CLOCK = Clock.fixed(NOW, ZoneId.of("Asia/Seoul"));
    private static final LocalDate END = LocalDate.of(2026, 12, 21);
    private static final String NONE = "{\"status\":\"013\"}";
    private static final DisclosureBackfill.Seed LIVE = date -> Optional.empty();
    private static final Plan TWO = new Plan(END.minusDays(1), 30, 500, false);

    private final List<LocalDate> saved = new ArrayList<>();
    private final DisclosureDayArchive store = mock(DisclosureDayArchive.class);
    private final DartCalendarClient dart = mock(DartCalendarClient.class);
    private final DisclosureBackfill job = new DisclosureBackfill(store, dart, CLOCK);

    DisclosureBackfillTests() {
        when(store.save(any(), any())).thenAnswer(call -> {
            MarketDay day = call.getArgument(0);
            saved.add(day.date());
            return new DisclosureDayArchive.Snapshot(day, call.getArgument(1), "ok");
        });
    }

    private static MarketDay empty(LocalDate date) { return new MarketDay(date, 0, List.of()); }

    @Test
    void skipDayCompletedByVisitorAfterPassStarted() {
        var date = END.minusDays(1);
        var done = new DisclosureDayArchive.Header(date, 3, NOW, "visitor");
        when(store.headers(date, date)).thenReturn(Map.of(date, done));
        var r = job.run(TWO, "fixture", day -> Optional.of(new Input(empty(day), NOW)));
        assertEquals(State.COMPLETE, r.state());
        assertEquals(List.of(END), saved);
        assertEquals(1, r.days());
        verifyNoInteractions(dart);
    }

    @Test
    void restartSkipsCompletedDaysIncludingZeroButRepairsHolesNewestFirst() {
        var done = new DisclosureDayArchive.Header(END.minusDays(1), 0, NOW, "ok");
        when(store.headers(END.minusDays(4), END)).thenReturn(Map.of(done.date(), done));
        var plan = new Plan(END.minusDays(4), 2, 50, false);
        var r = job.run(plan, "fixture", date -> Optional.of(new Input(empty(date), NOW)));
        assertEquals(List.of(END, END.minusDays(2)), saved);
        assertEquals(END.minusDays(3), r.next());
        assertEquals(State.DAY_LIMIT, r.state());
        assertEquals(2, r.seeded());
        verifyNoInteractions(dart);
    }

    @Test
    void providerLimitStopsWithoutRecordingAFalseZero() throws Exception {
        var client = new DartCalendarClient(new ObjectMapper()) {
            @Override byte[] read(URI uri) { return "{\"status\":\"020\"}".getBytes(StandardCharsets.UTF_8); }
        };
        var r = new DisclosureBackfill(store, client, CLOCK).run(TWO, "fixture", LIVE);
        assertEquals(State.DART_LIMIT, r.state());
        assertEquals(1, r.requests());
        assertEquals(END, r.next());
        assertTrue(saved.isEmpty());
    }

    @Test
    void budgetCountsClassificationPagesAndNeverPublishesAPartialDay() {
        var client = new DartCalendarClient(new ObjectMapper()) {
            @Override byte[] read(URI uri) {
                var data = uri.getQuery().contains("pblntf_ty=") ? NONE : """
                    {"status":"000","page_no":1,"page_count":100,"total_page":1,"total_count":1,
                    "list":[{"rcept_no":"20261221000001","rcept_dt":"20261221","report_nm":"공시",
                    "corp_code":"00126380","corp_name":"회사"}]}
                    """;
                return data.getBytes(StandardCharsets.UTF_8);
            }
        };
        var r = new DisclosureBackfill(store, client, CLOCK).run(new Plan(END, 2, 2, false), "fixture", LIVE);
        assertEquals(State.REQUEST_LIMIT, r.state());
        assertEquals(2, r.requests());
        assertTrue(saved.isEmpty());
    }

    @Test
    void explicitRefreshIgnoresBothStoredDayAndSeedAndStopsOnNetworkError() {
        var client = new DartCalendarClient(new ObjectMapper()) {
            @Override byte[] read(URI uri) throws IOException { throw new IOException(); }
        };
        when(store.headers(END, END)).thenReturn(Map.of(END, new DisclosureDayArchive.Header(END, 1, NOW, "ok")));
        var r = new DisclosureBackfill(store, client, CLOCK).run(new Plan(END, 1, 10, true), "fixture",
                date -> fail("Should never replace live verification with an old file"));
        assertEquals(State.SOURCE_ERROR, r.state());
        assertEquals(END, r.next());
        assertTrue(saved.isEmpty());
    }

    @Test
    void databaseFailureIsNotACheckpoint() {
        doThrow(new IllegalStateException()).when(store).save(any(), any());
        var r = job.run(TWO, "fixture", date -> Optional.of(new Input(empty(date), NOW)));
        assertEquals(State.STORE_ERROR, r.state());
        assertEquals(0, r.days());
        assertEquals(END, r.next());
    }

    @Test
    void seedRequiresMatchingOfficialSourceAndCompleteCountsAfterTheDayClosed(@TempDir Path dir) throws Exception {
        var json = new ObjectMapper();
        var stamp = "2026-12-22T00:01:00+09:00";
        var rows = END.minusDays(364).datesUntil(END.plusDays(1))
                .map(d -> Map.of("date", d.toString(), "count", d.equals(END) ? 1 : 0, "checkedAt", stamp)).toList();
        Files.writeString(dir.resolve("activity.json"),
                json.writeValueAsString(Map.of("source","OPENDART_ACTIVITY","days",rows,"end",END.toString())));
        var seed = new DisclosureDaySeed(dir, json, CLOCK);
        assertTrue(seed.read(END.minusDays(1)).isPresent());
        assertTrue(seed.read(END).isEmpty());
        String valid = """
                {"source":"OPENDART_DAY","date":"2026-12-21","count":1,"checkedAt":"2026-12-22T00:01:00+09:00",
                 "filings":[{"rceptNo":"20261221000001","corpCode":"00126380","title":"보고서","companyName":"회사",
                 "sourceUrl":"https://dart.fss.or.kr/dsaf001/main.do?rcpNo=20261221000001"}]}
                """;
        for (var bad : List.of(valid.replace("OPENDART_DAY","DART_RECENT"), valid.replace("22T00","21T00"),
                valid.replace("22T00","22T01"), valid.replace("\"count\":1","\"count\":2"), valid.replace("https:","http:"))) {
            Files.writeString(dir.resolve(END+".json"), bad);
            assertTrue(seed.read(END).isEmpty());
        }
        Files.writeString(dir.resolve(END+".json"), valid);
        var actual = seed.read(END).orElseThrow();
        assertEquals(Instant.parse(stamp), actual.checkedAt());
        assertEquals(1, actual.day().count());
    }
}
