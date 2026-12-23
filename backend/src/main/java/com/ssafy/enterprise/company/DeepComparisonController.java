package com.ssafy.enterprise.company;

import com.ssafy.enterprise.company.DisclosureChangeController.Changes;
import com.ssafy.enterprise.company.DisclosureChangeController.Highlight;
import com.ssafy.enterprise.company.DisclosureInterpretationController.Item;
import com.ssafy.enterprise.company.DisclosureInterpretationController.Result;
import io.swagger.v3.oas.annotations.Operation;
import java.io.IOException;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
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

import static com.ssafy.enterprise.company.DisclosureInterpreter.DEEP_VERSION;

/** Search comparable original passages on demand. A public cache miss never starts detection. */
@RestController
@RequestMapping("/api/v1/companies/{companyId}/disclosures/changes/deep")
public class DeepComparisonController {
    private record Key(long company, String previous, String current, String model, String version) {}
    private record Start(String subject, Instant at) {}
    private record Cached(List<Item> items, Instant until) {}
    private static final System.Logger LOG = System.getLogger(DeepComparisonController.class.getName());
    private final DisclosureChangeController changes;
    private final DartReportClient reports;
    private final DeepComparisonStore store;
    private final DisclosureInterpreter ai;
    private final Map<Key, CompletableFuture<List<Item>>> pending = new HashMap<>();
    private final LinkedHashMap<Key, Cached> memory = new LinkedHashMap<>(64, 0.75f, true);
    private final ArrayDeque<Start> starts = new ArrayDeque<>();

    DeepComparisonController(DisclosureChangeController changes, DartReportClient reports,
                             DeepComparisonStore store, CompanyAnalysisGms gms, ObjectMapper json) {
        this.changes = changes;
        this.reports = reports;
        this.store = store;
        this.ai = new DisclosureInterpreter(gms, json);
    }

