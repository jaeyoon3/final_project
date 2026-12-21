package com.ssafy.enterprise.company;

import com.ssafy.enterprise.company.DartCalendarClient.Disclosure;
import com.ssafy.enterprise.company.DartReportXml.EvidencePassage;
import io.swagger.v3.oas.annotations.Operation;
import java.io.IOException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
public class DisclosureChangeController {
    public record Change(String topic, String description, String previousQuote, String currentQuote) {}
    public record Highlight(String topic, String description, String section, String previousQuote,
                            String currentQuote, List<String> tags, String kind) {
        Highlight(String topic, String description, String section, String previousQuote,
                  String currentQuote, List<String> tags) {
            this(topic, description, section, previousQuote, currentQuote, tags, "CHANGED");
        }
    }
    public record Earlier(Disclosure previous, Disclosure current, List<Highlight> highlights) {}
    public record Wider(Disclosure previous, Disclosure current, List<Change> issues, List<Highlight> highlights) {}
    public record Interest(String topic, String section, String quote) {}
    private record Supplement(Wider wider, Earlier earlier) {}
    public record Changes(String status, Disclosure previous, Disclosure current, List<Change> issues,
                          List<Highlight> highlights, Earlier earlier, Wider wider, List<Interest> interests) {
        Changes(String status, Disclosure previous, Disclosure current, List<Change> issues,
                List<Highlight> highlights, Earlier earlier) {
            this(status, previous, current, issues, highlights, earlier, null, List.of());
        }
    }
    private record Key(long companyId, int year, List<Disclosure> reports) {}
    private record Cached(Instant expires, Changes value) {}
    private record Fact(String template, String quantity, String quote) {}

    private final DisclosureCalendarController calendars;
    private final DartReportClient reports;
    private final LinkedHashMap<Key, Cached> cache = new LinkedHashMap<>(32, 0.75f, true);
    private final Map<Key, CompletableFuture<Changes>> pending = new HashMap<>();

    DisclosureChangeController(DisclosureCalendarController calendars, DartReportClient reports) {
        this.calendars = calendars;
        this.reports = reports;
    }

