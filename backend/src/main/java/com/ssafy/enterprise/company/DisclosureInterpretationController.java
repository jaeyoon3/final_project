package com.ssafy.enterprise.company;

import com.ssafy.enterprise.company.DisclosureChangeController.Change;
import com.ssafy.enterprise.company.DisclosureChangeController.Highlight;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.ObjectMapper;

/** Only public, server-derived passages enter the model and the shared cache. */
@RestController
public class DisclosureInterpretationController {
    @Schema(name = "DisclosureInterpretationItem")
    public record Item(String topic, String kind, String section, String previousQuote, String currentQuote,
                       String interpretation, String question) {}
    @Schema(name = "DisclosureInterpretationResult")
    public record Result(String previousRceptNo, String currentRceptNo, String model, boolean reused,
                         List<Item> items, String status) {}
    private record Key(long companyId, String previous, String current, String model, String version,
                       List<Highlight> evidence) {}
    private record Cached(Instant until, List<Item> items) {}
    private record Start(String subject, Instant time) {}

    private static final System.Logger LOG = System.getLogger(DisclosureInterpretationController.class.getName());
    private final DisclosureInterpretationStore store;
    private final DisclosureChangeController changes;
    private final DisclosureInterpreter interpreter;
    private final Map<Key, CompletableFuture<List<Item>>> pending = new LinkedHashMap<>();
    private final LinkedHashMap<Key, Cached> cache = new LinkedHashMap<>(128, 0.75f, true);
    private final List<Start> starts = new ArrayList<>();

    DisclosureInterpretationController(DisclosureChangeController changes, CompanyAnalysisGms gms, ObjectMapper json,
                                       DisclosureInterpretationStore store) {
        this.store = store;
        this.changes = changes;
        this.interpreter = new DisclosureInterpreter(gms, json);
    }

    @PostMapping("/api/v1/companies/{companyId}/disclosures/changes/interpret")
    @Operation(summary = "로그인 후 선택한 정기보고서 두 건의 주요 변화 해석",
            description = "GET changes에 나온 최신 또는 전전 비교의 접수번호 쌍이 필요합니다. 신규 요청만 GMS를 호출합니다. "
                    + "검토한 발췌에서 의미 있는 변화를 고르지 않은 경우 200과 NO_MATERIAL_CHANGE를 반환합니다. "
                    + "409는 비교 대상 변경, 422는 비교 근거 부족 또는 입력 한도 초과, 429는 호출 제한, 502는 근거 검증 실패, 503은 모델 이용 불가입니다.")
    public Result interpret(@AuthenticationPrincipal Jwt jwt, @PathVariable long companyId, @RequestParam int year,
                            @RequestParam String previousRceptNo, @RequestParam String currentRceptNo) {
        if (jwt == null || jwt.getSubject() == null) throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        var key = selection(companyId, year, previousRceptNo, currentRceptNo);
        var saved = lookup(key);
        return saved != null ? saved : generate(key, jwt.getSubject());
    }

    @GetMapping("/api/v1/companies/{companyId}/disclosures/changes/interpret")
    @Operation(summary = "공통 해석 조회", description = "GMS를 호출하지 않습니다. 검토 결과가 없으면 204를 반환합니다. "
            + "NO_MATERIAL_CHANGE는 같은 근거·모델·버전에 대해 메모리에서 최대 30분 동안 재사용합니다.")
    public ResponseEntity<Result> read(@PathVariable long companyId, @RequestParam int year,
                                       @RequestParam String previousRceptNo, @RequestParam String currentRceptNo) {
        var saved = lookup(selection(companyId, year, previousRceptNo, currentRceptNo));
        return saved == null ? ResponseEntity.noContent().build() : ResponseEntity.ok(saved);
    }

    private Key selection(long companyId, int year, String previousRceptNo, String currentRceptNo) {
        if (companyId <= 0 || !valid(previousRceptNo) || !valid(currentRceptNo) || previousRceptNo.equals(currentRceptNo))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);

