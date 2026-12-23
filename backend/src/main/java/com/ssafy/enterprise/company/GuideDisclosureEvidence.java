package com.ssafy.enterprise.company;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import com.ssafy.enterprise.company.DartCalendarClient.Disclosure;
import com.ssafy.enterprise.company.DisclosureChangeController.Change;
import com.ssafy.enterprise.company.DisclosureChangeController.Highlight;

/** Only receipt IDs leave the application context. The issuer's OpenDART calendar supplies every fact. */
@Service
@Profile("guide-api")
public class GuideDisclosureEvidence {
    public record Filing(String rceptNo, String title, String publishedOn, String sourceUrl) {}
    public record Evidence(List<Filing> filings, String summary, String changeSummary, int unverifiedCount) {}

    private final DisclosureCalendarController calendars;
    private final DisclosureChangeController changes;

    GuideDisclosureEvidence(DisclosureCalendarController calendars, DisclosureChangeController changes) {
        this.calendars = calendars;
        this.changes = changes;
    }

    // Run after the application read transaction. Both lookups share the company screen's caches.
    public Evidence resolve(long companyId, List<String> receipts) {
        var selected = new LinkedHashSet<>(receipts);
        var verified = new HashMap<String, Disclosure>();
        var years = selected.stream().map(id -> Integer.parseInt(id.substring(0, 4))).distinct().sorted(
                java.util.Comparator.reverseOrder()).toList();
        for (int year : years) {
            try {
                for (var filing : calendars.calendar(companyId, year, true).disclosures()) {
                    if (selected.contains(filing.rceptNo())) verified.putIfAbsent(filing.rceptNo(), filing);
                }
            } catch (ResponseStatusException unavailable) {
                // An unavailable year cannot turn a member's title or notes into company evidence.
            }
        }
        var filings = new ArrayList<Filing>();
        var facts = new ArrayList<String>();
        var periods = new LinkedHashSet<Integer>();
        for (String id : selected) {
            var filing = verified.get(id);
            if (filing == null) continue;
            filings.add(new Filing(id, filing.title(), filing.publishedOn().toString(), filing.sourceUrl()));
            facts.add("[공시 접수] " + id + " · " + filing.publishedOn() + " · " + filing.title());
            if (DartReportClient.subtype(filing.title()) != null) periods.add(filing.publishedOn().getYear());
        }

        var topics = new LinkedHashSet<String>();
        var differences = new LinkedHashSet<String>();
        for (int year : years) {
            if (!periods.contains(year)) continue;
            try {
                var reports = changes.changes(companyId, year);
                if (matches(verified, reports.current())) {
                    for (var interest : reports.interests()) {
                        if (topics.size() >= 5) break;
                        topics.add("[보고서 발췌] " + reports.current().rceptNo() + " · " + label(interest.topic())
                                + " · " + label(interest.section()) + " · " + excerpt(interest.quote()));
                    }
                }
                appendPair(differences, verified, reports.previous(), reports.current(), reports.highlights(), reports.issues());
                var wider = reports.wider();
                if (wider != null)
                    appendPair(differences, verified, wider.previous(), wider.current(), wider.highlights(), wider.issues());
                var earlier = reports.earlier();
                if (earlier != null)
                    appendPair(differences, verified, earlier.previous(), earlier.current(), earlier.highlights(), List.of());
            } catch (ResponseStatusException unavailable) {
                // The verified filing list is still usable when a comparison is unavailable.
            }
        }
        facts.addAll(topics);
        return new Evidence(List.copyOf(filings), facts.isEmpty() ? null : String.join("\n", facts),
                differences.isEmpty() ? null : String.join("\n", differences), selected.size() - filings.size());
    }

    private static boolean matches(Map<String, Disclosure> verified, Disclosure row) {
        return row != null && row.equals(verified.get(row.rceptNo()));
    }

    private static void appendPair(Set<String> text, Map<String, Disclosure> verified, Disclosure previous,
                                   Disclosure current, List<Highlight> highlights, List<Change> numbers) {
        if (!matches(verified, previous) || !matches(verified, current)) return;
        String pair = previous.rceptNo() + " → " + current.rceptNo() + " · ";
        for (var h : highlights) {
            if (text.size() >= 5) return;
            text.add(pair + h.kind() + " · " + h.topic() + " · " + h.section() + " · " + h.description()
                    + "\n이전 발췌: " + excerpt(h.previousQuote()) + "\n현재 발췌: " + excerpt(h.currentQuote()));
        }
        for (var change : numbers) {
            if (text.size() >= 5) return;
            text.add(pair + change.topic() + " · " + change.description() + "\n이전 발췌: "
                    + excerpt(change.previousQuote()) + "\n현재 발췌: " + excerpt(change.currentQuote()));
        }
    }

    // Only the first three spaced dots separate fields. Keep the quoted body verbatim.
    private static String label(String value) {
        return value == null ? "" : value.replaceAll("\\s*·\\s*", "·").replaceAll("\\R", " ").strip();
    }

    private static String excerpt(String text) {
        if (text == null || text.isBlank()) return "(해당 절의 인용 없음)";
        return text.codePointCount(0, text.length()) <= 350 ? text : text.substring(0, text.offsetByCodePoints(0, 350)) + "…";
    }
}