    @GetMapping("/api/v1/companies/{companyId}/disclosures/changes")
    @Operation(summary = "최근 정기보고서의 수치 변화와 같은 절에 등장하거나 사라진 표현",
            description = "주요 변화가 없으면 최신과 전전 보고서를 비교해 wider에 담습니다. 3개 미만이면 직전 쌍도 earlier로 분리합니다. "
                    + "interests는 최신 보고서 한 건에서 인용한 연구·사업 주제입니다. "
                    + "ADDED와 REMOVED는 해당 절의 언급 여부이며, 반대쪽 인용은 같은 절의 문맥입니다.")
    public Changes changes(@PathVariable long companyId, @RequestParam int year) {
        var latest = periodic(companyId, year);
        if (latest.isEmpty()) {
            return new Changes("INSUFFICIENT", null, null, List.of(), List.of(), null);
        }
        var key = new Key(companyId, year, latest);
        CompletableFuture<Changes> future;
        boolean owner;
        synchronized (pending) {
            var saved = cache.get(key);
            if (saved != null && saved.expires().isAfter(Instant.now())) return saved.value();
            owner = !pending.containsKey(key);
            if (owner && pending.size() >= 2) throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS);
            future = pending.computeIfAbsent(key, ignored -> new CompletableFuture<>());
        }
        try {
            if (!owner) return future.get(52, TimeUnit.SECONDS);
            Changes result = load(key);
            synchronized (pending) {
                long ttl = result.status().equals("INSUFFICIENT") ? 300 : 86400;
                cache.put(key, new Cached(Instant.now().plusSeconds(ttl), result));
                if (cache.size() > 32) cache.pollFirstEntry();
            }
            future.complete(result);
            return result;
        } catch (Exception failure) {
            if (failure instanceof InterruptedException) Thread.currentThread().interrupt();
            var unavailable = new ResponseStatusException(HttpStatus.BAD_GATEWAY, "정기보고서 원문을 비교하지 못했습니다.");
            if (owner) future.completeExceptionally(unavailable);
            throw unavailable;
        } finally {
            if (owner) synchronized (pending) { pending.remove(key); }
        }
    }

    private List<Disclosure> periodic(long companyId, int year) {
        return calendars.calendar(companyId, year).disclosures().stream()
                .filter(d -> d.publishedOn().getYear() == year && DartReportClient.subtype(d.title()) != null)
                .sorted(Comparator.comparing(Disclosure::publishedOn).thenComparing(Disclosure::rceptNo).reversed())
                .distinct().limit(3).toList();
    }

    private Changes load(Key key) throws IOException {
        var reportsByDate = new ArrayList<>(key.reports());
        var after = reportsByDate.getFirst();
        if (reportsByDate.size() == 1) {
            var lastYear = optional(() -> periodic(key.companyId(), key.year() - 1));
            if (lastYear == null || lastYear.isEmpty())
                return new Changes("INSUFFICIENT", null, after, List.of(), List.of(), null);
            reportsByDate.addAll(lastYear);
        }
        var before = reportsByDate.get(1);
        try {
            var pair = reports.comparisonPassages(before.rceptNo(), after.rceptNo());
            var issues = compare(pair.previous(), pair.current());
            var highlights = DisclosureHighlights.compare(pair.previous(), pair.current());
            // Keep the two time windows distinct. Organisation counts cannot fill the update quota.
            int missing = 3 - highlights.size();
            Supplement extraPair = missing <= 0 ? null : optional(() -> {
                if (reportsByDate.size() == 2 && key.reports().size() == 2)
                    reportsByDate.addAll(periodic(key.companyId(), key.year() - 1));
                if (reportsByDate.size() < 3) return null;
                var oldest = reportsByDate.get(2);
                var extra = reports.earlierPassages(oldest.rceptNo());
                Wider wider = null;
                if (highlights.isEmpty()) {
                    var extended = DisclosureHighlights.compare(extra, pair.current());
                    var metrics = issues.isEmpty() ? compare(extra, pair.current()) : List.<Change>of();
                    if (!extended.isEmpty() || !metrics.isEmpty()) wider = new Wider(oldest, after, metrics, extended);
                }
                var prior = DisclosureHighlights.compare(extra, pair.previous()).stream().limit(missing).toList();
                return new Supplement(wider, prior.isEmpty() ? null : new Earlier(oldest, before, prior));
            });
            return new Changes(issues.isEmpty() && highlights.isEmpty() ? "NO_MATCH" : "CHANGED",
                    before, after, issues, highlights, extraPair == null ? null : extraPair.earlier(),
                    extraPair == null ? null : extraPair.wider(), ResearchChanges.interests(pair.current()));
        } catch (DartReportClient.Failure failure) {
            if (!List.of("DART_013", "DART_014").contains(failure.code())) throw failure;
            return new Changes("INSUFFICIENT", before, after, List.of(), List.of(), null);
        }
    }

    // Prior-year lookup reuses the calendar cache; at most one extra XML is downloaded.
    // Interrupting the supplier task also cancels its bounded HTTP request.
    private static <T> T optional(Callable<T> task) {
        var work = new FutureTask<>(task);
        Thread.startVirtualThread(work);
        try {
            return work.get(9, TimeUnit.SECONDS);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        } catch (java.util.concurrent.ExecutionException | java.util.concurrent.TimeoutException unavailable) {
            // A missing year, provider failure or timeout must not discard the latest pair.
        } finally {
            work.cancel(true);
        }
        return null;
    }

    // Match only a count immediately before an explicit noun. Keep the rest of the
    // sentence, including dates and other counts, identical across both filings.
    private static final Pattern COUNT = Pattern.compile(
            "(?<![\\d.,+\\-])([0-9]{1,6})\\s*(개|곳)\\s*(?:의\\s*)?"
            + "(비상장\\s*종속기업|종속기업|종속회사|생산법인|판매법인|사업장|생산시설|연구소|공장)"
            + "(?=으로|[이에은는을를과]|\\s|$)");

    private static Map<String, List<Fact>> facts(List<EvidencePassage> passages) {
        var facts = new LinkedHashMap<String, List<Fact>>();
        for (var passage : passages) {
            String heading = passage.locator().replace(" ", "");
            if (!heading.endsWith("사업의개요") && !heading.endsWith("사업개요")) continue;
            for (String part : passage.text().split("(?<=다\\.)\\s*")) {
                String sentence = part.strip();
                if (!sentence.endsWith("다.") || sentence.length() > 320) continue;
                var match = COUNT.matcher(sentence);
                while (match.find()) {
                    String scope = sentence.startsWith("해외") ? "해외 " : sentence.contains("국내에서는") ? "국내 " : "";
                    String topic = scope + match.group(3);
                    String template = sentence.substring(0, match.start(1)) + "#" + sentence.substring(match.end(1));
                    var fact = new Fact(template, match.group(1) + match.group(2), sentence);
                    facts.computeIfAbsent(topic, ignored -> new ArrayList<>()).add(fact);
                }
            }
        }
        return facts;
    }

    static List<Change> compare(List<EvidencePassage> oldText, List<EvidencePassage> newText) {
        var changes = new ArrayList<Change>();
        var current = facts(newText);
        for (var entry : facts(oldText).entrySet()) {
            var next = current.get(entry.getKey());
            if (entry.getValue().size() != 1 || next == null || next.size() != 1) continue;
            Fact before = entry.getValue().getFirst(), after = next.getFirst();
            if (!before.template().equals(after.template()) || before.quantity().equals(after.quantity())) continue;
            changes.add(new Change(entry.getKey(), before.quantity() + " → " + after.quantity(),
                    before.quote(), after.quote()));
            if (changes.size() == 3) break;
        }
        return List.copyOf(changes);
    }
}
