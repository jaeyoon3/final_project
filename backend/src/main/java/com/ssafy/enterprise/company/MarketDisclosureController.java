package com.ssafy.enterprise.company;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorCompletionService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import com.ssafy.enterprise.company.DartCalendarClient.MarketDay;
import io.swagger.v3.oas.annotations.Operation;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.env.Environment;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
public class MarketDisclosureController {
    public record Market(OffsetDateTime checkedAt, List<MarketDay> days) {}
    private record Saved(MarketDay day, OffsetDateTime checkedAt) {
        boolean fresh(OffsetDateTime now) {
            // Today's partial count must be fetched again after midnight.
            if (day.date().equals(checkedAt.toLocalDate())) {
                return day.date().equals(now.toLocalDate()) && checkedAt.plusMinutes(10).isAfter(now);
            }
            return checkedAt.plusHours(24).isAfter(now);
        }
    }

    private final DartCalendarClient dart;
    private final EquityExcludedMarket filtered;
    private final Environment environment;
    private final Clock clock;
    private final Duration timeout;
    private final Semaphore capacity = new Semaphore(4, true);
    private final Window all = new Window();
    private final Window withoutEquity = new Window();

    private static final class Window {
        final HashMap<LocalDate, Saved> cache = new HashMap<>();
        CompletableFuture<Market> pending;
        OffsetDateTime retryAfter;
    }

    @Autowired
    MarketDisclosureController(DartCalendarClient dart, Environment environment) {
        this(dart, environment, Clock.system(ZoneId.of("Asia/Seoul")), Duration.ofSeconds(25));
    }

    MarketDisclosureController(DartCalendarClient dart, Environment environment, Clock clock, Duration timeout) {
        this.dart = dart;
        this.filtered = new EquityExcludedMarket(dart);
        this.environment = environment;
        this.clock = clock;
        this.timeout = timeout;
    }

    public Market market() {
        return market(false);
    }

    @GetMapping("/api/v1/disclosures/market")
    @Operation(summary = "전체 기업 최근 28일 공시 활동", description = "로그인 없이 한국 시간 오늘까지 날짜순으로 조회합니다. "
            + "기본값은 전체 공시입니다. excludeEquity=true이면 지분공시(D)와 거래소 지분공시(I004)를 접수번호 기준으로 제외합니다. "
            + "건수와 날짜별 최신 10건 모두 같은 조건을 적용합니다. 오늘은 10분, 지난 날짜는 24시간 캐시합니다. "
            + "일부 날짜라도 실패하면 502, 키가 없거나 재시도 대기 중이면 503을 반환합니다.")
    public Market market(@RequestParam(defaultValue = "false") boolean excludeEquity) {
        String key = environment.getProperty("OPENDART_API_KEY", "").strip();
        if (key.isEmpty()) throw unavailable();
        Window window = excludeEquity ? withoutEquity : all;
        // The filtered view additionally fetches both official categories for each active day.
        Duration budget = excludeEquity ? timeout.multipliedBy(2) : timeout;
        CompletableFuture<Market> result;
        boolean owner;
        synchronized (window) {
            if (window.retryAfter != null && window.retryAfter.isAfter(OffsetDateTime.now(clock))) throw unavailable();
            owner = window.pending == null;
            if (owner) window.pending = new CompletableFuture<>();
            result = window.pending;
        }
        try {
            if (!owner) return result.get(budget.toMillis() + 2000, TimeUnit.MILLISECONDS);
            var market = load(key, window, excludeEquity, budget);
            result.complete(market);
            return market;
        } catch (Exception failure) {
            if (failure instanceof InterruptedException) Thread.currentThread().interrupt();
            var error = new ResponseStatusException(HttpStatus.BAD_GATEWAY, "전체 공시를 불러오지 못했습니다.");
            if (owner) {
                synchronized (window) { window.retryAfter = OffsetDateTime.now(clock).plusSeconds(30); }
                result.completeExceptionally(error);
            }
            throw error;
        } finally {
            if (owner) synchronized (window) { window.pending = null; }
        }
    }

    private static ResponseStatusException unavailable() {
        return new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "잠시 후 전체 공시를 다시 확인해 주세요.");
    }

    // Only the single owner reads/writes the cache. No locks during network calls.
    private Market load(String key, Window window, boolean excludeEquity, Duration budget) throws Exception {
        var now = OffsetDateTime.now(clock);
        var today = now.toLocalDate();
        var first = today.minusDays(27);
        // Stage all dates. A partial refresh must never replace a previously consistent window.
        var cache = new HashMap<>(window.cache);
        cache.keySet().removeIf(date -> date.isBefore(first) || date.isAfter(today));
        var dates = first.datesUntil(today.plusDays(1)).toList();
        var missing = dates.stream().filter(date -> !cache.containsKey(date) || !cache.get(date).fresh(now)).toList();
        if (!missing.isEmpty()) {
            var pool = Executors.newFixedThreadPool(4, Thread.ofVirtual().factory());
            var completed = new ExecutorCompletionService<MarketDay>(pool);
            var jobs = new ArrayList<Future<MarketDay>>();
            long deadline = System.nanoTime() + budget.toNanos();
            try {
                for (var date : missing) {
                    jobs.add(completed.submit(() -> fetch(key, date, excludeEquity, date.equals(today))));
                }
                for (int i = 0; i < jobs.size(); i++) {
                    var result = completed.poll(deadline - System.nanoTime(), TimeUnit.NANOSECONDS);
                    if (result == null) throw new TimeoutException();
                    var day = result.get();
                    cache.put(day.date(), new Saved(day, OffsetDateTime.now(clock)));
                }
            } finally {
                jobs.forEach(job -> job.cancel(true));
                pool.shutdownNow();
            }
        }
        var days = dates.stream().map(cache::get).toList();
        var checkedAt = days.stream().map(Saved::checkedAt).max(OffsetDateTime::compareTo).orElseThrow();
        if (!today.equals(checkedAt.toLocalDate())) throw new IllegalStateException();
        window.cache.clear();
        window.cache.putAll(cache);
        return new Market(checkedAt, days.stream().map(Saved::day).toList());
    }

    private MarketDay fetch(String key, LocalDate date, boolean excludeEquity, boolean today) throws Exception {
        capacity.acquire();
        try {
            return excludeEquity ? filtered.fetch(key, date, today) : dart.fetchMarketDay(key, date);
        } finally {
            capacity.release();
        }
    }
}
