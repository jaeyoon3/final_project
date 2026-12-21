package com.ssafy.enterprise.application;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import com.ssafy.enterprise.guide.ai.GuideGenerationException;
import io.swagger.v3.oas.annotations.media.Schema;

/** A member's selected references and interests, never a source of verified company facts. */
public record PreparationContext(List<Disclosure> disclosures, List<String> keywords, List<String> recentIssues) {
    static final PreparationContext EMPTY = new PreparationContext(List.of(), List.of(), List.of());

    public record Disclosure(@Schema(pattern = "^[0-9]{14}$") String rceptNo,
                             @Schema(maxLength = 300) String title,
                             @Schema(format = "date") String publishedOn) {}

    public PreparationContext {
        var byReceipt = new LinkedHashMap<String, Disclosure>();
        if (disclosures != null) {
            if (disclosures.size() > 20) throw invalid();
            for (var row : disclosures) {
                if (row == null || row.rceptNo() == null || !row.rceptNo().matches("[0-9]{14}")
                        || row.publishedOn() == null || !row.publishedOn().matches("[0-9]{4}-[0-9]{2}-[0-9]{2}"))
                    throw invalid();
                try { LocalDate.parse(row.publishedOn()); }
                catch (DateTimeParseException ex) { throw invalid(); }
                var clean = new Disclosure(row.rceptNo(), clean(row.title(), 300), row.publishedOn());
                var previous = byReceipt.putIfAbsent(row.rceptNo(), clean);
                if (previous != null && !previous.equals(clean)) throw invalid();
            }
        }
        disclosures = List.copyOf(byReceipt.values());
        keywords = unique(keywords, 12, 50);
        recentIssues = unique(recentIssues, 6, 450);
    }

    private static List<String> unique(List<String> values, int max, int length) {
        if (values == null) return List.of();
        if (values.size() > max) throw invalid();
        var distinct = new LinkedHashMap<String, String>();
        for (String raw : values) {
            String value = clean(raw, length);
            distinct.putIfAbsent(value.toLowerCase(Locale.ROOT), value);
        }
        return List.copyOf(distinct.values());
    }

    private static String clean(String text, int max) {
        if (text == null || text.isBlank()) throw invalid();
        String value = text.strip();
        if (value.length() > max || value.chars().anyMatch(c -> Character.isISOControl(c) && !Character.isWhitespace(c)))
            throw invalid();
        return value;
    }

    private static GuideGenerationException invalid() {
        return new GuideGenerationException("ERR_INVALID_INPUT", "Invalid disclosure, keyword or recent issue.");
    }
}
