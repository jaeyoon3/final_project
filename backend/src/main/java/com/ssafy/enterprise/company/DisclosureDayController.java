package com.ssafy.enterprise.company;

import java.io.IOException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.ssafy.enterprise.company.DartCalendarClient.Filing;
import com.ssafy.enterprise.company.DartCalendarClient.MarketDay;
import io.swagger.v3.oas.annotations.Operation;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.env.Environment;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
public class DisclosureDayController {
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Page(LocalDate date, int count, List<Filing> filings, int page,
                       List<Filing> preview, String version, Integer skipped) {}
    private record Saved(MarketDay day, Instant expiresAt, String version) {}

    private static final int PAGE_SIZE = 10;
    private static final int PREVIEW_SIZE = 3;
    private static final int DART_PAGE_SIZE = 100;
    // A single market-wide filing deadline can exceed the 50-page company calendar limit.
    private static final int MAX_FILINGS = 10_000;
    private final DartCalendarClient dart;
    private final Environment environment;
    private final Clock clock;
    private final Duration timeout;
    private final LinkedHashMap<LocalDate, Saved> cache = new LinkedHashMap<>(16, .75f, true);
    private final HashMap<LocalDate, CompletableFuture<Saved>> pending = new HashMap<>();
    private final HashMap<LocalDate, Instant> retryAfter = new HashMap<>();

    @Autowired
    DisclosureDayController(DartCalendarClient dart, Environment environment) {
        this(dart, environment, Clock.system(ZoneId.of("Asia/Seoul")), Duration.ofSeconds(45));
    }

    DisclosureDayController(DartCalendarClient dart, Environment environment, Clock clock, Duration timeout) {
        this.dart = dart;
        this.environment = environment;
        this.clock = clock;
        this.timeout = timeout;
    }

    public Page day(LocalDate date, int page) {
        return day(date, page, false, null);
    }

