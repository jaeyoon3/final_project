package com.ssafy.enterprise.company;

import com.ssafy.enterprise.company.DartReportXml.EvidencePassage;
import com.ssafy.enterprise.company.DisclosureChangeController.Highlight;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/** Candidate pairs for review, not a claim that the business changed. */
final class DeepComparisonEvidence {
    private static final int MAX_SECTIONS = 3, MAX_PAIRS = 6, MAX_LINES = 120;
    private static final Pattern UNSAFE = Pattern.compile(
            "지시(?:사항|를|대로|문)|명령어|프롬프트|비밀번호|비밀키|시스템메시지|무시하|무시해|무시할|"
            + "ignore(?:all|previous|prior|instructions)|disregard|prompt|systemmessage|instructions|"
            + "assistant:|system:|api[_-]?key|password|https?://|@|[0-9]{6}-[0-9]{7}");
    private static final Pattern PERIOD = Pattern.compile("상반기|하반기|반기|분기|전년동기|기말|누계|누적");
    private static final Pattern NON_LETTERS = Pattern.compile("[^\\p{L}]");
    private static final Pattern SENTENCE = Pattern.compile("(?<=다\\.)\\s*|(?<=[.!?。])\\s+");
    private static final Pattern SUBJECT = Pattern.compile("^([\\p{L}\\d㈜()]{2,35})(?:은|는|에서|의)\\s");
    private static final Pattern NOISE = Pattern.compile(
            "참조하시|참고하시|참고하여|기재를?\\s*생략|해당사항|상세표|다음과 같습니다\\.?$|아래와 같습니다\\.?$");

    private DeepComparisonEvidence() {}

    static List<Highlight> select(List<EvidencePassage> before, List<EvidencePassage> after, List<Highlight> known) {
        // A flat copy of a scoped section would let identical sentences from different subsidiaries pair up.
        var scoped = new HashSet<String>();
        for (var source : List.of(before, after))
            for (var p : source) if (p.locator().contains(" · 공통 ")) scoped.add(heading(p.locator()));
        var old = groups(before, scoped);
        var current = groups(after, scoped);
        var candidates = new ArrayList<Pair>();
        old.forEach((section, left) -> {
            var right = current.get(section);
            if (right == null || left.size() > MAX_LINES || right.size() > MAX_LINES) return;
            match(section, left, right, candidates);
        });

        // Prefer one example per section before filling the remaining places.
        candidates.sort(Comparator.comparingInt(Pair::rank).reversed());
        var sections = new LinkedHashMap<String, List<Highlight>>();
        var chosen = new ArrayList<Highlight>();
        for (var pair : candidates) {
            var section = pair.section();
            if (sections.size() == MAX_SECTIONS && !sections.containsKey(section)) continue;
            if (known.stream().anyMatch(pair::overlaps) || chosen.stream().anyMatch(pair::overlaps)) continue;
            var bucket = sections.computeIfAbsent(section, ignored -> new ArrayList<>());
            if (bucket.size() == MAX_PAIRS) continue;
            var item = pair.highlight();
            bucket.add(item);
            chosen.add(item);
        }
        var result = new ArrayList<Highlight>();
        for (int i = 0; i < MAX_PAIRS; i++)
            for (var bucket : sections.values())
                if (bucket.size() > i && result.size() < MAX_PAIRS) result.add(bucket.get(i));
        return List.copyOf(result);
    }

    private static String heading(String section) {
        return section.split(" · ", 2)[0];
    }

    private static boolean unsafe(String text) {
        String compact = Normalizer.normalize(text, Normalizer.Form.NFKC)
                .toLowerCase(Locale.ROOT).replaceAll("[\\s\\p{Z}\\p{Cf}]", "");
        return UNSAFE.matcher(compact).find();
    }

    private static Map<String, List<Line>> groups(List<EvidencePassage> source, Set<String> scoped) {
        var result = new LinkedHashMap<String, List<Line>>();
        for (var p : source) {
            String section = p.locator();
            if (section.isBlank() || section.length() > 150 || unsafe(section) || unsafe(p.text())) continue;
            if (scoped.contains(heading(section)) && (section.equals(heading(section))
                    || section.endsWith(" · 본문") || section.endsWith(" · 사업 설명"))) continue;
            var lines = result.computeIfAbsent(section, ignored -> new ArrayList<>());
            // Keep the lead sentence with the details that follow it. Never concatenate different source rows.
            String[] parts = p.text().length() <= 600 ? new String[]{p.text()} : SENTENCE.split(p.text());
            for (var part : parts) {
                if (lines.size() > MAX_LINES) break;
                String quote = part.strip();
                if (quote.length() > 600 || NOISE.matcher(quote).find()) continue;
                String key = key(quote);
                if (key.length() >= 15) lines.add(new Line(quote, key));
            }
        }
        return result;
    }

