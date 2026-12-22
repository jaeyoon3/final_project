package com.ssafy.enterprise.company;

import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.ObjectMapper;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class DisclosureDayTests {
    private static final LocalDate DATE = LocalDate.of(2026, 12, 21);
    private static final Instant NOW = Instant.parse("2026-12-21T14:45:00Z");
    private static final String EMPTY = "{\"status\":\"013\"}";

    @FunctionalInterface
    interface Reply { String respond(String query) throws IOException, InterruptedException; }

    private static final class Fixture extends DartCalendarClient {
        final AtomicInteger calls = new AtomicInteger();
        Reply reply = ignored -> EMPTY;

        Fixture() { super(new ObjectMapper()); }

        @Override byte[] read(URI uri) throws IOException, InterruptedException {
            calls.incrementAndGet();
            String query = uri.getQuery();
            assertFalse(query.contains("corp_code"));
            assertTrue(query.contains("sort=date&sort_mth=desc&page_count=100"));
            return reply.respond(query).getBytes(StandardCharsets.UTF_8);
        }
    }

    private final Fixture dart = new Fixture();
    private final Clock clock = mock(Clock.class);
    private final MockEnvironment env = new MockEnvironment().withProperty("OPENDART_API_KEY", "fixture");
    private final DisclosureDayController api = new DisclosureDayController(dart, env, clock, Duration.ofSeconds(5));

    DisclosureDayTests() {
        when(clock.getZone()).thenReturn(ZoneId.of("Asia/Seoul"));
        when(clock.instant()).thenReturn(NOW);
    }

    private static String page(int total, int number, int first) {
        String rows = IntStream.range(first, first + Math.min(100, total - (number - 1) * 100)).mapToObj(i -> """
                {"corp_code":"00123456","corp_name":"테스트법인","report_nm":"같은 제목",
                 "rcept_dt":"20261221","rcept_no":"20261221%06d"}
                """.formatted(i)).collect(Collectors.joining(","));
        return """
                {"status":"000","page_no":%d,"page_count":100,"total_page":%d,"total_count":%d,"list":[%s]}
                """.formatted(number, 1 + (total - 1) / 100, total, rows);
    }

    @Test
    void filtersBeforePagingAndSharesTheEntireDayAcrossPages() {
        dart.reply = query -> {
            if (query.contains("pblntf_ty=D")) return page(2, 1, 1);
            if (query.contains("pblntf_ty=I&pblntf_detail_ty=I004")) return page(2, 1, 2);
            return query.endsWith("page_no=2") ? page(105, 2, 101) : page(105, 1, 1);
        };
        var last = api.day(DATE, 11);
        assertEquals(102, last.count());
        assertEquals(11, last.page());
        assertEquals(2, last.filings().size());
        assertEquals("20261221000104", last.filings().getFirst().rceptNo());
        assertEquals(5, dart.calls.get());
        var first = api.day(DATE, 1);
        assertEquals(10, first.filings().size());
        assertEquals("20261221000004", first.filings().getFirst().rceptNo());
        assertEquals("https://dart.fss.or.kr/dsaf001/main.do?rcpNo=20261221000004", first.filings().getFirst().sourceUrl());
        assertEquals(400, assertThrows(ResponseStatusException.class, () -> api.day(DATE, 12)).getStatusCode().value());
        assertEquals(5, dart.calls.get());
    }

    @Test
    void previewIsOptInAndSendsOnlyThreeThenSevenFromTheSameFilteredList() throws Exception {
        dart.reply = query -> {
            if (query.contains("pblntf_ty=D")) return page(1, 1, 11);
            if (query.contains("pblntf_ty=I")) return EMPTY;
            return page(23, 1, 1);
        };
        var mvc = MockMvcBuilders.standaloneSetup(api).build();
        String path = "/api/v1/disclosures/day";
        var response = mvc.perform(get(path).param("date", DATE.toString()).param("preview", "true"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.count").value(22))
                .andExpect(jsonPath("$.filings.length()").value(10))
                .andExpect(jsonPath("$.preview.length()").value(3))
                .andExpect(jsonPath("$.preview[0].rceptNo").value("20261221000012"))
                .andExpect(jsonPath("$.preview[2].rceptNo").value("20261221000014"))
                .andExpect(jsonPath("$.skipped").value(0))
                .andExpect(jsonPath("$.version").isNotEmpty())
                .andReturn().getResponse();
        var version = new ObjectMapper().readTree(response.getContentAsByteArray()).get("version").asString();
        mvc.perform(get(path).param("date", DATE.toString()).param("page", "2")
                        .param("preview", "true").param("version", version))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.skipped").value(3))
                .andExpect(jsonPath("$.filings.length()").value(7))
                .andExpect(jsonPath("$.filings[0].rceptNo").value("20261221000015"))
                .andExpect(jsonPath("$.filings[6].rceptNo").value("20261221000021"))
                .andExpect(jsonPath("$.preview.length()").value(2))
                .andExpect(jsonPath("$.version").value(version));
        mvc.perform(get(path).param("date", DATE.toString()).param("page", "2").param("version", version))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.filings.length()").value(10))
                .andExpect(jsonPath("$.preview").doesNotHaveJsonPath())
                .andExpect(jsonPath("$.version").doesNotHaveJsonPath())
                .andExpect(jsonPath("$.skipped").doesNotHaveJsonPath());
        assertEquals(4, dart.calls.get());
    }

    @Test
    void aRefreshedDayNeverSkipsFilingsFromANewerListWithTheSameCount() {
        dart.reply = query -> query.contains("pblntf_ty=") ? EMPTY : page(20, 1, 1);
        var first = api.day(DATE, 1, true, null);
        assertEquals(0, api.day(DATE, 1, true, first.version()).skipped());
        assertEquals(10, api.day(DATE, 2, true, null).filings().size());
        when(clock.instant()).thenReturn(NOW.plusSeconds(600));
        dart.reply = query -> query.contains("pblntf_ty=") ? EMPTY : page(20, 1, 100);
        var second = api.day(DATE, 2, true, first.version());
        assertNotEquals(first.version(), second.version());
        assertEquals(0, second.skipped());
        assertEquals(10, second.filings().size());
        assertEquals("20261221000110", second.filings().getFirst().rceptNo());
        assertTrue(second.preview().isEmpty());
        assertEquals(8, dart.calls.get());
    }

    @Test
    void previewNeverPassesTheLastPageAndHandlesShortOrEmptyDays() {
        var empty = api.day(DATE, 1, true, null);
        assertTrue(empty.filings().isEmpty());
        assertTrue(empty.preview().isEmpty());
        for (int left : new int[]{1, 2, 3, 4}) {
            var endpoint = new DisclosureDayController(dart, env, clock, Duration.ofSeconds(5));
            dart.reply = query -> query.contains("pblntf_ty=") ? EMPTY : page(10 + left, 1, 1);
            var first = endpoint.day(DATE, 1, true, null);
            assertEquals(Math.min(3, left), first.preview().size());
            var last = endpoint.day(DATE, 2, true, first.version());
            assertTrue(last.preview().isEmpty());
            assertEquals(left < 3 ? 0 : 3, last.skipped());
            assertEquals(left, last.skipped() + last.filings().size());
        }
    }

    @Test
    void busyDayCollectsAll61PagesBeforeFilteringEquity() {
        dart.reply = query -> {
            if (query.contains("pblntf_ty=D")) return page(1, 1, 1);
            if (query.contains("pblntf_detail_ty=I004")) return page(1, 1, 6006);
            int number = Integer.parseInt(query.substring(query.lastIndexOf('=') + 1));
            return page(6006, number, 1 + (number - 1) * 100);
        };
        var last = api.day(DATE, 601);
        assertEquals(6004, last.count());
        assertEquals(4, last.filings().size());
        assertEquals("20261221006005", last.filings().getLast().rceptNo());
        assertEquals("20261221000002", api.day(DATE, 1).filings().getFirst().rceptNo());
        assertEquals(64, dart.calls.get()); // 61 pages, two exclusions, today's first page recheck
    }

    @Test
    void allowsTenThousandRawFilingsAndRejectsLargerDaysOnTheFirstRead() {
        dart.reply = query -> page(10_001, 1, 1);
        assertEquals(502, assertThrows(ResponseStatusException.class, () -> api.day(DATE, 1)).getStatusCode().value());
        assertEquals(1, dart.calls.get());
        when(clock.instant()).thenReturn(NOW.plusSeconds(30));
        dart.reply = query -> {
            if (query.contains("pblntf_ty=")) return EMPTY;
            int number = Integer.parseInt(query.substring(query.lastIndexOf('=') + 1));
            return page(10_000, number, 1 + (number - 1) * 100);
        };
        var last = api.day(DATE, 1000);
        assertEquals(10_000, last.count());
        assertEquals("20261221010000", last.filings().getLast().rceptNo());
    }

    @Test
    void validatesRangePageAndKeyBeforeReadingTheProvider() {
        for (var date : new LocalDate[]{null, DATE.plusDays(1), DATE.minusDays(366)}) {
            assertEquals(400, assertThrows(ResponseStatusException.class, () -> api.day(date, 1)).getStatusCode().value());
        }
        for (int page : new int[]{0, -1, 1001, Integer.MAX_VALUE}) {
            assertEquals(400, assertThrows(ResponseStatusException.class, () -> api.day(DATE, page)).getStatusCode().value());
        }
        env.setProperty("OPENDART_API_KEY", " ");
        assertEquals(503, assertThrows(ResponseStatusException.class, () -> api.day(DATE, 1)).getStatusCode().value());
        assertEquals(0, dart.calls.get());
    }

    @Test
    void emptyDayAndTodayCacheUseSeparateDeadlinesIncludingMidnight() {
        assertEquals(0, api.day(DATE.minusDays(365), 1).count());
        assertEquals(0, api.day(DATE, 1).count());
        when(clock.instant()).thenReturn(NOW.plusSeconds(599));
        api.day(DATE, 1);
        assertEquals(2, dart.calls.get());
        when(clock.instant()).thenReturn(NOW.plusSeconds(600));
        api.day(DATE, 1);
        assertEquals(3, dart.calls.get());
        when(clock.instant()).thenReturn(NOW.plusSeconds(900));
        api.day(DATE, 1);
        assertEquals(4, dart.calls.get());
        when(clock.instant()).thenReturn(NOW.plusSeconds(900 + 86399));
        api.day(DATE, 1);
        assertEquals(4, dart.calls.get());
        when(clock.instant()).thenReturn(NOW.plusSeconds(900 + 86400));
        api.day(DATE, 1);
        assertEquals(5, dart.calls.get());
    }

    @Test
    void partialOrInconsistentListsAreNeitherCachedNorExposedAsZero() {
        dart.reply = query -> query.endsWith("page_no=2") ? page(101, 2, 1) : page(101, 1, 1);
        assertEquals(502, assertThrows(ResponseStatusException.class, () -> api.day(DATE, 1)).getStatusCode().value());
        assertEquals(429, assertThrows(ResponseStatusException.class, () -> api.day(DATE, 1)).getStatusCode().value());
        when(clock.instant()).thenReturn(NOW.plusSeconds(30));
        dart.reply = query -> query.contains("pblntf_ty=") ? page(1, 1, 99) : page(2, 1, 1);
        assertEquals(502, assertThrows(ResponseStatusException.class, () -> api.day(DATE, 1)).getStatusCode().value());
        when(clock.instant()).thenReturn(NOW.plusSeconds(60));
        dart.reply = query -> EMPTY;
        assertEquals(0, api.day(DATE, 1).count());
    }

    @Test
    void sameDayJoinsOwnerAndThirdDistinctDateIsLimited() throws Exception {
        var ready = new CountDownLatch(2);
        var release = new CountDownLatch(1);
        dart.reply = query -> {
            ready.countDown();
            release.await(3, TimeUnit.SECONDS);
            return EMPTY;
        };
        try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
            var first = pool.submit(() -> api.day(DATE, 1));
            var second = pool.submit(() -> api.day(DATE.minusDays(1), 1));
            assertTrue(ready.await(3, TimeUnit.SECONDS));
            var join = pool.submit(() -> api.day(DATE, 1));
            assertEquals(429, assertThrows(ResponseStatusException.class, () -> api.day(DATE.minusDays(2), 1))
                    .getStatusCode().value());
            release.countDown();
            assertEquals(first.get(), join.get());
            assertEquals(0, second.get().count());
            assertEquals(2, dart.calls.get());
        }
    }

    @Test
    void timeoutOrTransportFailureDoesNotExposeSensitiveDetails() {
        dart.reply = ignored -> { throw new IOException("sensitive-query"); };
        var error = assertThrows(ResponseStatusException.class, () -> api.day(DATE, 1));
        assertNull(error.getCause());
        assertFalse(error.getMessage().contains("sensitive-query"));
        var quick = new DisclosureDayController(dart, env, clock, Duration.ofMillis(40));
        dart.reply = ignored -> { Thread.sleep(2000); return EMPTY; };
        assertEquals(502, assertThrows(ResponseStatusException.class, () -> quick.day(DATE, 1)).getStatusCode().value());
    }
}