        var view = changes.changes(companyId, year);
        if (view.current() == null || view.previous() == null || "INSUFFICIENT".equals(view.status()))
            throw insufficient();
        if (!currentRceptNo.equals(view.current().rceptNo())) throw stale();
        List<Highlight> evidence;
        if (previousRceptNo.equals(view.previous().rceptNo())) {
            evidence = candidates(view.highlights(), view.issues());
        } else if (view.wider() != null && previousRceptNo.equals(view.wider().previous().rceptNo())
                && currentRceptNo.equals(view.wider().current().rceptNo())) {
            evidence = candidates(view.wider().highlights(), view.wider().issues());
        } else {
            throw stale();
        }
        if (evidence.isEmpty()) throw insufficient();
        return new Key(companyId, previousRceptNo, currentRceptNo, interpreter.model(), DisclosureInterpreter.VERSION, evidence);
    }

    private Result lookup(Key key) {
        synchronized (pending) {
            var hit = cache.get(key);
            if (hit != null && hit.until().isAfter(Instant.now())) return result(key, hit.items(), true);
        }
        try {
            var items = store.find(key.companyId(), key.previous(), key.current(), key.model(), key.version(), key.evidence());
            if (items.isEmpty()) return null;
            remember(key, items.get());
            return result(key, items.get(), true);
        } catch (RuntimeException failure) {
            // A missing migration or unreadable row is not permission to spend credits again.
            LOG.log(System.Logger.Level.WARNING, "공시 해석 저장소 조회 실패. 009 마이그레이션과 DB 상태를 확인하세요.");
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE);
        }
    }

    private void remember(Key key, List<Item> items) {
        synchronized (pending) {
            // An explicit empty selection is valid for this sample of excerpts only.
            cache.put(key, new Cached(Instant.now().plusSeconds(items.isEmpty() ? 1800 : 86400), items));
            if (cache.size() > 128) cache.pollFirstEntry();
        }
    }

    private static boolean valid(String id) {
        return id != null && id.matches("[0-9]{14}");
    }

    private static ResponseStatusException stale() {
        return new ResponseStatusException(HttpStatus.CONFLICT, "화면의 접수번호와 현재 비교 대상이 다릅니다.");
    }

    static ResponseStatusException insufficient() {
        return new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "해석할 변화의 근거가 충분하지 않습니다.");
    }

    private static List<Highlight> candidates(List<Highlight> highlights, List<Change> issues) {
        var rows = new ArrayList<>(highlights);
        for (var issue : issues) {
            rows.add(new Highlight(issue.topic(), issue.description(), "사업의 개요", issue.previousQuote(),
                    issue.currentQuote(), List.of(), "NUMBER"));
        }
        return rows.stream().filter(row -> !row.previousQuote().isBlank() && !row.currentQuote().isBlank()
                && !row.previousQuote().strip().equals(row.currentQuote().strip()))
                .limit(8).toList();
    }

    private Result generate(Key key, String subject) {
        CompletableFuture<List<Item>> job;
        boolean owner;
        synchronized (pending) {
            var now = Instant.now();
            var saved = cache.get(key);
            if (saved != null && saved.until().isAfter(now)) return result(key, saved.items(), true);
            owner = !pending.containsKey(key);
            if (owner) {
                starts.removeIf(s -> !s.time().plusSeconds(60).isAfter(now));
                if (pending.size() >= 2 || starts.size() >= 20 ||
                        starts.stream().filter(s -> subject.equals(s.subject())).count() >= 5)
                    throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS);
                starts.add(new Start(subject, now));
            }
            job = pending.computeIfAbsent(key, ignored -> new CompletableFuture<>());
        }
        if (!owner) return result(key, await(job), true);
        try {
            List<Item> items = interpreter.interpret(key.evidence());
            if (!items.isEmpty()) {
                try {
                    store.save(key.companyId(), key.previous(), key.current(), key.model(), key.version(), key.evidence(), items);
                } catch (RuntimeException failure) {
                    LOG.log(System.Logger.Level.WARNING, "공시 해석 DB 저장 실패. 검증된 결과를 임시 보관합니다.");
                }
            }
            remember(key, items);
            job.complete(items);
            return result(key, items, false);
        } catch (RuntimeException error) {
            job.completeExceptionally(error);
            throw error;
        } finally {
            synchronized (pending) { pending.remove(key); }
        }
    }

    private static List<Item> await(CompletableFuture<List<Item>> job) {
        try {
            return job.get(35, TimeUnit.SECONDS);
        } catch (ExecutionException failure) {
            if (failure.getCause() instanceof ResponseStatusException response) throw response;
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY);
        } catch (InterruptedException error) {
            Thread.currentThread().interrupt();
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE);
        } catch (TimeoutException timeout) {
            throw new ResponseStatusException(HttpStatus.GATEWAY_TIMEOUT);
        }
    }

    private static Result result(Key key, List<Item> items, boolean reused) {
        return new Result(key.previous(), key.current(), key.model(), reused, items,
                items.isEmpty() ? "NO_MATERIAL_CHANGE" : "INTERPRETED");
    }
}