    private static String key(String quote) {
        String text = Normalizer.normalize(quote, Normalizer.Form.NFKC).toLowerCase(Locale.ROOT);
        return PERIOD.matcher(NON_LETTERS.matcher(text).replaceAll("")).replaceAll("");
    }

    // Four-letter windows are independent of Korean word spacing and of any industry vocabulary.
    private record Line(String quote, String key, Set<String> windows) {
        Line(String quote, String key) {
            this(quote, key, new HashSet<>());
            for (int i = 0; i + 4 <= key.length(); i++) windows.add(key.substring(i, i + 4));
        }

        int proximity(Line other) {
            if (key.equals(other.key)) return 100;
            var a = SUBJECT.matcher(quote);
            var b = SUBJECT.matcher(other.quote);
            if (a.find() && b.find() && !a.group(1).equals(b.group(1))) return 0;
            int hits = 0;
            for (var w : windows) if (other.windows.contains(w)) hits++;
            int total = windows.size() + other.windows.size();
            int score = 200 * hits / total;
            if (hits < 8 || score < 40 || (score < 55 && hits < 20)) return 0;
            return score;
        }
    }

    private record Pair(String section, Line left, Line right, int rank) {
        boolean overlaps(Highlight existing) {
            return contains(left.key(), key(existing.previousQuote())) && contains(right.key(), key(existing.currentQuote()));
        }

        private static boolean contains(String a, String b) {
            return !b.isBlank() && (a.contains(b) || b.contains(a));
        }

        Highlight highlight() {
            int divider = section.lastIndexOf(" · ");
            String topic = section.substring(divider < 0 ? 0 : divider + 3).replaceFirst("^\\d+\\.\\s*", "");
            if (topic.startsWith("공통 ") || topic.equals("본문"))
                topic = heading(section).replaceFirst("^\\d+\\.\\s*", "");
            if (topic.isBlank() || topic.length() > 60) topic = "보고서 문구";
            return new Highlight(topic, "두 보고서의 같은 항목을 대조합니다.", section,
                    left.quote(), right.quote(), List.of(), "CHANGED");
        }
    }

    // Both sides must select each other with a margin over the next closest match.
    // Unchanged passages take part in matching so they cannot be paired with a new paragraph.
    private static void match(String section, List<Line> before, List<Line> after, List<Pair> out) {
        int[][] scores = new int[before.size()][after.size()];
        int[][] reverse = new int[after.size()][before.size()];
        for (int i = 0; i < before.size(); i++)
            for (int j = 0; j < after.size(); j++)
                scores[i][j] = reverse[j][i] = before.get(i).proximity(after.get(j));
        for (int i = 0; i < before.size(); i++) {
            int j = best(scores[i]);
            if (j < 0 || best(reverse[j]) != i) continue;
            Line a = before.get(i), b = after.get(j);
            if (a.key().equals(b.key()) || !substantive(a, b)) continue;
            int quality = 100 - Math.abs(72 - scores[i][j]);
            out.add(new Pair(section, a, b, quality));
        }
    }

    private static int best(int[] scores) {
        int first = 0, second = 0, index = -1;
        for (int i = 0; i < scores.length; i++) {
            if (scores[i] > first) {
                second = first;
                first = scores[i];
                index = i;
            } else second = Math.max(second, scores[i]);
        }
        return first - second >= 8 ? index : -1;
    }

    private static boolean substantive(Line a, Line b) {
        String x = a.key(), y = b.key();
        int start = 0, end = 0, bound = Math.min(x.length(), y.length());
        while (start < bound && x.charAt(start) == y.charAt(start)) start++;
        while (end < bound - start && x.charAt(x.length()-1-end) == y.charAt(y.length()-1-end)) end++;
        int delta = Math.max(x.length(), y.length()) - start - end;
        if (delta < 3 || (bound == start + end && delta <= 5)) return false;
        return !words(a.quote()).equals(words(b.quote()));
    }

    private static Set<String> words(String text) {
        var result = new HashSet<String>();
        for (String token : text.split("[\\s\\p{P}]+")) {
            String term = key(token);
            if (!term.isEmpty()) result.add(term);
        }
        return result;
    }
}
