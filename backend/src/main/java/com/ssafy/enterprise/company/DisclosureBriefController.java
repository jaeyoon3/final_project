package com.ssafy.enterprise.company;

import com.ssafy.enterprise.company.DartCalendarClient.Disclosure;
import com.ssafy.enterprise.company.DisclosureBriefStore.Item;
import com.ssafy.enterprise.company.DisclosureBriefStore.Key;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import java.io.IOException;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.regex.Pattern;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.ObjectMapper;

@RestController
@RequestMapping("/api/v1/companies/{companyId}/disclosures/brief")
public class DisclosureBriefController {
    @Schema(name="DisclosureBriefResult")
    public record Result(String status, String sourceType, int year, String focus, String model,
                         boolean reused, List<Disclosure> sources, List<Item> items) {}
    record Sources(boolean periodic, List<Disclosure> filings) {}
    private record Selection(Key key, Sources sources) {}
    private record Start(String subject, Instant time) {}
    private record Cached(Result value, Instant until) {}
    private static final Pattern EVENT = Pattern.compile(
            "신규시설투자|시설투자|단일판매.?공급계약|공급계약체결|영업정지|영업(양수|양도)|"
            + "회사합병|회사분할|유형자산(양수|양도|취득|처분)|신규사업|사업목적변경|생산(중단|재개)|"
            + "투자판단관련주요경영사항|특허권취득|기술이전|기술도입|기업설명회|영업실적|"
            + "자산양도등의등록신청서|자산유동화계획의등록신청서|자산유동화관련중요사항발생등보고서");
    private static final Pattern EXCLUDED = Pattern.compile(
            "첨부|철회|정정요구|지분|주식등|보유상황|소유상황|의결권|주식매수|임원.?주요주주|자기주식");
    private final DisclosureCalendarController calendars;
    private final DisclosureBriefEvidence evidence;
    private final DisclosureBriefStore store;
    private final CompanyAnalysisGms gms;
    private final ObjectMapper json;
    private final DisclosureBriefAnalysis analyst;
    private final Map<Key, CompletableFuture<Result>> pending = new HashMap<>();
    private final LinkedHashMap<Key, Cached> cache = new LinkedHashMap<>(64, .75f, true);
    private final ArrayDeque<Start> starts = new ArrayDeque<>();

    DisclosureBriefController(DisclosureCalendarController calendars, DisclosureBriefEvidence evidence,
                              DisclosureBriefStore store, CompanyAnalysisGms gms, ObjectMapper json) {
        this.calendars = calendars;
        this.evidence = evidence;
        this.store = store;
        this.gms = gms;
        this.json = json;
        this.analyst = new DisclosureBriefAnalysis(gms, json);
    }

    @GetMapping
    @Operation(summary = "선택한 연도와 관점의 공개 공시 분석 조회",
            description = "관점은 BUSINESS 또는 INTERVIEW입니다. 저장되지 않았으면 204, 대상이 없으면 NO_SOURCE입니다. 원문 수집과 GMS 생성은 실행하지 않습니다.")
    public ResponseEntity<Result> read(@PathVariable long companyId, @RequestParam int year, @RequestParam String focus) {
        var saved = lookup(selection(companyId, year, focus));
        return saved == null ? ResponseEntity.noContent().build() : ResponseEntity.ok(saved);
    }

    @PostMapping
    @Operation(summary = "선택한 연도 기업의 사업 내용 또는 면접 준비 분석",
            description = "로그인 후 BUSINESS 또는 INTERVIEW를 선택합니다. 최신 정기보고서 한 건과 주요 공시 최대 세 건의 원문에서 "
                    + "확인한 내용만 분석합니다. 원문이 없으면 NO_SOURCE이며 AI를 호출하지 않습니다.")
    public Result analyze(@AuthenticationPrincipal Jwt jwt, @PathVariable long companyId, @RequestParam int year,
                          @RequestParam String focus) {
        if (jwt == null || jwt.getSubject() == null || jwt.getSubject().isBlank())
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        var plan = selection(companyId, year, focus);
        var saved = lookup(plan);
        if (saved != null) return saved;
        var key = plan.key();
        CompletableFuture<Result> job;
        boolean owner;
        synchronized (this) {
            var hit = memory(key);
            if (hit != null) return hit;
            owner = !pending.containsKey(key);
            if (owner) reserve(jwt.getSubject());
            job = pending.computeIfAbsent(key, ignored -> new CompletableFuture<>());
        }
        if (!owner) return await(job);
        try {
            var result = generate(plan);
            synchronized (this) {
                cache.put(key, new Cached(reuse(result), Instant.now().plusSeconds(
                        "NO_SOURCE".equals(result.status()) ? 300 : 86400)));
                if (cache.size() > 64) cache.pollFirstEntry();
            }
            job.complete(result);
            return result;
        } catch (RuntimeException | Error failure) {
            job.completeExceptionally(failure);
            throw failure;
        } finally {
            synchronized (this) { pending.remove(key); }
        }
    }

