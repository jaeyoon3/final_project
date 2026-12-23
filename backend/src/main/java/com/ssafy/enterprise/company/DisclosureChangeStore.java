package com.ssafy.enterprise.company;

import com.ssafy.enterprise.company.DisclosureChangeController.Change;
import com.ssafy.enterprise.company.DisclosureChangeController.Changes;
import com.ssafy.enterprise.company.DisclosureChangeController.Highlight;
import com.ssafy.enterprise.company.DisclosureChangeMapper.Key;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

@Component
class DisclosureChangeStore {
    // Bump whenever filing selection, evidence extraction, or the comparison rules change.
    static final String VERSION = "period-changes-v8";
    private static final Set<String> KINDS = Set.of("ADDED", "REMOVED", "CHANGED");
    private final DisclosureChangeMapper mapper;
    private final ObjectMapper json;

    DisclosureChangeStore(DisclosureChangeMapper mapper, ObjectMapper json) {
        this.mapper = mapper;
        this.json = json;
    }

    boolean hasHistory(long companyId, int year) {
        return mapper.hasHistory(companyId, year, VERSION);
    }

    Key key(long companyId, int year, List<ReportPeriod> reports, boolean priorUsed) {
        // Reporting order matters. An amended receipt can replace even the third or fourth candidate.
        var inputs = reports.stream().map(ReportPeriod::filing)
                .map(f -> List.of(f.rceptNo(), f.title(), f.publishedOn().toString())).toList();
        String hash = DartReportXml.sha256(json.writeValueAsBytes(List.of(priorUsed, inputs)));
        return new Key(companyId, year, hash, VERSION);
    }

    Optional<Changes> find(Key key, List<ReportPeriod> reports) {
        String stored = mapper.find(key);
        if (stored == null) return Optional.empty();
        Changes value;
        try {
            var tree = json.readTree(stored);
            value = json.treeToValue(tree, Changes.class);
            // Do not let implicit JSON coercions turn corrupted fields into plausible evidence.
            if (!tree.equals(json.valueToTree(value))) throw invalid();
        } catch (RuntimeException malformed) {
            throw invalid();
        }
        validate(key, reports, value);
        return Optional.of(value);
    }

    void save(Key key, List<ReportPeriod> reports, Changes value) {
        validate(key, reports, value);
        mapper.save(key, json.writeValueAsString(value));
    }

    private void validate(Key key, List<ReportPeriod> reports, Changes value) {
        if (value == null || reports.size() < 2 || key.companyId() <= 0
                || reports.getFirst().filing().publishedOn().getYear() != key.year()) throw invalid();
        var filings = reports.stream().map(ReportPeriod::filing).toList();
        var currentYear = ReportPeriod.forYear(filings, key.year());
        var priorYear = ReportPeriod.forYear(filings, key.year() - 1);
        if (!reports.equals(ReportPeriod.extend(currentYear, priorYear))) throw invalid();
        if (!key.equals(key(key.companyId(), key.year(), reports, true))
                && (!priorYear.isEmpty() || !key.equals(key(key.companyId(), key.year(), reports, false)))) throw invalid();

        var seen = new HashSet<String>();
        for (var filing : filings) {
            if (filing.rceptNo() == null || !filing.rceptNo().matches("[0-9]{14}") || !seen.add(filing.rceptNo())
                    || !("https://dart.fss.or.kr/dsaf001/main.do?rcpNo=" + filing.rceptNo()).equals(filing.sourceUrl()))
                throw invalid();
        }
        if (!filings.getFirst().equals(value.current()) || !filings.get(1).equals(value.previous())) throw invalid();
        var checked = value.checkedAgainst();
        if (checked == null || checked.isEmpty() || checked.size() > 3 || !checked.getFirst().equals(value.previous()))
            throw invalid();
        if (checked.size() >= 2 && (filings.size() < 3 || !filings.get(2).equals(checked.get(1)))) throw invalid();
        if (checked.size() == 3) {
            var same = reports.stream().skip(1).filter(r -> r.type().equals(reports.getFirst().type()))
                    .map(ReportPeriod::filing).findFirst();
            if (same.isEmpty() || !same.get().equals(checked.get(2)) || checked.subList(0, 2).contains(same.get()))
                throw invalid();
        }
        issues(value.issues());
        highlights(value.highlights());
        boolean changed = !value.issues().isEmpty() || !value.highlights().isEmpty();
        if (!(changed ? "CHANGED" : "NO_MATCH").equals(value.status())) throw invalid();
        if (value.interests() == null || value.interests().size() > 3) throw invalid();
        for (var interest : value.interests()) {
            if (interest == null) throw invalid();
            text(interest.topic(), interest.section(), interest.quote());
        }

        var earlier = value.earlier();
        if (earlier != null) {
            highlights(earlier.highlights());
            if (filings.size() < 3 || !filings.get(2).equals(earlier.previous())
                    || !filings.get(1).equals(earlier.current()) || earlier.highlights().isEmpty()
                    || earlier.highlights().size() + value.highlights().size() > 3) throw invalid();
        }
        var wider = value.wider();
        if (wider != null) {
            issues(wider.issues());
            highlights(wider.highlights());
            if (!checked.contains(wider.previous()) || filings.size() < 3 || !filings.getFirst().equals(wider.current())
                    || !value.highlights().isEmpty() || (!value.issues().isEmpty() && !wider.issues().isEmpty())
                    || (wider.highlights().isEmpty() && wider.issues().isEmpty())) throw invalid();
            // A longer window is valid only for the nearest older filing of the current report type.
            if (!filings.get(2).equals(wider.previous())) {
                var same = reports.stream().skip(1).filter(r -> r.type().equals(reports.getFirst().type()))
                        .map(ReportPeriod::filing).findFirst();
                if (same.isEmpty() || same.get().equals(value.previous()) || !same.get().equals(wider.previous()))
                    throw invalid();
            }
        }
    }

    private static void issues(List<Change> issues) {
        if (issues == null || issues.size() > 3) throw invalid();
        for (var issue : issues) {
            if (issue == null) throw invalid();
            text(issue.topic(), issue.description(), issue.previousQuote(), issue.currentQuote());
        }
    }

    private static void highlights(List<Highlight> highlights) {
        if (highlights == null || highlights.size() > 8) throw invalid();
        for (var h : highlights) {
            if (h == null || h.tags() == null || h.tags().isEmpty()) throw invalid();
            text(h.topic(), h.description(), h.section(), h.previousQuote(), h.currentQuote(), h.kind());
            if (!KINDS.contains(h.kind())) throw invalid();
            for (String tag : h.tags()) text(tag);
        }
    }

    private static void text(String... values) {
        for (String value : values) if (value == null || value.isBlank()) throw invalid();
    }

    private static IllegalStateException invalid() {
        return new IllegalStateException("저장된 정기보고서 비교와 공시 원문 정보를 대조할 수 없습니다.");
    }
}
