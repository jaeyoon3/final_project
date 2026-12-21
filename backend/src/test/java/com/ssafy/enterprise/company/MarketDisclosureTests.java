package com.ssafy.enterprise.company;

import java.io.IOException;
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

import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.ObjectMapper;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class MarketDisclosureTests {
    private final DartCalendarClient parser = new DartCalendarClient(new ObjectMapper());
    private final DartCalendarClient client = mock(DartCalendarClient.class);
    private final MockEnvironment env = new MockEnvironment().withProperty("OPENDART_API_KEY", "fixture");
    private final Clock clock = mock(Clock.class);
    private final MarketDisclosureController api = new MarketDisclosureController(client, env, clock, Duration.ofSeconds(5));
    private final Instant instant = Instant.parse("2026-12-31T14:45:00Z");
    private final LocalDate today = LocalDate.of(2026, 12, 31);

    MarketDisclosureTests() {
        when(clock.getZone()).thenReturn(ZoneId.of("Asia/Seoul"));
        when(clock.instant()).thenReturn(instant);
    }

    private static byte[] json(String text) {
        return text.getBytes(StandardCharsets.UTF_8);
    }

    @Test
    void singleDateNoCorpFilterUsesTotalAndOnlyFirstTenFilings() throws Exception {
        var uri = DartCalendarClient.marketEndpoint("test&x", today);
        assertEquals("https://opendart.fss.or.kr/api/list.json?crtfc_key=test%26x&bgn_de=20261231"
                + "&end_de=20261231&sort=date&sort_mth=desc&page_count=10&page_no=1", uri.toString());
        String rows = IntStream.range(0, 10).mapToObj(i -> """
                {"corp_code":"1234567%d","corp_name":"테스트","report_nm":"공시",
                 "rcept_dt":"20261231","rcept_no":"2026123100000%d","sourceUrl":"untrusted"}
                """.formatted(i, i)).collect(Collectors.joining(","));
        String body = """
                {"status":"000","total_count":933,"total_page":94,"page_no":1,"page_count":10,"list":[%s]}
                """.formatted(rows);
        var day = parser.parseMarketDay(today, json(body));
        assertEquals(933, day.count());
        assertEquals(10, day.filings().size());
        assertEquals("https://dart.fss.or.kr/dsaf001/main.do?rcpNo=20261231000000", day.filings().getFirst().sourceUrl());
        for (String invalid : List.of(body.replace("12345670", "invalid"), body.replace("20261231", "20261230"),
                body.replace("20261231000001", "20261231000000"), body.replace("933", "2"),
                body.replace("테스트", " "))) {
            assertThrows(IOException.class, () -> parser.parseMarketDay(today, json(invalid)));
        }
        assertEquals(0, parser.parseMarketDay(today, json("{\"status\":\"013\"}")).count());
        assertThrows(IOException.class, () -> parser.parseMarketDay(today, json("{\"status\":\"020\"}")));
    }

    @Test
    void cachesDaysSeparatelyAndRefreshesThePreviouslyPartialDayAtMidnight() throws Exception {
        when(client.fetchMarketDay(eq("fixture"), any())).thenAnswer(call ->
                new DartCalendarClient.MarketDay(call.getArgument(1), 0, List.of()));
        var first = api.market();
        assertEquals(28, first.days().size());
        assertEquals(today.minusDays(27), first.days().getFirst().date());
        assertEquals(today, first.days().getLast().date());
        assertEquals("+09:00", first.checkedAt().getOffset().toString());
        when(clock.instant()).thenReturn(instant.plusSeconds(599));
        assertEquals(first, api.market());
        verify(client, times(28)).fetchMarketDay(any(), any());
        when(clock.instant()).thenReturn(instant.plusSeconds(600));
        api.market();
        verify(client, times(29)).fetchMarketDay(any(), any());
        when(clock.instant()).thenReturn(instant.plusSeconds(900));
        assertEquals(today.plusDays(1), api.market().days().getLast().date());
        verify(client, times(31)).fetchMarketDay(any(), any());
        when(clock.instant()).thenReturn(instant.plusSeconds(86400));
        api.market();
        verify(client, times(58)).fetchMarketDay(any(), any());
    }

    @Test
    void missingKeyUpstreamFailureAndCooldownNeverReturnInventedZeros() throws Exception {
        env.setProperty("OPENDART_API_KEY", " ");
        assertEquals(503, assertThrows(ResponseStatusException.class, api::market).getStatusCode().value());
        verifyNoInteractions(client);
        env.setProperty("OPENDART_API_KEY", "fixture");
        when(client.fetchMarketDay(any(), any())).thenThrow(new IOException("sensitive"));
        var failure = assertThrows(ResponseStatusException.class, api::market);
        assertEquals(502, failure.getStatusCode().value());
        assertNull(failure.getCause());
        assertFalse(failure.getMessage().contains("sensitive"));
        assertEquals(503, assertThrows(ResponseStatusException.class, api::market).getStatusCode().value());
        when(clock.instant()).thenReturn(instant.plusSeconds(30));
        assertEquals(502, assertThrows(ResponseStatusException.class, api::market).getStatusCode().value());
    }

    @Test
    void concurrentReadersShareFourWorkersAndOneWindow() throws Exception {
        var started = new CountDownLatch(4);
        var release = new CountDownLatch(1);
        var entered = new AtomicInteger();
        when(client.fetchMarketDay(any(), any())).thenAnswer(call -> {
            entered.incrementAndGet();
            started.countDown();
            assertTrue(release.await(3, TimeUnit.SECONDS));
            return new DartCalendarClient.MarketDay(call.getArgument(1), 0, List.of());
        });
        try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
            var first = pool.submit(() -> api.market());
            assertTrue(started.await(3, TimeUnit.SECONDS));
            var next = pool.submit(() -> api.market());
            assertEquals(4, entered.get());
            release.countDown();
            assertEquals(first.get(), next.get());
            assertEquals(28, entered.get());
        }
    }

    @Test
    void timeoutFailsTheWholeWindow() throws Exception {
        var shortApi = new MarketDisclosureController(client, env, clock, Duration.ofMillis(50));
        when(client.fetchMarketDay(any(), any())).thenAnswer(call -> {
            Thread.sleep(2000);
            return new DartCalendarClient.MarketDay(call.getArgument(1), 0, List.of());
        });
        assertEquals(502, assertThrows(ResponseStatusException.class, shortApi::market).getStatusCode().value());
    }
}
