package com.ssafy.enterprise.company;

import java.time.Clock;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.env.Environment;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@Tag(name = "기업")
public class DisclosureCalendarController {
    public record Calendar(int year, OffsetDateTime checkedAt, List<DartCalendarClient.Disclosure> disclosures) {}
    private record Key(long companyId, String corpCode, int year, boolean excludeEquity) {}
    private record Saved(Calendar value, boolean manual) {}
    private static final class Request {
        final CompletableFuture<Calendar> result = new CompletableFuture<>();
        // A check may join an ordinary GET that is already fetching from OpenDART.
        boolean manual;
    }

    private final CompanyProfileMapper companies;
    private final DartCalendarClient dart;
    private final Environment environment;
    private final Clock clock;
    private final LinkedHashMap<Key, Saved> cache = new LinkedHashMap<>(32, 0.75f, true);
    private final LinkedHashMap<Key, OffsetDateTime> retryAfter = new LinkedHashMap<>();
    private final HashMap<Key, Request> pending = new HashMap<>();

    @Autowired
    DisclosureCalendarController(CompanyProfileMapper companies, DartCalendarClient dart, Environment environment) {
        this(companies, dart, environment, Clock.system(ZoneId.of("Asia/Seoul")));
    }

    DisclosureCalendarController(CompanyProfileMapper companies, DartCalendarClient dart, Environment environment, Clock clock) {
        this.companies = companies;
        this.dart = dart;
        this.environment = environment;
        this.clock = clock;
    }

    @GetMapping("/api/v1/companies/{companyId}/disclosures/calendar")
    @Operation(summary = "연도별 전체 유형 공시 목록", description = "한국 시간으로 올해와 직전 두 해를 지원합니다. "
            + "excludeEquity=true이면 지분공시 D와 I004의 접수번호를 제외합니다. 기업·연도·필터별 24시간 캐시를 사용합니다. 최대 50페이지(5,000건)를 초과하거나 일부 페이지가 실패하면 502를 반환합니다.")
    public Calendar calendar(@PathVariable long companyId, @RequestParam int year,
                             @RequestParam(defaultValue = "false") boolean excludeEquity) {
        return load(companyId, year, false, excludeEquity);
    }

    public Calendar calendar(long companyId, int year) {
        return calendar(companyId, year, false);
    }

    boolean beforeSupportedYears(int year) {
        return year < LocalDate.now(clock).getYear() - 2;
    }

    // A delayed or amended filing may be absent from a cached company calendar.
    void invalidate(long companyId, int year) {
        synchronized (pending) {
            cache.keySet().removeIf(key -> key.companyId() == companyId && key.year() == year);
        }
    }

    // A prior year's manual refresh may change comparison candidates even if this year's list is identical.
    boolean hasNewerRawCalendar(long companyId, int year, OffsetDateTime checkedAt) {
        synchronized (pending) {
            return cache.entrySet().stream().anyMatch(entry -> {
                var key = entry.getKey();
                return key.companyId() == companyId && key.year() == year && !key.excludeEquity()
                        && entry.getValue().value().checkedAt().isAfter(checkedAt);
            });
        }
    }

    @PostMapping("/api/v1/companies/{companyId}/disclosures/calendar/check")
    @Operation(operationId = "checkDisclosureCalendar", summary = "기업별 연간 공시 목록 다시 확인",
            description = "한국 시간 기준 올해와 직전 두 해가 대상입니다. 24시간 조회 캐시와 별개로 모든 유형의 공시 목록을 "
                    + "OpenDART에서 확인합니다. 동일 기업·연도의 수동 확인 성공 결과는 60초간 재사용합니다. "
                    + "실패 시 기존 캐시를 유지하며 15초 후 다시 확인할 수 있습니다. excludeEquity=true이면 D와 I004를 제외합니다. 정기보고서 원문 저장 및 AI 호출은 하지 않습니다.",
            responses = {
                @ApiResponse(responseCode = "200", description = "조회와 같은 연간 공시 목록", useReturnTypeSchema = true),
                @ApiResponse(responseCode = "400", description = "잘못된 기업 ID 또는 지원하지 않는 연도"),
                @ApiResponse(responseCode = "404", description = "등록되지 않은 기업"),
                @ApiResponse(responseCode = "422", description = "유효한 법인번호가 없는 기업"),
                @ApiResponse(responseCode = "429", description = "동시 수집 한도 초과 또는 실패 후 재시도 대기 중"),
                @ApiResponse(responseCode = "502", description = "목록 수집 실패 또는 5,000건 한도 초과"),
                @ApiResponse(responseCode = "503", description = "공시 조회 설정 누락")
            })
    public Calendar check(@PathVariable long companyId, @RequestParam int year,
                          @RequestParam(defaultValue = "false") boolean excludeEquity) {
        return load(companyId, year, true, excludeEquity);
    }

