package com.ssafy.enterprise.company;

import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.ObjectMapper;

import static org.junit.jupiter.api.Assertions.*;

class EquityExcludedMarketTests {
    private static final LocalDate DATE = LocalDate.of(2026, 12, 21);
    private static final String EMPTY = "{\"status\":\"013\"}";

    // Exercise the production URI builder and response parser without network access.
    private static final class Fixture extends DartCalendarClient {
        final List<String> calls = new CopyOnWriteArrayList<>();
        Function<String, String> reply = ignored -> EMPTY;

        Fixture() { super(new ObjectMapper()); }

        @Override byte[] read(URI uri) {
            String query = uri.getQuery();
            assertFalse(query.contains("corp_code"));
            calls.add(query);
            return reply.apply(query).getBytes(StandardCharsets.UTF_8);
        }
    }

    private final Fixture dart = new Fixture();
    private final EquityExcludedMarket market = new EquityExcludedMarket(dart);
    private final MarketDisclosureController controller = new MarketDisclosureController(dart,
            new MockEnvironment().withProperty("OPENDART_API_KEY", "fixture"),
            Clock.fixed(DATE.atStartOfDay(ZoneId.of("Asia/Seoul")).toInstant(), ZoneId.of("Asia/Seoul")),
            Duration.ofSeconds(5));

    private static String page(int total, int number, int size, int start) {
        if (total == 0) return EMPTY;
        int count = Math.min(size, total - (number - 1) * size);
        String rows = IntStream.range(start, start + count).mapToObj(i -> """
                {"corp_code":"00000123","corp_name":"기업","report_nm":"동일 제목","rcept_dt":"20261221",
                 "rcept_no":"20261221%06d"}
                """.formatted(i)).collect(Collectors.joining(","));
        return """
                {"status":"000","page_no":%d,"page_count":%d,"total_page":%d,"total_count":%d,"list":[%s]}
                """.formatted(number, size, 1 + (total - 1) / size, total, rows);
    }

    @Test
    void unionOfBothCategoriesIsRemovedOnceAndPreviewContinuesToNextMarketPage() throws Exception {
        dart.reply = query -> {
            if (query.contains("pblntf_ty=D")) return page(98, 1, 100, 1);
            if (query.contains("pblntf_ty=I&pblntf_detail_ty=I004")) return page(2, 1, 100, 98);
            return query.endsWith("page_no=2") ? page(117, 2, 100, 101) : page(117, 1, 100, 1);
        };
        var result = market.fetch("fixture", DATE, false);
        assertEquals(18, result.count());
        assertEquals(10, result.filings().size());
        assertEquals("20261221000100", result.filings().getFirst().rceptNo());
        assertEquals("20261221000109", result.filings().getLast().rceptNo());
        assertEquals(4, dart.calls.size());
    }

    @Test
    void onlyEquityCanProduceAnEmptyResultAndNoDataSkipsBothCategoryRequests() throws Exception {
        assertEquals(0, market.fetch("fixture", DATE, false).count());
        assertEquals(1, dart.calls.size());
        dart.reply = query -> query.contains("pblntf_ty=I") ? EMPTY : page(2, 1, 100, 1);
        assertEquals(new DartCalendarClient.MarketDay(DATE, 0, List.of()), market.fetch("fixture", DATE, false));
    }

    @Test
    void rejectsMismatchedReceiptsAndAChangingCurrentDay() {
        dart.reply = query -> query.contains("pblntf_ty=") ? page(1, 1, 100, 11) : page(2, 1, 100, 1);
        assertThrows(IOException.class, () -> market.fetch("fixture", DATE, false));
        dart.calls.clear();
        dart.reply = query -> query.contains("pblntf_ty=") ? EMPTY : page(dart.calls.size() == 1 ? 4 : 5, 1, 100, 1);
        assertThrows(IOException.class, () -> market.fetch("fixture", DATE, true));
    }

    @Test
    void filteredAndOriginalWindowsUseIndependentCaches() {
        dart.reply = query -> {
            if (!query.contains("bgn_de=20261221")) return EMPTY;
            if (query.contains("pblntf_ty=D")) return page(1, 1, 100, 1);
            if (query.contains("pblntf_ty=I")) return EMPTY;
            return page(3, 1, query.contains("page_count=10&") ? 10 : 100, 1);
        };
        assertEquals(3, controller.market().days().getLast().count());
        assertEquals(2, controller.market(true).days().getLast().count());
        int before = dart.calls.size();
        assertEquals(3, controller.market(false).days().getLast().count());
        assertEquals(2, controller.market(true).days().getLast().count());
        assertEquals(before, dart.calls.size());
    }

    @Test
    void classificationFailureNeverFallsBackToUnfilteredValuesOrBlocksTheOriginalView() {
        dart.reply = query -> {
            if (!query.contains("bgn_de=20261221")) return EMPTY;
            if (query.contains("pblntf_ty=")) return "{\"status\":\"020\"}";
            return page(3, 1, query.contains("page_count=10&") ? 10 : 100, 1);
        };
        var failure = assertThrows(ResponseStatusException.class, () -> controller.market(true));
        assertEquals(502, failure.getStatusCode().value());
        assertNull(failure.getCause());
        assertEquals(503, assertThrows(ResponseStatusException.class, () -> controller.market(true)).getStatusCode().value());
        assertEquals(3, controller.market().days().getLast().count());
    }
}
