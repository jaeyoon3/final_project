package com.ssafy.enterprise.company;

import com.ssafy.enterprise.company.DartCalendarClient.Disclosure;
import com.ssafy.enterprise.company.DartReportXml.EvidencePassage;
import io.swagger.v3.oas.annotations.Operation;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Autowired;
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
    private record Supplement(Wider wider, Earlier earlier) {
        static final Supplement EMPTY = new Supplement(null, null);
    }
    public record Changes(String status, Disclosure previous, Disclosure current, List<Change> issues,
                          List<Highlight> highlights, Earlier earlier, Wider wider, List<Interest> interests,
                          List<Disclosure> checkedAgainst) {
        Changes(String status, Disclosure previous, Disclosure current, List<Change> issues,
                List<Highlight> highlights, Earlier earlier, Wider wider, List<Interest> interests) {
            this(status, previous, current, issues, highlights, earlier, wider, interests,
                    previous == null || "INSUFFICIENT".equals(status) ? List.of()
                            : wider == null ? List.of(previous) : List.of(previous, wider.previous()));
        }

        Changes(String status, Disclosure previous, Disclosure current, List<Change> issues,
                List<Highlight> highlights, Earlier earlier) {
            this(status, previous, current, issues, highlights, earlier, null, List.of());
        }
    }
    private record Key(long companyId, int year, List<ReportPeriod> reports) {}
    private record Cached(Instant expires, OffsetDateTime priorCheckedAt, Changes value) {}
    private record Fact(String template, String quantity, String quote) {}

    private static final System.Logger LOG = System.getLogger(DisclosureChangeController.class.getName());
    private final DisclosureCalendarController calendars;
    private final DisclosureChangeStore store;
    private final DartReportClient reports;
    private final LinkedHashMap<Key, Cached> cache = new LinkedHashMap<>(32, 0.75f, true);
    private final Map<Key, CompletableFuture<Changes>> pending = new HashMap<>();

    DisclosureChangeController(DisclosureCalendarController calendars, DartReportClient reports) {
        this(calendars, reports, null);
    }

    @Autowired
    DisclosureChangeController(DisclosureCalendarController calendars, DartReportClient reports, DisclosureChangeStore store) {
        this.calendars = calendars;
        this.reports = reports;
        this.store = store;
    }

    @GetMapping("/api/v1/companies/{companyId}/disclosures/changes")
    @Operation(summary = "선택 연도의 정기보고서 변화와 주요 주제",
            description = "선택 연도에 접수된 보고서 중 기간별 마지막 본문을 고릅니다. 기업·연도·보고서 목록·규칙 버전이 같은 완료 결과를 재사용합니다. "
                    + "주요 변화가 없으면 두 기간 전과 필요 시 같은 유형의 과거 보고서까지 대조해 wider에 담습니다. "
                    + "주요 변화 3개 미만이면 직전 쌍의 변화는 earlier로 구분합니다. 보고서가 한 건이어도 interests에 최신 보고서의 주제를 담을 수 있습니다. "
                    + "checkedAgainst는 변화 유무와 관계없이 current와 실제 대조를 마친 상대 보고서를 순서대로 담습니다. "
                    + "ADDED와 REMOVED는 해당 절의 언급 여부이며, 반대쪽 인용은 같은 절의 문맥입니다.")
    public Changes changes(@PathVariable long companyId, @RequestParam int year) {
        var latest = ReportPeriod.forYear(calendars.calendar(companyId, year).disclosures(), year);
        if (latest.isEmpty()) {
            return new Changes("INSUFFICIENT", null, null, List.of(), List.of(), null);
        }
        var key = new Key(companyId, year, latest);
        CompletableFuture<Changes> future;
        boolean owner;
        synchronized (pending) {
            var saved = cache.get(key);
            if (saved != null && saved.expires().isAfter(Instant.now())) {
                if (saved.priorCheckedAt() == null || !calendars.hasNewerRawCalendar(companyId, year - 1, saved.priorCheckedAt()))
                    return saved.value();
            }
            owner = !pending.containsKey(key);
            if (owner && pending.size() >= 2) throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS);
            future = pending.computeIfAbsent(key, ignored -> new CompletableFuture<>());
        }
        try {
            if (!owner) return future.get(52, TimeUnit.SECONDS);
            var history = new History(key);
            history.ensure(2);
            Changes result = history.restore().orElse(null);
            if (result == null) {
                result = load(history);
                history.persist(result);
            }
            synchronized (pending) {
                long ttl = history.partial || result.status().equals("INSUFFICIENT") ? 300 : 86400;
                cache.put(key, new Cached(Instant.now().plusSeconds(ttl), history.priorCheckedAt, result));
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

    // Use the same period selection, extraction and versioned store as interactive requests.
    // The worker uses closed days only and cannot treat a partial response as a completed job.
    String compareForBatch(long companyId, int year, List<Disclosure> rows, Supplier<List<Disclosure>> prior)
            throws IOException {
        var latest = ReportPeriod.forYear(rows, year);
        calendars.invalidate(companyId, year);
        if (latest.isEmpty()) return "INSUFFICIENT";
        var key = new Key(companyId, year, latest);
        var history = new History(key, prior);
        history.ensure(2);
        Changes result = history.restore().orElse(null);
        if (result == null) {
            result = load(history);
            history.persist(result);
        }
        if (history.partial) throw new IOException("Incomplete comparison");
        synchronized (pending) {
            cache.remove(key);
        }
        return result.status();
    }

    // One owner per cache key. Never call the previous-year calendar more than once per comparison.
    private final class History {
        private final Key key;
        private final Supplier<List<Disclosure>> archivedPrior;
        private final List<Disclosure> checked = new ArrayList<>(3);
        private final Map<Disclosure, List<EvidencePassage>> extensions = new LinkedHashMap<>();
        private List<ReportPeriod> periods;
        private boolean triedPrior;
        private boolean fetchedPrior;
        private DisclosureCalendarController.Calendar priorCalendar;
        private OffsetDateTime priorCheckedAt;
        private boolean partial;

        History(Key key) {
            this(key, null);
        }

        History(Key key, Supplier<List<Disclosure>> archivedPrior) {
            this.key = key;
            this.archivedPrior = archivedPrior;
            periods = key.reports();
        }

        void ensure(int count) {
            // A late correction of a much older period must not displace an intervening filing.
            if (periods.size() < count || periods.get(count - 1).month().isBefore(YearMonth.of(key.year() - 1, 12)))
                includePrior();
        }

        private DisclosureCalendarController.Calendar prior() {
            if (!fetchedPrior) {
                fetchedPrior = true;
                priorCalendar = archivedPrior == null
                        ? optional(() -> calendars.calendar(key.companyId(), key.year() - 1))
                        : new DisclosureCalendarController.Calendar(key.year() - 1, OffsetDateTime.now(), archivedPrior.get());
            }
            return priorCalendar;
        }

        void includePrior() {
            if (triedPrior || calendars.beforeSupportedYears(key.year() - 1)) return;
            triedPrior = true;
            var prior = prior();
            if (prior == null) {
                partial = true;
                return;
            }
            priorCheckedAt = prior.checkedAt();
            periods = ReportPeriod.extend(periods, ReportPeriod.forYear(prior.disclosures(), key.year() - 1));
        }

        private DisclosureChangeMapper.Key storageKey(List<ReportPeriod> inputs, boolean usedPrior) {
            return store.key(key.companyId(), key.year(), inputs, usedPrior);
        }

        Optional<Changes> restore() {
            if (store == null || partial || periods.size() < 2) return Optional.empty();
            try {
                var found = store.find(storageKey(periods, triedPrior), periods);
                if (found.isPresent() || triedPrior || calendars.beforeSupportedYears(key.year() - 1))
                    return found;
                // On a cold server only a previous cross-year result can justify fetching another calendar.
                boolean mayNeedPrior = periods.size() < 3
                        || periods.get(2).month().isBefore(YearMonth.of(key.year() - 1, 12))
                        || periods.stream().skip(1).noneMatch(r -> r.type().equals(periods.getFirst().type()));
                if (!mayNeedPrior || !store.hasHistory(key.companyId(), key.year())) return Optional.empty();
                var prior = prior();
                if (prior == null) return Optional.empty();
                var combined = ReportPeriod.extend(periods, ReportPeriod.forYear(prior.disclosures(), key.year() - 1));
                var restored = store.find(storageKey(combined, true), combined);
                if (restored.isPresent()) priorCheckedAt = prior.checkedAt();
                return restored;
            } catch (RuntimeException failure) {
                if (archivedPrior != null) throw failure;
                logFailure("read", failure);
                return Optional.empty();
            }
        }

        void persist(Changes result) {
            if (store == null || partial || "INSUFFICIENT".equals(result.status())) return;
            try {
                store.save(storageKey(periods, triedPrior), periods, result);
            } catch (RuntimeException failure) {
                // A storage failure must not hide a comparison already verified from the originals.
                partial = true;
                logFailure("write", failure);
            }
        }

        private void logFailure(String operation, RuntimeException failure) {
            LOG.log(System.Logger.Level.WARNING, "Disclosure comparison {0} failed for company {1}, year {2} ({3})",
                    operation, key.companyId(), key.year(), failure.getClass().getSimpleName());
        }

        List<EvidencePassage> passages(Disclosure report) {
            if (archivedPrior != null) {
                try {
                    return reports.batchPassages(report.rceptNo());
                } catch (IOException failure) {
                    throw new UncheckedIOException(failure);
                }
            }
            var text = optional(() -> reports.earlierPassages(report.rceptNo()));
            if (text == null) partial = true;
            return text;
        }

        // The first three periods have already been compared. Only look further if their types differ.
        Disclosure sameType() {
            String type = periods.getFirst().type();
            if (periods.get(1).type().equals(type) || periods.get(2).type().equals(type)) return null;
            if (periods.stream().skip(3).noneMatch(f -> f.type().equals(type))) includePrior();
            return periods.stream().skip(3).filter(f -> f.type().equals(type))
                    .map(ReportPeriod::filing).findFirst().orElse(null);
        }
    }

    private Changes load(History history) throws IOException {
        var after = history.periods.getFirst().filing();
        if (history.periods.size() == 1) {
            var current = history.passages(after);
            return new Changes("INSUFFICIENT", null, after, List.of(), List.of(), null, null,
                    current == null ? List.of() : ResearchChanges.interests(current));
        }
        var before = history.periods.get(1).filing();
        try {
            var pair = reports.comparisonPassages(before.rceptNo(), after.rceptNo());
            var issues = compare(pair.previous(), pair.current());
            var highlights = DisclosureHighlights.compare(pair.previous(), pair.current());
            history.checked.add(before);
            var extra = supplement(history, pair, highlights.size(), issues.isEmpty());
            // A weak wording match must never displace stronger evidence from a wider period.
            if (issues.isEmpty() && highlights.isEmpty() && extra.wider() == null) {
                highlights = wording(pair.previous(), pair.current());
                if (highlights.isEmpty()) {
                    for (var entry : history.extensions.entrySet()) {
                        var matched = wording(entry.getValue(), pair.current());
                        if (matched.isEmpty()) continue;
                        extra = new Supplement(new Wider(entry.getKey(), after, List.of(), matched), extra.earlier());
                        break;
                    }
                } else if (extra.earlier() != null) {
                    var prior = extra.earlier();
                    var remaining = prior.highlights().stream().limit(3 - highlights.size()).toList();
                    extra = remaining.isEmpty() ? Supplement.EMPTY :
                            new Supplement(null, new Earlier(prior.previous(), prior.current(), remaining));
                }
            }
            return new Changes(issues.isEmpty() && highlights.isEmpty() ? "NO_MATCH" : "CHANGED",
                    before, after, issues, highlights, extra.earlier(), extra.wider(),
                    ResearchChanges.interests(pair.current()), List.copyOf(history.checked));
        } catch (DartReportClient.Failure failure) {
            if (!List.of("DART_013", "DART_014").contains(failure.code())) throw failure;
            return new Changes("INSUFFICIENT", before, after, List.of(), List.of(), null);
        }
    }

    private static List<Highlight> wording(List<EvidencePassage> before, List<EvidencePassage> after) {
        var specific = DisclosureHighlights.controlWording(before, after);
        return specific.isEmpty() ? DisclosureTextDiff.compare(before, after) : specific;
    }

    private Supplement supplement(History history, DartReportClient.PassagePair pair, int found, boolean wantCounts) {
        if (found >= 3) return Supplement.EMPTY;
        history.ensure(3);
        if (history.periods.size() < 3) return Supplement.EMPTY;
        var current = history.periods.getFirst().filing();
        var previous = history.periods.get(1).filing();
        var third = history.periods.get(2).filing();
        var extra = history.passages(third);
        if (extra == null) return Supplement.EMPTY;

        // Keep the prior pair separate. A change in an organisation count cannot fill a topic slot.
        var prior = DisclosureHighlights.compare(extra, pair.previous()).stream().limit(3 - found).toList();
        var earlier = prior.isEmpty() ? null : new Earlier(third, previous, prior);
        if (found > 0) return new Supplement(null, earlier);

        var extended = wider(third, current, extra, pair.current(), wantCounts);
        history.checked.add(third);
        history.extensions.put(third, extra);
        if (extended != null && !extended.highlights().isEmpty()) return new Supplement(extended, earlier);

        // Prefer a verified topic from the same report type over a wider count alone.
        var same = history.sameType();
        var text = same == null ? null : history.passages(same);
        if (text == null) return new Supplement(extended, earlier);
        var alternative = wider(same, current, text, pair.current(), wantCounts && extended == null);
        history.checked.add(same);
        history.extensions.put(same, text);
        return new Supplement(alternative != null ? alternative : extended, earlier);
    }

    private static Wider wider(Disclosure earlier, Disclosure current, List<EvidencePassage> before,
                               List<EvidencePassage> after, boolean wantCounts) {
        var highlights = DisclosureHighlights.compare(before, after);
        var issues = wantCounts ? compare(before, after) : List.<Change>of();
        return highlights.isEmpty() && issues.isEmpty() ? null : new Wider(earlier, current, issues, highlights);
    }

    // One prior-year calendar and up to two supplemental XML calls, plus the main 30s comparison,
    // fit within the 52s join timeout. Cancellation interrupts the bounded HTTP request.
    private static <T> T optional(Callable<T> task) {
        var work = new FutureTask<>(task);
        Thread.startVirtualThread(work);
        try {
            return work.get(7, TimeUnit.SECONDS);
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
    private static final Pattern DIVISIONS = Pattern.compile(
            "^당사는 (?:핵심 사업부인 )?[^.]{1,140}본부 등 총 (\\d{1,5})개의 사업본부(?:와 |를 ).*운영하고 있습니다\\.$");
    private static final Pattern PATENTS = Pattern.compile(
            "총 (\\d{1,6})건의 특허 등록(?:을|도) 완료(?:한 상태입니다|했습니다)\\.$");
    private static final Pattern RESTRICTED_SCOPE = Pattern.compile("해외|국내|별도|연결기준|전년|예정|목표|계획|검토|추진|부문별");

    // Compare explicit company totals only. Individual division names can change
    // during reorganisation. Keep both full sentences as verbatim evidence.
    private static void totals(Map<String, List<Fact>> facts, String heading, String sentence, boolean overview) {
        if (RESTRICTED_SCOPE.matcher(sentence.replace(" ", "")).find()) return;
        var match = (overview ? DIVISIONS : PATENTS).matcher(sentence);
        if (!match.find()) return;
        String topic = overview ? "사업본부" : "특허 등록";
        String prefix = overview ? "" : sentence.substring(0, match.start(1)).replace(" ", "");
        String template = heading + "|" + prefix + "#" + sentence.substring(match.end(1));
        facts.computeIfAbsent(topic, ignored -> new ArrayList<>())
                .add(new Fact(template, match.group(1) + (overview ? "개" : "건"), sentence));
    }

    private static Map<String, List<Fact>> facts(List<EvidencePassage> passages) {
        var facts = new LinkedHashMap<String, List<Fact>>();
        for (var passage : passages) {
            String heading = passage.locator().replace(" ", "");
            boolean overview = heading.endsWith("사업의개요") || heading.endsWith("사업개요");
            if (!overview && !heading.endsWith("연구개발활동")) continue;
            for (String part : passage.text().split("(?<=다\\.)\\s*")) {
                String sentence = part.strip();
                if (!sentence.endsWith("다.") || sentence.length() > 320) continue;
                totals(facts, heading, sentence, overview);
                if (!overview) continue;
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