    static Sources select(List<Disclosure> calendar, int year) {
        var reports = ReportPeriod.forYear(calendar, year);
        var chosen = new ArrayList<Disclosure>();
        if (!reports.isEmpty()) chosen.add(reports.getFirst().filing());
        var events = calendar.stream().filter(f -> f.publishedOn().getYear() == year)
                .filter(f -> {
                    var title = f.title().replaceAll("[\\s\\p{Z}]+", "");
                    return !EXCLUDED.matcher(title).find() && EVENT.matcher(title).find();
                }).sorted(Comparator.comparing(Disclosure::publishedOn).thenComparing(Disclosure::rceptNo).reversed())
                .toList();
        // Prefer a spread of event types over multiple corrections of the same title.
        var kinds = new java.util.HashSet<String>();
        for (var filing : events) {
            String category = filing.title().replaceAll("^\\[기재정정]|[\\s\\p{Z}]+", "");
            if (kinds.add(category)) chosen.add(filing);
            if (kinds.size() == 3) break;
        }
        return new Sources(!reports.isEmpty(), List.copyOf(chosen));
    }

    private Selection selection(long id, int year, String focus) {
        if (id < 1 || year < 1900 || year > 9999 || !("BUSINESS".equals(focus) || "INTERVIEW".equals(focus)))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        var sources = select(calendars.calendar(id, year, true).disclosures(), year);
        var fingerprint = DartReportXml.sha256(json.writeValueAsBytes(sources.filings()));
        return new Selection(new Key(id, year, focus, gms.model, DisclosureBriefAnalysis.VERSION, fingerprint), sources);
    }

    private Result lookup(Selection plan) {
        if (plan.sources().filings().isEmpty()) return result(plan, "NO_SOURCE", List.of(), List.of(), false);
        var hit = memory(plan.key());
        if (hit != null) return hit;
        try {
            var saved = store.find(plan.key());
            if (saved.isEmpty()) return null;
            var receipts = saved.get().receipts();
            var reviewed = plan.sources().filings().stream().filter(f -> receipts.contains(f.rceptNo())).toList();
            if (reviewed.size() != receipts.size()) throw new IllegalStateException();
            var items = saved.get().items();
            for (var item : items) {
                if (reviewed.stream().noneMatch(f -> f.rceptNo().equals(item.rceptNo())
                        && f.sourceUrl().equals(item.sourceUrl()) && f.title().equals(item.title())
                        && f.publishedOn().toString().equals(item.publishedOn()))) throw new IllegalStateException();
            }
            return result(plan, items.isEmpty() ? "NO_INSIGHT" : "SUMMARIZED", reviewed, items, true);
        } catch (RuntimeException error) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE);
        }
    }

    private Result generate(Selection plan) {
        try {
            var source = plan.sources();
            int start = source.periodic() ? 1 : 0;
            var events = source.filings().subList(start, source.filings().size());
            List<DisclosureBriefEvidence.Passage> regular = source.periodic()
                    ? evidence.select(List.of(source.filings().getFirst()), true) : List.of();
            List<DisclosureBriefEvidence.Passage> other = events.isEmpty() ? List.of() : evidence.select(events, false);
            var passages = new ArrayList<DisclosureBriefEvidence.Passage>();
            // Reserve up to three places for the first excerpt of each event.
            regular.stream().limit(6 - Math.min(3, other.size())).forEach(passages::add);
            other.stream().limit(6 - passages.size()).forEach(passages::add);
            if (passages.isEmpty()) return result(plan, "NO_SOURCE", List.of(), List.of(), false);
            var reviewed = passages.stream().map(DisclosureBriefEvidence.Passage::filing).distinct().toList();
            if (!source.filings().containsAll(reviewed)) throw new ResponseStatusException(HttpStatus.BAD_GATEWAY);
            var items = analyst.analyze(passages, plan.key().focus());
            try {
                store.save(plan.key(), reviewed.stream().map(Disclosure::rceptNo).toList(), items);
            } catch (RuntimeException failure) {
                System.getLogger(getClass().getName()).log(System.Logger.Level.WARNING,
                        "공시 분석 저장 실패. 동일 서버에서 검토 결과를 임시 보관합니다.");
            }
            return result(plan, items.isEmpty() ? "NO_INSIGHT" : "SUMMARIZED", reviewed, items, false);
        } catch (IOException error) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "분석할 공시 원문을 읽지 못했습니다.");
        }
    }

    private synchronized Result memory(Key key) {
        var entry = cache.get(key);
        return entry != null && entry.until().isAfter(Instant.now()) ? entry.value() : null;
    }

    private void reserve(String subject) {
        var now = Instant.now();
        while (!starts.isEmpty() && !starts.getFirst().time().plusSeconds(60).isAfter(now)) starts.removeFirst();
        if (pending.size() >= 2 || starts.size() >= 20 || starts.stream().filter(s -> subject.equals(s.subject())).count() >= 5)
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS);
        starts.addLast(new Start(subject, now));
    }

    private static Result result(Selection plan, String status, List<Disclosure> reviewed, List<Item> items, boolean reused) {
        var k = plan.key();
        boolean regular = plan.sources().periodic() && reviewed.contains(plan.sources().filings().getFirst());
        String type = regular ? (reviewed.size() > 1 ? "MIXED" : "PERIODIC") : "OTHER";
        return new Result(status, type, k.year(), k.focus(), k.model(), reused, reviewed, items);
    }

    private static Result reuse(Result r) {
        return new Result(r.status(), r.sourceType(), r.year(), r.focus(), r.model(), true, r.sources(), r.items());
    }

    private static Result await(CompletableFuture<Result> job) {
        try {
            return reuse(job.get(90,TimeUnit.SECONDS));
        } catch (ExecutionException failure) {
            if (failure.getCause() instanceof ResponseStatusException response) throw response;
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE);
        } catch (TimeoutException timeout) {
            throw new ResponseStatusException(HttpStatus.GATEWAY_TIMEOUT);
        }
    }
}
