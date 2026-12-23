package com.ssafy.enterprise.company;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.HashMap;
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

    private static final System.Logger LOG = System.getLogger(DisclosureDayController.class.getName());
    private static final int PAGE_SIZE = 10;
    private static final int PREVIEW_SIZE = 3;
    private final DisclosureDayCollector collector;
    private final DisclosureDayArchive archive;
    private final Environment environment;
    private final Clock clock;
    private final Duration timeout;
    private final LinkedHashMap<LocalDate, Saved> cache = new LinkedHashMap<>(16, .75f, true);
    private final HashMap<LocalDate, CompletableFuture<Saved>> pending = new HashMap<>();
    private final HashMap<LocalDate, Instant> retryAfter = new HashMap<>();

    DisclosureDayController(DartCalendarClient dart, Environment environment) {
        this(dart, environment, null);
    }

    @Autowired
    DisclosureDayController(DartCalendarClient dart, Environment environment, DisclosureDayArchive archive) {
        this(dart, environment, Clock.system(ZoneId.of("Asia/Seoul")), Duration.ofSeconds(45), archive);
    }

    DisclosureDayController(DartCalendarClient dart, Environment environment, Clock clock, Duration timeout) {
        this(dart, environment, clock, timeout, null);
    }

    DisclosureDayController(DartCalendarClient dart, Environment environment, Clock clock, Duration timeout,
                            DisclosureDayArchive archive) {
        this.collector = new DisclosureDayCollector(dart);
        this.archive = archive;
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
            + "지난 날짜는 DB의 검증된 목록을 우선합니다. 메모리 캐시는 오늘 10분, 지난 날짜 24시간입니다. "
            + "페이지 범위 오류는 400, 동시 조회 제한은 429, 지분공시 제외 전 하루 10,000건 초과나 수집 오류는 502입니다.")
    public Page day(@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
                    @RequestParam(defaultValue = "1") int page,
                    @RequestParam(defaultValue = "false") boolean preview,
                    @RequestParam(required = false) String version) {
        LocalDate today = LocalDate.now(clock);
        if (date == null || date.isAfter(today) || date.isBefore(today.minusDays(365))
                || page < 1 || page > DisclosureDayCollector.MAX_FILINGS / PAGE_SIZE) throw invalid();
        var saved = load(date, date.equals(today));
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

    private Saved load(LocalDate date, boolean today) {
        if (!today && archive != null) {
            var stored = archived(date);
            if (stored != null) return stored;
        }
        String key = environment.getProperty("OPENDART_API_KEY", "").strip();
        CompletableFuture<Saved> result;
        boolean owner;
        synchronized (pending) {
            var now = clock.instant();
            var saved = cache.get(date);
            if (saved != null && saved.expiresAt().isAfter(now)) return saved;
            if (key.isEmpty()) throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "공시 조회를 사용할 수 없습니다.");
            retryAfter.values().removeIf(time -> !time.isAfter(now));
            owner = !pending.containsKey(date);
            if (owner && (pending.size() >= 2 || retryAfter.containsKey(date))) {
                throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, "잠시 후 다시 확인해 주세요.");
            }
            result = pending.computeIfAbsent(date, ignored -> new CompletableFuture<>());
        }
        try {
            if (!owner) return result.get(timeout.toMillis() + 2000, TimeUnit.MILLISECONDS);
            var startedAt = clock.instant();
            var task = new FutureTask<>(() -> collector.collect(key, date, today));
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
            var saved = !today && archive != null ? persist(complete, startedAt) : null;
            if (saved == null) saved = new Saved(complete, expiry, UUID.randomUUID().toString());
            remember(saved);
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

    private Saved archived(LocalDate date) {
        try {
            // A batch can replace this day between page requests. Check its version
            // without reloading thousands of rows when the cached list still matches.
            Saved recent;
            synchronized (pending) { recent = cache.get(date); }
            if (recent != null) {
                var header = archive.headers(date, date).get(date);
                if (header == null) return null;
                if (recent.version().equals(header.version())) return recent;
                synchronized (pending) { cache.remove(date, recent); }
            }
            var stored = archive.find(date).orElse(null);
            if (stored == null) return null;
            var saved = fromSnapshot(stored);
            remember(saved);
            return saved;
        } catch (RuntimeException failure) {
            LOG.log(System.Logger.Level.WARNING, "공시 목록 DB 조회 실패 {0}", date);
            return null;
        }
    }

    private Saved persist(MarketDay complete, Instant startedAt) {
        try {
            // A newer collection may have committed while this request waited on DART.
            return fromSnapshot(archive.save(complete, startedAt));
        } catch (RuntimeException failure) {
            LOG.log(System.Logger.Level.WARNING, "공시 목록 DB 저장 실패 {0}", complete.date());
            return null;
        }
    }

    private Saved fromSnapshot(DisclosureDayArchive.Snapshot snapshot) {
        return new Saved(snapshot.day(), clock.instant().plus(Duration.ofHours(24)), snapshot.version());
    }

    private void remember(Saved saved) {
        synchronized (pending) {
            cache.put(saved.day().date(), saved);
            if (cache.size() > 16) cache.pollFirstEntry();
        }
    }
}