    public Calendar check(long companyId, int year) {
        return check(companyId, year, false);
    }

    private Calendar load(long companyId, int year, boolean manual, boolean excludeEquity) {
        LocalDate today = LocalDate.now(clock);
        if (companyId <= 0 || year > today.getYear() || beforeSupportedYears(year)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "기업과 조회 연도를 확인해 주세요.");
        }
        String key = environment.getProperty("OPENDART_API_KEY", "").strip();
        if (key.isEmpty()) throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "공시 조회를 사용할 수 없습니다.");
        var company = companies.target(companyId);
        if (company == null) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "기업을 찾을 수 없습니다.");
        if (company.corpCode() == null || !company.corpCode().matches("[0-9]{8}")) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "공시 조회용 법인번호가 없습니다.");
        }

        var id = new Key(companyId, company.corpCode(), year, excludeEquity);
        Request request;
        boolean owner;
        synchronized (pending) {
            var now = OffsetDateTime.now(clock);
            var saved = cache.get(id);
            if (saved != null && (manual
                    ? saved.manual() && saved.value().checkedAt().plusSeconds(60).isAfter(now)
                    : saved.value().checkedAt().plusHours(24).isAfter(now))) return saved.value();
            owner = !pending.containsKey(id);
            if (owner && manual && retryAfter.getOrDefault(id, now).isAfter(now)) {
                throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, "잠시 후 공시를 다시 확인해 주세요.");
            }
            if (owner && pending.size() >= 4) throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS);
            request = pending.computeIfAbsent(id, ignored -> new Request());
            request.manual |= manual;
        }

        // No database or application lock is held while waiting for OpenDART.
        try {
            if (!owner) return request.result.get(excludeEquity ? 52 : 27, TimeUnit.SECONDS);
            var end = year == today.getYear() ? today : LocalDate.of(year, 12, 31);
            var disclosures = dart.fetch(key, company.corpCode(), end);
            var fetchedAt = OffsetDateTime.now(clock);
            var visible = excludeEquity ? dart.withoutEquity(key, company.corpCode(), end, disclosures) : disclosures;
            var completed = new Calendar(year, fetchedAt, visible);
            synchronized (pending) {
                if (excludeEquity) {
                    // The report-comparison endpoint can reuse the raw snapshot without refetching the year.
                    var raw = new Key(companyId, company.corpCode(), year, false);
                    var previous = cache.get(raw);
                    if (previous == null || previous.value().checkedAt().isBefore(fetchedAt)) {
                        cache.put(raw, new Saved(new Calendar(year, fetchedAt, disclosures), request.manual));
                    }
                } else {
                    var filtered = new Key(companyId, company.corpCode(), year, true);
                    var previous = cache.get(filtered);
                    if (previous != null && previous.value().checkedAt().isBefore(fetchedAt)) cache.remove(filtered);
                }
                cache.put(id, new Saved(completed, request.manual));
                while (cache.size() > 32) cache.pollFirstEntry();
                retryAfter.remove(id);
                pending.remove(id);
            }
            request.result.complete(completed);
            return completed;
        } catch (Exception failure) {
            // Never propagate provider exceptions: they may contain the request URI or response body.
            if (failure instanceof InterruptedException) Thread.currentThread().interrupt();
            var unavailable = new ResponseStatusException(HttpStatus.BAD_GATEWAY, "공시 목록을 불러오지 못했습니다.");
            if (owner) {
                synchronized (pending) {
                    if (request.manual) {
                        retryAfter.put(id, OffsetDateTime.now(clock).plusSeconds(15));
                        if (retryAfter.size() > 32) retryAfter.pollFirstEntry();
                    }
                    pending.remove(id);
                }
                request.result.completeExceptionally(unavailable);
            }
            throw unavailable;
        }
    }
}
