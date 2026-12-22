package com.ssafy.enterprise.company;

import java.io.IOException;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import io.swagger.v3.oas.annotations.Operation;
import jakarta.annotation.PreDestroy;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.env.Environment;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
public class MarketActivityController {
    public record Activity(OffsetDateTime checkedAt, List<Day> days) {}
    public record Day(LocalDate date, int count) {}
    private record Saved(Day day, OffsetDateTime checkedAt, LocalDate collectedOn) {
        boolean fresh(OffsetDateTime now) {
            if (day.date().equals(collectedOn)) {
                return collectedOn.equals(now.toLocalDate()) && checkedAt.plusMinutes(10).isAfter(now);
            }
            return checkedAt.plusHours(24).isAfter(now);
        }
    }

    private final DartCalendarClient dart;
    private final Environment environment;
    private final Clock clock;
    private final Duration timeout;
    private final ExecutorService workers = Executors.newFixedThreadPool(3, Thread.ofVirtual().factory());
    private final HashMap<LocalDate, Saved> cache = new HashMap<>();
    private final HashMap<LocalDate, CompletableFuture<Saved>> pending = new HashMap<>();
    private OffsetDateTime retryAfter;

    @Autowired
    MarketActivityController(DartCalendarClient dart, Environment environment) {
        this(dart, environment, Clock.system(ZoneId.of("Asia/Seoul")), Duration.ofSeconds(60));
    }

    MarketActivityController(DartCalendarClient dart, Environment environment, Clock clock, Duration timeout) {
        this.dart = dart;
        this.environment = environment;
        this.clock = clock;
        this.timeout = timeout;
    }

    @PreDestroy
    void close() { workers.shutdownNow(); }

    @GetMapping("/api/v1/disclosures/activity")
    @Operation(summary = "전체 기업 일별 공시 건수", description = "한국 시간 오늘을 포함한 최근 365일 중 end까지 1~28일을 "
            + "오름차순으로 반환합니다. 지분공시(D)와 거래소 지분공시(I004)는 접수번호 중복을 제거해 제외합니다. "
            + "당일은 10분, 지난날은 24시간 캐시합니다. 일부 날짜라도 실패하면 502, 재시도 대기 중에는 503을 반환합니다.")
    public Activity activity(@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate end,
                             @RequestParam(defaultValue = "28") int days) {
        var now = OffsetDateTime.now(clock);
        var today = now.toLocalDate();
        if (end == null || days < 1 || days > 28 || end.isAfter(today) || end.isBefore(today.minusDays(365 - days))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "최근 365일 이내의 1~28일을 선택해 주세요.");
        }
        String key = environment.getProperty("OPENDART_API_KEY", "").strip();
        if (key.isEmpty()) throw unavailable();
        var dates = end.minusDays(days - 1L).datesUntil(end.plusDays(1)).toList();
        var jobs = schedule(key, dates, now);
        try {
            CompletableFuture.allOf(jobs.toArray(CompletableFuture[]::new))
                    .get(timeout.toMillis() + 1000, TimeUnit.MILLISECONDS);
            var results = jobs.stream().map(CompletableFuture::join).toList();
            if (!today.equals(LocalDate.now(clock))) throw new IOException();
            var checkedAt = results.stream().map(Saved::checkedAt).max(OffsetDateTime::compareTo).orElseThrow();
            return new Activity(checkedAt, results.stream().map(Saved::day).toList());
        } catch (Exception failure) {
            if (failure instanceof InterruptedException) Thread.currentThread().interrupt();
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "일별 공시 건수를 확인하지 못했습니다.");
        }
    }

    // All visitors and overlapping windows share the same completed and in-flight dates.
    private synchronized List<CompletableFuture<Saved>> schedule(String key, List<LocalDate> dates, OffsetDateTime now) {
        var today = now.toLocalDate();
        cache.entrySet().removeIf(e -> e.getKey().isBefore(today.minusDays(364)) || !e.getValue().fresh(now));
        var missing = dates.reversed().stream().filter(d -> !cache.containsKey(d) && !pending.containsKey(d)).toList();
        if (!missing.isEmpty() && coolingDown()) throw unavailable();
        // Allow at most two uncached windows to queue ahead of the single three-worker pool.
        if (pending.size() + missing.size() > 56) throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS);
        for (var date : missing) start(key, date, today);
        return dates.stream().map(d -> cache.containsKey(d)
                ? CompletableFuture.completedFuture(cache.get(d)) : pending.get(d)).toList();
    }

    private synchronized boolean coolingDown() {
        return retryAfter != null && retryAfter.isAfter(OffsetDateTime.now(clock));
    }

    private void start(String key, LocalDate date, LocalDate today) {
        var outcome = new CompletableFuture<Saved>();
        var worker = workers.submit(() -> {
            try {
                if (coolingDown() || !today.equals(LocalDate.now(clock))) throw new IOException();
                var day = count(key, date, date.equals(today));
                outcome.complete(new Saved(day, OffsetDateTime.now(clock), today));
            } catch (Exception failure) {
                // Do not keep a provider exception, request URI, or response in a shared future.
                if (failure instanceof InterruptedException) Thread.currentThread().interrupt();
                outcome.completeExceptionally(new IOException());
            }
        });
        var published = outcome.orTimeout(timeout.toMillis(), TimeUnit.MILLISECONDS).whenComplete((saved, failure) -> {
            if (failure instanceof TimeoutException) worker.cancel(true);
            synchronized (this) {
                pending.remove(date);
                if (failure == null) cache.put(date, saved);
                else if (!coolingDown()) retryAfter = OffsetDateTime.now(clock).plusSeconds(30);
            }
        });
        pending.put(date, published);
    }

    private Day count(String key, LocalDate date, boolean today) throws Exception {
        // The first ten rows already carry total_count. Only the two excluded feeds need paging.
        var market = dart.fetchMarketDay(key, date);
        if (!date.equals(market.date()) || market.count() < 0) throw new IOException();
        var excluded = new HashSet<String>();
        if (market.count() > 0) {
            for (var row : dart.fetchRange(key, null, date, date, "D", null)) excluded.add(row.rceptNo());
            for (var row : dart.fetchRange(key, null, date, date, "I", "I004")) excluded.add(row.rceptNo());
        }
        int count = market.count() - excluded.size();
        if (count < market.filings().stream().filter(row -> !excluded.contains(row.rceptNo())).count()) {
            throw new IOException();
        }
        if (today && market.count() != dart.fetchMarketDay(key, date).count()) throw new IOException();
        return new Day(date, count);
    }

    private static ResponseStatusException unavailable() {
        return new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "잠시 후 공시 건수를 다시 확인해 주세요.");
    }
}