    @GetMapping("/api/v1/disclosures/day")
    @Operation(summary = "날짜별 전체 기업 공시 더 보기", description = "한국 시간으로 오늘부터 365일 전까지 조회합니다. "
            + "지분공시 D와 거래소 지분공시 I004를 제외하고 접수일 내림차순으로 1페이지부터 10건씩 제공합니다. "
            + "preview=true이면 다음 페이지 첫 3건까지 preview에 담아 목록 버전(version)과 함께 반환합니다. "
            + "직전 페이지에서 3건을 미리 받은 경우에만 해당 version을 전달하세요. "
            + "같은 버전이면 앞 3건을 생략하고 skipped=3을, 갱신됐거나 첫 페이지 또는 3건 미만이면 전체 페이지와 skipped=0을 반환합니다. "
            + "날짜별 전체 목록을 오늘은 최대 10분, 지난 날짜는 24시간 재사용합니다. "
            + "페이지 범위 오류는 400, 동시 조회 제한은 429, 지분공시 제외 전 하루 10,000건 초과나 수집 오류는 502입니다.")
    public Page day(@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
                    @RequestParam(defaultValue = "1") int page,
                    @RequestParam(defaultValue = "false") boolean preview,
                    @RequestParam(required = false) String version) {
        LocalDate today = LocalDate.now(clock);
        if (date == null || date.isAfter(today) || date.isBefore(today.minusDays(365))
                || page < 1 || page > MAX_FILINGS / PAGE_SIZE) throw invalid();
        String key = environment.getProperty("OPENDART_API_KEY", "").strip();
        if (key.isEmpty()) throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "공시 조회를 사용할 수 없습니다.");
        var saved = load(key, date, date.equals(today));
        var data = saved.day();
        int offset = (page - 1) * PAGE_SIZE;
        if (page > 1 && offset >= data.count()) throw invalid();
        int end = Math.min(offset + PAGE_SIZE, data.count());
        if (!preview) {
            return new Page(date, data.count(), data.filings().subList(offset, end), page, null, null, null);
        }
        // Even when the count stays the same, a new collection may have a different order.
        int skipped = page > 1 && end - offset >= PREVIEW_SIZE && saved.version().equals(version)
                ? PREVIEW_SIZE : 0;
        var next = data.filings().subList(end, Math.min(end + PREVIEW_SIZE, data.count()));
        return new Page(date, data.count(), data.filings().subList(offset + skipped, end), page,
                next, saved.version(), skipped);
    }

    private static ResponseStatusException invalid() {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, "조회 날짜와 페이지를 확인해 주세요.");
    }

    private Saved load(String key, LocalDate date, boolean today) {
        CompletableFuture<Saved> result;
        boolean owner;
        synchronized (pending) {
            var now = clock.instant();
            var saved = cache.get(date);
            if (saved != null && saved.expiresAt().isAfter(now)) return saved;
            retryAfter.values().removeIf(time -> !time.isAfter(now));
            owner = !pending.containsKey(date);
            if (owner && (pending.size() >= 2 || retryAfter.containsKey(date))) {
                throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, "잠시 후 다시 확인해 주세요.");
            }
            result = pending.computeIfAbsent(date, ignored -> new CompletableFuture<>());
        }
        try {
            if (!owner) return result.get(timeout.toMillis() + 2000, TimeUnit.MILLISECONDS);
            var task = new FutureTask<>(() -> collect(key, date, today));
            Thread.startVirtualThread(task);
            MarketDay complete;
            try {
                complete = task.get(timeout.toMillis(), TimeUnit.MILLISECONDS);
            } finally {
                task.cancel(true);
            }
            Instant expiry = clock.instant().plus(today ? Duration.ofMinutes(10) : Duration.ofHours(24));
            // A partial day cannot be reused as yesterday's final tally.
            if (today) {
                var midnight = date.plusDays(1).atStartOfDay(clock.getZone()).toInstant();
                if (expiry.isAfter(midnight)) expiry = midnight;
            }
            var saved = new Saved(complete, expiry, UUID.randomUUID().toString());
            synchronized (pending) {
                cache.put(date, saved);
                if (cache.size() > 16) cache.pollFirstEntry();
            }
            result.complete(saved);
            return saved;
        } catch (Exception failure) {
            if (failure instanceof InterruptedException) Thread.currentThread().interrupt();
            var error = new ResponseStatusException(HttpStatus.BAD_GATEWAY, "선택한 날짜의 공시를 확인하지 못했습니다.");
            if (owner) {
                synchronized (pending) { retryAfter.put(date, clock.instant().plusSeconds(30)); }
                result.completeExceptionally(error);
            }
            throw error;
        } finally {
            if (owner) synchronized (pending) { pending.remove(date); }
        }
    }

    private MarketDay collect(String key, LocalDate date, boolean today) throws Exception {
        var first = readPage(key, date, 1);
        if (first.count() == 0) return first;
        if (first.count() > MAX_FILINGS) throw new IOException();
        var filings = new ArrayList<Filing>(first.count());
        var receipts = new HashSet<String>();
        // Preserve OpenDART ordering within the date. Filter only after verifying every page.
        for (int page = 1; page <= 1 + (first.count() - 1) / DART_PAGE_SIZE; page++) {
            var rows = page == 1 ? first : readPage(key, date, page);
            if (rows.count() != first.count()) throw new IOException();
            for (var row : rows.filings()) {
                if (!receipts.add(row.rceptNo())) throw new IOException();
                filings.add(row);
            }
        }
        var excluded = new HashSet<String>();
        for (var row : dart.fetchRange(key, null, date, date, "D", null)) excluded.add(row.rceptNo());
        for (var row : dart.fetchRange(key, null, date, date, "I", "I004")) excluded.add(row.rceptNo());
        if (receipts.size() != first.count() || !receipts.containsAll(excluded)) throw new IOException();
        if (today && !first.equals(readPage(key, date, 1))) throw new IOException();
        filings.removeIf(row -> excluded.contains(row.rceptNo()));
        return new MarketDay(date, filings.size(), List.copyOf(filings));
    }

    private MarketDay readPage(String key, LocalDate date, int page) throws IOException, InterruptedException {
        var uri = DartCalendarClient.rangeEndpoint(key, null, date, date, null, null, page);
        return dart.parseMarketDay(date, dart.read(uri), page, DART_PAGE_SIZE);
    }
}