    @GetMapping
    @Operation(summary = "공개된 AI 변화 감지 결과 조회",
            description = "신규 감지나 GMS 호출 없이 결과가 없으면 204를 반환합니다. 검토 결과 0건도 완료된 응답입니다.")
    public ResponseEntity<Result> read(@PathVariable long companyId, @RequestParam int year,
                                       @RequestParam String previousRceptNo, @RequestParam String currentRceptNo) {
        Key key = key(companyId, year, previousRceptNo, currentRceptNo);
        var cached = cached(key);
        if (cached == null) {
            try {
                if (!store.exists(companyId, previousRceptNo, currentRceptNo, key.model(), key.version()))
                    return ResponseEntity.noContent().build();
            } catch (RuntimeException error) {
                throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE);
            }
        }
        var view = verify(key, year);
        if (cached != null) return ResponseEntity.ok(result(key, cached, true));
        var found = resolve(key, view, null);
        return found == null ? ResponseEntity.noContent().build() : ResponseEntity.ok(found);
    }

    @PostMapping
    @Operation(summary = "로그인 후 정기보고서 원문에서 추가 변화 감지",
            description = "기본 비교의 직전·기준 접수번호를 검증하고 대응 문단 최대 6쌍을 대조합니다. "
                    + "결과는 DETECTED 또는 NO_MATERIAL_CHANGE입니다. 409 대상 변경, 422 대조할 발췌 부족, "
                    + "429 사용 한도, 502 원문 또는 응답 오류, 503 저장소·모델 이용 불가입니다.")
    public Result detect(@AuthenticationPrincipal Jwt jwt, @PathVariable long companyId, @RequestParam int year,
                         @RequestParam String previousRceptNo, @RequestParam String currentRceptNo) {
        if (jwt == null || jwt.getSubject() == null || jwt.getSubject().isBlank())
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        var key = key(companyId, year, previousRceptNo, currentRceptNo);
        return resolve(key, verify(key, year), jwt.getSubject());
    }

    private Key key(long id, int year, String previous, String current) {
        if (id < 1 || year < 1900 || year > 9999 || previous == null || current == null ||
                !previous.matches("[0-9]{14}") || !current.matches("[0-9]{14}") || previous.equals(current))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        return new Key(id, previous, current, ai.model(), DEEP_VERSION);
    }

    private Changes verify(Key key, int year) {
        var view = changes.changes(key.company(), year);
        if (view.previous() == null || view.current() == null || "INSUFFICIENT".equals(view.status()))
            throw DisclosureInterpretationController.insufficient();
        if (!key.previous().equals(view.previous().rceptNo()) || !key.current().equals(view.current().rceptNo()))
            throw new ResponseStatusException(HttpStatus.CONFLICT);
        return view;
    }

    private synchronized List<Item> cached(Key key) {
        var entry = memory.get(key);
        return entry != null && entry.until().isAfter(Instant.now()) ? entry.items() : null;
    }

    // Only authenticated requests can own a generation. A read cannot win the race
    // against an explicit generation and substitute an empty cache lookup for it.
    private Result resolve(Key key, Changes view, String subject) {
        CompletableFuture<List<Item>> task;
        boolean owner;
        synchronized (this) {
            var hit = cached(key);
            if (hit != null) return result(key, hit, true);
            owner = !pending.containsKey(key);
            if (owner && pending.size() >= 2) throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS);
            task = pending.computeIfAbsent(key, ignored -> new CompletableFuture<>());
        }
        if (!owner) {
            var joined = await(task);
            if (joined != null) return result(key, joined, true);
            return subject == null ? null : resolve(key, view, subject);
        }
        try {
            var evidence = pairs(key, view);
            List<Item> items;
            try {
                items = store.find(key.company(), key.previous(), key.current(), key.model(), key.version(), evidence)
                        .orElse(null);
            } catch (RuntimeException failure) {
                throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE);
            }
            boolean reused = items != null;
            if (!reused && subject != null) {
                reserve(subject);
                items = ai.detect(evidence);
                try {
                    store.save(key.company(), key.previous(), key.current(), key.model(), key.version(), evidence, items);
                } catch (RuntimeException failure) {
                    LOG.log(System.Logger.Level.WARNING, "AI 변화 감지 DB 저장 실패. 검토 결과를 메모리에 보관합니다.");
                }
            }
            synchronized (this) {
                if (items != null) {
                    memory.put(key, new Cached(items, Instant.now().plusSeconds(86400)));
                    if (memory.size() > 64) memory.pollFirstEntry();
                }
                pending.remove(key);
                task.complete(items);
            }
            return items == null ? null : result(key, items, reused);
        } catch (RuntimeException | Error failure) {
            synchronized (this) {
                pending.remove(key);
                task.completeExceptionally(failure);
            }
            throw failure;
        }
    }

    private List<Highlight> pairs(Key key, Changes view) {
        try {
            var pair = reports.comparisonPassages(key.previous(), key.current());
            var evidence = DeepComparisonEvidence.select(pair.previous(), pair.current(), view.highlights());
            if (evidence.isEmpty()) throw DisclosureInterpretationController.insufficient();
            return evidence;
        } catch (IOException failure) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "공시 원문을 읽을 수 없습니다.");
        }
    }

    private synchronized void reserve(String subject) {
        var now = Instant.now();
        while (!starts.isEmpty() && !starts.getFirst().at().plusSeconds(60).isAfter(now)) starts.removeFirst();
        if (starts.size() >= 20 || starts.stream().filter(s -> s.subject().equals(subject)).count() >= 5)
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS);
        starts.addLast(new Start(subject, now));
    }

    private static List<Item> await(CompletableFuture<List<Item>> task) {
        try {
            return task.get(90, TimeUnit.SECONDS);
        } catch (ExecutionException error) {
            if (error.getCause() instanceof ResponseStatusException failure) throw failure;
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY);
        } catch (InterruptedException error) {
            Thread.currentThread().interrupt();
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE);
        } catch (TimeoutException error) {
            throw new ResponseStatusException(HttpStatus.GATEWAY_TIMEOUT);
        }
    }

    private static Result result(Key key, List<Item> items, boolean reused) {
        return new Result(key.previous(), key.current(), key.model(), reused, items,
                items.isEmpty() ? "NO_MATERIAL_CHANGE" : "DETECTED");
    }
}
