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
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.ObjectMapper;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class MarketActivityTests {
    private final LocalDate today = LocalDate.of(2026, 12, 21);
    private final Instant instant = Instant.parse("2026-12-21T14:45:00Z");
    private final Clock clock = mock(Clock.class);
    private final MockEnvironment env = new MockEnvironment().withProperty("OPENDART_API_KEY", "fixture");
    private final DartCalendarClient client = mock(DartCalendarClient.class);
    private MarketActivityController api = new MarketActivityController(client, env, clock, Duration.ofSeconds(5));

    MarketActivityTests() throws Exception {
        when(clock.getZone()).thenReturn(ZoneId.of("Asia/Seoul"));
        when(clock.instant()).thenReturn(instant);
        when(client.fetchMarketDay(anyString(), any())).thenAnswer(call ->
                new DartCalendarClient.MarketDay(call.getArgument(1), 0, List.of()));
    }

    @AfterEach
    void close() { api.close(); }

    private void fails(int status, LocalDate end, int days) {
        var failure = assertThrows(ResponseStatusException.class, () -> api.activity(end, days));
        assertEquals(status, failure.getStatusCode().value());
        assertNull(failure.getCause());
        assertFalse(failure.getMessage().contains("sensitive"));
    }

    @Test
    void inclusiveSeoulBoundsAndKeyAreCheckedBeforeFetching() throws Exception {
        fails(400, today, 0);
        fails(400, today, 29);
        fails(400, today.plusDays(1), 1);
        fails(400, today.minusDays(365), 1);
        fails(400, today.minusDays(338), 28);
        env.setProperty("OPENDART_API_KEY", " ");
        fails(503, today, 1);
        verifyNoInteractions(client);
        env.setProperty("OPENDART_API_KEY", "fixture");
        var activity = api.activity(today.minusDays(337), 28);
        assertEquals(28, activity.days().size());
        assertEquals(today.minusDays(364), activity.days().getFirst().date());
        assertEquals(today.minusDays(337), activity.days().getLast().date());
        assertEquals("+09:00", activity.checkedAt().getOffset().toString());
        verify(client, times(28)).fetchMarketDay(any(), any());
        verifyNoMoreInteractions(client);
    }

    @Test
    void readsOneMarketPageAndOnlyPaginatesTheTwoExcludedFeeds() {
        var calls = new AtomicInteger();
        var fixture = new DartCalendarClient(new ObjectMapper()) {
            @Override byte[] read(URI uri) {
                calls.incrementAndGet();
                var query = uri.getQuery();
                String reply;
                if (query.contains("pblntf_ty=D")) {
                    reply = query.endsWith("page_no=2") ? page(101, 2, 100, 101) : page(101, 1, 100, 1);
                } else if (query.contains("pblntf_ty=I&pblntf_detail_ty=I004")) {
                    reply = page(2, 1, 100, 101);
                } else {
                    if (!query.endsWith("page_count=10&page_no=1")) throw new IllegalStateException();
                    reply = page(10000, 1, 10, 1);
                }
                return reply.getBytes(StandardCharsets.UTF_8);
            }
        };
        api.close();
        api = new MarketActivityController(fixture, env, clock, Duration.ofSeconds(5));
        var result = api.activity(today.minusDays(1), 1);
        assertEquals(9898, result.days().getFirst().count());
        assertEquals(4, calls.get());
    }

    private static String page(int total, int number, int size, int first) {
        int n = Math.min(size, total - (number - 1) * size);
        var rows = IntStream.range(first, first + n).mapToObj(i -> """
                {"corp_code":"10000001","corp_name":"테스트","report_nm":"공시","rcept_dt":"20261220",
                 "rcept_no":"20261220%06d"}
                """.formatted(i)).collect(Collectors.joining(","));
        return """
                {"status":"000","page_no":%d,"page_count":%d,"total_page":%d,"total_count":%d,"list":[%s]}
                """.formatted(number, size, 1 + (total - 1) / size, total, rows);
    }

    @Test
    void reusesOverlappingDatesAndRefreshesTodayAtTenMinutesAndMidnight() throws Exception {
        var first = api.activity(today, 2);
        assertEquals(0, first.days().getLast().count());
        when(clock.instant()).thenReturn(instant.plusSeconds(599));
        assertEquals(first, api.activity(today, 2));
        verify(client, times(2)).fetchMarketDay("fixture", today);
        when(clock.instant()).thenReturn(instant.plusSeconds(600));
        api.activity(today, 1);
        verify(client, times(4)).fetchMarketDay("fixture", today);
        when(clock.instant()).thenReturn(instant.plusSeconds(900));
        api.activity(today, 2);
        verify(client, times(5)).fetchMarketDay("fixture", today);
        verify(client).fetchMarketDay("fixture", today.minusDays(1));
        when(clock.instant()).thenReturn(instant.plusSeconds(86400));
        api.activity(today, 2);
        verify(client, times(2)).fetchMarketDay("fixture", today.minusDays(1));
        verifyNoMoreInteractions(client);
    }

    @Test
    void rejectsChangedTodayAndDoesNotTurnFailedRangesIntoZeros() throws Exception {
        var zero = new DartCalendarClient.MarketDay(today, 0, List.of());
        var changed = new DartCalendarClient.MarketDay(today, 1, List.of());
        when(client.fetchMarketDay("fixture", today)).thenReturn(zero, changed);
        api.activity(today.minusDays(1), 1);
        fails(502, today, 2);
        fails(503, today, 1);
        assertEquals(0, api.activity(today.minusDays(1), 1).days().getFirst().count());
        when(clock.instant()).thenReturn(instant.plusSeconds(30));
        when(client.fetchRange("fixture", null, today, today, "D", null)).thenThrow(new IOException("sensitive"));
        fails(502, today, 1);
    }

    @Test
    void threeWorkersShareOverlappingRequestsAcrossUsers() throws Exception {
        var entered = new CountDownLatch(3);
        var release = new CountDownLatch(1);
        var calls = new AtomicInteger();
        when(client.fetchMarketDay(any(), any())).thenAnswer(call -> {
            calls.incrementAndGet();
            entered.countDown();
            if (!release.await(3, TimeUnit.SECONDS)) throw new IOException();
            return new DartCalendarClient.MarketDay(call.getArgument(1), 0, List.of());
        });
        try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
            var first = pool.submit(() -> api.activity(today.minusDays(1), 28));
            assertTrue(entered.await(3, TimeUnit.SECONDS));
            var second = pool.submit(() -> api.activity(today.minusDays(8), 28));
            assertEquals(3, calls.get());
            release.countDown();
            assertEquals(first.get().days().subList(0, 21), second.get().days().subList(7, 28));
            assertEquals(35, calls.get());
        }
    }

    @Test
    void aStalledProviderIsInterruptedAndRateLimited() throws Exception {
        api.close();
        api = new MarketActivityController(client, env, clock, Duration.ofMillis(100));
        var stopped = new CountDownLatch(1);
        when(client.fetchMarketDay(any(), any())).thenAnswer(call -> {
            try { Thread.sleep(3000); }
            finally { stopped.countDown(); }
            return null;
        });
        fails(502, today, 1);
        assertTrue(stopped.await(2, TimeUnit.SECONDS));
        fails(503, today, 1);
    }
}
