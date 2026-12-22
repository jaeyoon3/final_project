package com.ssafy.enterprise.company;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.ObjectMapper;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class DisclosureCalendarTests {
    private static final String CODE = "10000001";
    private static final LocalDate END = LocalDate.of(2026, 12, 31);
    private static final String ROW = """
            {"corp_code":"10000001","report_nm":"기업설명회 개최","rcept_no":"20260501000001","rcept_dt":"20260501"}
            """.strip();
    private final DartCalendarClient parser = new DartCalendarClient(new ObjectMapper());
    private final DartCalendarClient client = mock(DartCalendarClient.class);
    private final CompanyProfileMapper companies = mock(CompanyProfileMapper.class);
    private final MockEnvironment env = new MockEnvironment().withProperty("OPENDART_API_KEY", "fixture");
    private final Clock clock = mock(Clock.class);
    private final DisclosureCalendarController api = new DisclosureCalendarController(companies, client, env, clock);
    private final Instant instant = Instant.parse("2026-12-31T14:59:59Z");

    DisclosureCalendarTests() {
        when(clock.getZone()).thenReturn(ZoneId.of("Asia/Seoul"));
        when(clock.instant()).thenReturn(instant);
        when(companies.target(1)).thenReturn(new CompanyProfileMapper.Target(1, CODE, "테스트"));
    }

    private static byte[] page(int number, int count, String rows) {
        return ("""
                {"status":"000","page_no":%d,"total_page":%d,"total_count":%d,"list":[%s]}
                """.formatted(number, (count + 99) / 100, count, rows)).getBytes(StandardCharsets.UTF_8);
    }

    @Test
    void equityFiltersUseTheOfficialCategoryAndExchangeDetailAndDoNotDoubleCount() throws Exception {
        var key = "fixture";
        var start = END.withDayOfYear(1);
        assertTrue(DartCalendarClient.rangeEndpoint(key, CODE, start, END, "I", "I004", 2)
                .getQuery().contains("&pblntf_ty=I&pblntf_detail_ty=I004"));
        var market = DartCalendarClient.rangeEndpoint(key, null, END, END, "D", null, 1).getQuery();
        assertFalse(market.contains("corp_code"));
        assertTrue(market.contains("&pblntf_ty=D&"));
        var equity = new DartCalendarClient.Disclosure("20260501000001", "공시", END, "url");
        var work = new DartCalendarClient.Disclosure("20260501000002", "공시", END, "url");
        var fake = spy(parser);
        doReturn(List.of(equity)).when(fake).fetchRange(key, CODE, start, END, "D", null);
        doReturn(List.of(equity)).when(fake).fetchRange(key, CODE, start, END, "I", "I004");
        assertEquals(List.of(work), fake.withoutEquity(key, CODE, END, List.of(equity,work)));
        when(client.fetch(key, CODE, END)).thenReturn(List.of(equity,work));
        when(client.withoutEquity(key, CODE, END, List.of(equity,work))).thenReturn(List.of(work));
        assertEquals(List.of(work), api.calendar(1, 2026, true).disclosures());
        assertEquals(List.of(equity,work), api.calendar(1, 2026).disclosures());
        assertEquals(List.of(work), api.calendar(1, 2026, true).disclosures());
        verify(client, times(1)).fetch(key, CODE, END);
    }

    @Test
    void requestsAllCategoriesAndFollowsPagesWithoutDuplicatingReceipts() throws Exception {
        var uri = DartCalendarClient.endpoint("fixture", CODE, END, 2);
        assertEquals("https", uri.getScheme());
        assertEquals("opendart.fss.or.kr", uri.getHost());
        assertEquals("/api/list.json", uri.getPath());
        assertTrue(uri.getQuery().contains("corp_code=10000001&bgn_de=20260101&end_de=20261231"));
        assertTrue(uri.getQuery().contains("page_count=100&page_no=2"));
        assertFalse(uri.getQuery().contains("pblntf_ty"));
        var rows = parser.collect(CODE, END, n -> page(n, 102, n == 1
                ? String.join(",", Collections.nCopies(100, ROW))
                : ROW + "," + ROW.replace("20260501000001", "20260501000002")));
        assertEquals(2, rows.size());
        assertEquals("기업설명회 개최", rows.getFirst().title());
        assertEquals("https://dart.fss.or.kr/dsaf001/main.do?rcpNo=20260501000002", rows.getFirst().sourceUrl());
        assertEquals(LocalDate.of(2026, 5, 1), rows.getFirst().publishedOn());
    }

    @Test
    void noDataOnlyCountsAsEmptyOnFirstPageAndInvalidListsFailClosed() throws Exception {
        byte[] empty = "{\"status\":\"013\"}".getBytes(StandardCharsets.UTF_8);
        assertTrue(parser.collect(CODE, END, n -> empty).isEmpty());
        String hundred = String.join(",", Collections.nCopies(100, ROW));
        assertThrows(IOException.class, () -> parser.collect(CODE, END, n -> n == 1 ? page(n, 101, hundred) : empty));
        assertThrows(IOException.class, () -> parser.collect(CODE, END, n -> page(n, 5001, hundred)));
        assertThrows(IOException.class, () -> parser.collect(CODE, END, n -> page(n, 2, ROW)));
        assertThrows(IOException.class, () -> parser.collect("99999999", END, n -> page(n, 1, ROW)));
        assertThrows(IOException.class, () -> parser.collect(CODE, END.minusYears(1), n -> page(n, 1, ROW)));
    }

    @Test
    void disallowsMissingKeyAndYearsOutsideTheSeoulWindow() {
        assertEquals(400, assertThrows(ResponseStatusException.class, () -> api.calendar(1, 2023)).getStatusCode().value());
        assertEquals(400, assertThrows(ResponseStatusException.class, () -> api.calendar(1, 2027)).getStatusCode().value());
        env.setProperty("OPENDART_API_KEY", " ");
        assertEquals(503, assertThrows(ResponseStatusException.class, () -> api.calendar(1, 2024)).getStatusCode().value());
        verifyNoInteractions(client);
    }

    @Test
    void failureIsSanitizedAndNotCachedAndSuccessfulCalendarExpiresAt24Hours() throws Exception {
        when(client.fetch("fixture", CODE, END)).thenThrow(new IOException("sensitive-query")).thenReturn(List.of());
        var error = assertThrows(ResponseStatusException.class, () -> api.calendar(1, 2026));
        assertEquals(502, error.getStatusCode().value());
        assertNull(error.getCause());
        assertFalse(error.getMessage().contains("sensitive-query"));
        var first = api.calendar(1, 2026);
        when(clock.instant()).thenReturn(instant.plusSeconds(86399));
        assertSame(first, api.calendar(1, 2026));
        when(clock.instant()).thenReturn(instant.plusSeconds(86400));
        assertNotSame(first, api.calendar(1, 2026));
        verify(client, times(3)).fetch("fixture", CODE, END);
    }

    @Test
    void manualCheckBypassesOrdinaryCacheAndReusesOnlyCheckedResultsForOneMinute() throws Exception {
        var row = new DartCalendarClient.Disclosure("20260501000001", "기업설명회", END, "https://dart.fss.or.kr/");
        when(client.fetch("fixture", CODE, END)).thenReturn(List.of()).thenReturn(List.of(row));
        var original = api.calendar(1, 2026);
        var refreshed = api.check(1, 2026);
        assertNotSame(original, refreshed);
        assertEquals(List.of(row), refreshed.disclosures());
        assertSame(refreshed, api.calendar(1, 2026));
        when(clock.instant()).thenReturn(instant.plusSeconds(59));
        assertSame(refreshed, api.check(1, 2026));
        when(clock.instant()).thenReturn(instant.plusSeconds(60));
        var next = api.check(1, 2026);
        assertNotSame(refreshed, next);
        assertSame(next, api.calendar(1, 2026));
        verify(client, times(3)).fetch("fixture", CODE, END);
    }

    @Test
    void failedCheckLeavesGetIntactAndLimitsOnlyTheFailedCompanyAndYear() throws Exception {
        when(clock.instant()).thenReturn(instant.minusSeconds(120));
        when(client.fetch("fixture", CODE, END)).thenReturn(List.of())
                .thenThrow(new IOException("sensitive-query")).thenReturn(List.of());
        var original = api.calendar(1, 2026);
        var error = assertThrows(ResponseStatusException.class, () -> api.check(1, 2026));
        assertEquals(502, error.getStatusCode().value());
        assertNull(error.getCause());
        assertFalse(error.getMessage().contains("sensitive-query"));
        assertSame(original, api.calendar(1, 2026));
        when(clock.instant()).thenReturn(instant.minusSeconds(106));
        assertEquals(429, assertThrows(ResponseStatusException.class, () -> api.check(1, 2026)).getStatusCode().value());
        verify(client, times(2)).fetch("fixture", CODE, END);
        assertEquals(2024, api.check(1, 2024).year());
        when(clock.instant()).thenReturn(instant.minusSeconds(105));
        var recovered = api.check(1, 2026);
        assertNotSame(original, recovered);
        assertSame(recovered, api.calendar(1, 2026));
        verify(client, times(3)).fetch("fixture", CODE, END);
    }

    @Test
    void manualCheckUsesTheSameSeoulYearWindowAndNeedsAKey() {
        assertEquals(400, assertThrows(ResponseStatusException.class, () -> api.check(1, 2023)).getStatusCode().value());
        assertEquals(400, assertThrows(ResponseStatusException.class, () -> api.check(1, 2027)).getStatusCode().value());
        env.setProperty("OPENDART_API_KEY", " ");
        assertEquals(503, assertThrows(ResponseStatusException.class, () -> api.check(1, 2024)).getStatusCode().value());
        verifyNoInteractions(client);
    }

    @Test
    void simultaneousChecksShareOneFetchAndReadersKeepTheLastSuccessUntilPublication() throws Exception {
        var started = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        when(client.fetch("fixture", CODE, END)).thenReturn(List.of()).thenAnswer(call -> {
            started.countDown();
            if (!release.await(5, TimeUnit.SECONDS)) throw new IOException();
            return List.of();
        });
        var previous = api.calendar(1, 2026);
        try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
            var first = pool.submit(() -> api.check(1, 2026));
            assertTrue(started.await(5, TimeUnit.SECONDS));
            var next = pool.submit(() -> api.check(1, 2026));
            assertSame(previous, api.calendar(1, 2026));
            release.countDown();
            var latest = first.get(5, TimeUnit.SECONDS);
            assertSame(latest, next.get(5, TimeUnit.SECONDS));
            assertSame(latest, api.calendar(1, 2026));
            verify(client, times(2)).fetch("fixture", CODE, END);
        }
    }

    @Test
    void simultaneousReadersShareOneSuccessfulFetch() throws Exception {
        var started = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        when(client.fetch("fixture", CODE, END)).thenAnswer(call -> {
            started.countDown();
            assertTrue(release.await(5, TimeUnit.SECONDS));
            return List.of();
        });
        try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
            var first = pool.submit(() -> api.calendar(1, 2026));
            assertTrue(started.await(5, TimeUnit.SECONDS));
            var next = pool.submit(() -> api.calendar(1, 2026));
            release.countDown();
            assertSame(first.get(5, TimeUnit.SECONDS), next.get(5, TimeUnit.SECONDS));
            verify(client).fetch("fixture", CODE, END);
        }
    }
}
