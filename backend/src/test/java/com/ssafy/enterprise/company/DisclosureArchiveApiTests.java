package com.ssafy.enterprise.company;

import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.IntStream;

import com.ssafy.enterprise.company.DartCalendarClient.Filing;
import com.ssafy.enterprise.company.DartCalendarClient.MarketDay;
import com.ssafy.enterprise.company.DisclosureDayArchive.Header;
import com.ssafy.enterprise.company.DisclosureDayArchive.Snapshot;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.ObjectMapper;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class DisclosureArchiveApiTests {
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-22T03:00:00Z"), ZoneId.of("Asia/Seoul"));
    private static final Duration TIMEOUT = Duration.ofSeconds(5);
    private static final LocalDate TODAY = LocalDate.now(CLOCK);
    private static final LocalDate PAST = TODAY.minusDays(5);
    private static final Instant STORED_AT = CLOCK.instant().minus(Duration.ofDays(3));
    private final MockEnvironment env = new MockEnvironment();
    private final DisclosureDayArchive archive = mock(DisclosureDayArchive.class);
    private final DartCalendarClient dart = mock(DartCalendarClient.class);
    private final MarketActivityController activity = new MarketActivityController(dart, env, CLOCK, TIMEOUT, archive);

    @AfterEach
    void shutdown() { activity.close(); }

    private DisclosureDayController pages(DartCalendarClient client) {
        return new DisclosureDayController(client, env, CLOCK, TIMEOUT, archive);
    }

    private static MarketDay filings(int count, int offset) {
        return new MarketDay(PAST, count, IntStream.rangeClosed(1, count).mapToObj(i -> {
            var receipt = "20261217%06d".formatted(offset + i);
            return new Filing("00123456", "테스트법인", "공시 " + i, receipt,
                    "https://dart.fss.or.kr/dsaf001/main.do?rcpNo=" + receipt);
        }).toList());
    }

    @Test
    void offlinePreviewSurvivesRestartAndIsInvalidatedBySameCountReplacement() {
        var oldDay = filings(22, 0);
        var newDay = filings(22, 100);
        when(archive.find(PAST)).thenReturn(Optional.of(new Snapshot(oldDay, STORED_AT, "v1")))
                .thenReturn(Optional.of(new Snapshot(oldDay, STORED_AT, "v1")))
                .thenReturn(Optional.of(new Snapshot(newDay, CLOCK.instant(), "v2")));
        when(archive.headers(PAST, PAST)).thenReturn(Map.of(PAST, new Header(PAST, 22, STORED_AT, "v1")))
                .thenReturn(Map.of(PAST, new Header(PAST, 22, CLOCK.instant(), "v2")));
        var first = pages(dart).day(PAST, 1, true, null);
        assertEquals(oldDay.filings().subList(10, 13), first.preview());

        var restarted = pages(dart);
        var second = restarted.day(PAST, 2, true, first.version());
        assertEquals(3, second.skipped());
        assertEquals(oldDay.filings().subList(13, 20), second.filings());
        assertEquals(second, restarted.day(PAST, 2, true, first.version()));
        verify(archive, times(2)).find(PAST); // unchanged version needed only a header

        var replaced = restarted.day(PAST, 2, true, first.version());
        assertEquals(0, replaced.skipped());
        assertEquals("v2", replaced.version());
        assertEquals(newDay.filings().subList(10, 20), replaced.filings());
        verifyNoInteractions(dart);
    }

    @Test
    void keylessMixedRangeFailsButCoveredSubrangeIncludingZeroRemainsAvailable() {
        var yesterday = TODAY.minusDays(1);
        var start = yesterday.minusDays(1);
        when(archive.headers(start, yesterday)).thenReturn(Map.of(
                start, new Header(start, 0, CLOCK.instant(), "empty"),
                yesterday, new Header(yesterday, 11, CLOCK.instant(), "complete")));
        var unavailable = assertThrows(ResponseStatusException.class, () -> activity.activity(TODAY, 3));
        assertEquals(503, unavailable.getStatusCode().value());
        var saved = activity.activity(yesterday, 2);
        assertEquals(List.of(new MarketActivityController.Day(start, 0),
                new MarketActivityController.Day(yesterday, 11)), saved.days());
        assertEquals(CLOCK.instant(), saved.checkedAt().toInstant());
        verify(archive, times(2)).headers(start, yesterday);
        verifyNoInteractions(dart);
    }

    @Test
    void aRangeReadsOnlyMissingDatesAndNewArchiveRowsOverrideCachedCounts() throws Exception {
        env.setProperty("OPENDART_API_KEY", "test");
        when(dart.fetchMarketDay(anyString(), any())).thenAnswer(call ->
                new MarketDay(call.getArgument(1), 0, List.of()));
        var yesterday = TODAY.minusDays(1);
        var start = TODAY.minusDays(2);
        var previous = new Header(start, 10, CLOCK.instant(), "previous");
        when(archive.headers(start, yesterday)).thenReturn(Map.of(start, previous))
                .thenReturn(Map.of(start, previous, yesterday, new Header(yesterday, 101, CLOCK.instant(), "new")));

        var first = activity.activity(TODAY, 3);
        assertEquals(List.of(10, 0, 0), first.days().stream().map(MarketActivityController.Day::count).toList());
        var second = activity.activity(TODAY, 3);
        assertEquals(List.of(10, 101, 0), second.days().stream().map(MarketActivityController.Day::count).toList());
        verify(archive, times(2)).headers(start, yesterday);
        verify(dart).fetchMarketDay("test", yesterday);
        verify(dart, times(2)).fetchMarketDay("test", TODAY); // live count is verified again
        verifyNoMoreInteractions(dart, archive);
    }

    @Test
    void anOlderArchivedCountIsReusableEvenDuringProviderCooldown() throws Exception {
        env.setProperty("OPENDART_API_KEY", "test");
        when(dart.fetchMarketDay("test", TODAY)).thenThrow(new IOException());
        when(archive.headers(PAST, PAST)).thenReturn(Map.of(PAST, new Header(PAST, 11, STORED_AT, "old")));
        var unavailable = assertThrows(ResponseStatusException.class, () -> activity.activity(TODAY, 1));
        assertEquals(502, unavailable.getStatusCode().value());
        var saved = activity.activity(PAST, 1);
        assertEquals(11, saved.days().getFirst().count());
        assertEquals(STORED_AT, saved.checkedAt().toInstant());
        verify(dart).fetchMarketDay("test", TODAY);
        verifyNoMoreInteractions(dart);
    }

    private static class EmptyProvider extends DartCalendarClient {
        private final AtomicInteger calls = new AtomicInteger();
        EmptyProvider() { super(new ObjectMapper()); }
        @Override byte[] read(URI uri) {
            calls.incrementAndGet();
            return "{\"status\":\"013\"}".getBytes(StandardCharsets.UTF_8);
        }
    }

    @Test
    void onlyClosedDaysArePublishedAndAConcurrentNewerSnapshotWins() {
        env.setProperty("OPENDART_API_KEY", "test");
        var api = pages(new EmptyProvider());
        assertEquals(0, api.day(TODAY, 1).count());
        verifyNoInteractions(archive);
        var snapshot = new Snapshot(filings(11, 0), CLOCK.instant().plusSeconds(1), "newer");
        when(archive.save(new MarketDay(PAST, 0, List.of()), CLOCK.instant())).thenReturn(snapshot);
        var page = api.day(PAST, 2, true, null);
        assertEquals("newer", page.version());
        assertEquals(11, page.count());
        assertEquals(1, page.filings().size());
        verify(archive).save(new MarketDay(PAST, 0, List.of()), CLOCK.instant());
    }

    @Test
    void failedCollectionNeverPublishesAnEmptyArchive() throws Exception {
        env.setProperty("OPENDART_API_KEY", "test");
        when(dart.read(any())).thenThrow(new IOException());
        var error = assertThrows(ResponseStatusException.class, () -> pages(dart).day(PAST, 1));
        assertEquals(502, error.getStatusCode().value());
        verify(archive, never()).save(any(), any());
    }

    @Test
    void storageOutageStillAllowsProviderAndFreshMemoryResponses() throws Exception {
        env.setProperty("OPENDART_API_KEY", "test");
        var failure = new IllegalStateException("database unavailable");
        when(archive.find(PAST)).thenThrow(failure);
        when(archive.headers(PAST, PAST)).thenThrow(failure);
        when(archive.save(any(), any())).thenThrow(failure);
        var provider = new EmptyProvider();
        var api = pages(provider);
        var first = api.day(PAST, 1, true, null);
        assertEquals(0, first.count());
        assertEquals(first, api.day(PAST, 1, true, null));
        assertEquals(1, provider.calls.get());
        when(dart.fetchMarketDay("test", PAST)).thenReturn(new MarketDay(PAST, 0, List.of()));
        assertEquals(activity.activity(PAST, 1), activity.activity(PAST, 1));
        verify(dart).fetchMarketDay("test", PAST);
    }
}
