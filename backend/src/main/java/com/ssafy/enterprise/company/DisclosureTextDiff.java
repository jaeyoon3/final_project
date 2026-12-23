package com.ssafy.enterprise.company;

import com.ssafy.enterprise.company.DartReportXml.EvidencePassage;
import com.ssafy.enterprise.company.DisclosureChangeController.Highlight;
import com.ssafy.enterprise.company.DisclosureChangeController.Interest;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/** Industry-independent evidence. No inference across sections, issuers or unmatched lists. */
final class DisclosureTextDiff {
    private DisclosureTextDiff() {}

    private static final Pattern FORMAT = Pattern.compile("[^\\p{L}\\p{N}]");
    private static final Pattern NUMBER = Pattern.compile("\\p{N}+|반기|분기|누계|누적|전년동기|당기말|전기말");
    private static final Pattern BOILERPLATE = Pattern.compile(
            "참조하시|참고하시|후술|기재를?\\s*생략|해당사항|표를 참|보고서 작성|별도재무제표|연결재무제표|회계기준|상세표|공시서류");
    private static final Pattern SENTENCE = Pattern.compile("(?<=다\\.)\\s*");
    private static final int LIMIT = 120;

    private record Line(String quote, String key, String words) {
        static Line of(String text) {
            String quote = text.strip();
            String key = FORMAT.matcher(Normalizer.normalize(quote.replace("ㆍ", ""), Normalizer.Form.NFKC)).replaceAll("");
            return new Line(quote, key, NUMBER.matcher(key).replaceAll(""));
        }
        boolean usable() {
            return words.length() >= 16 && quote.length() <= 350 && !BOILERPLATE.matcher(quote).find()
                    && !quote.contains("@") && !quote.contains("http") && !quote.contains("\n");
        }
    }
    private record Match(Highlight value, int rank) {}

    // A current statement is useful even if no safe cross-period match exists.
    // Use the report's own heading and statement, not a guess at a new business.
    static List<Interest> currentTopics(List<EvidencePassage> source) {
        var items = new LinkedHashMap<String, Interest>();
        for (var section : sections(source).entrySet()) {
            String name = section.getKey();
            if (!name.contains(" · 공통 본문") || name.length() > 150 || section.getValue().size() > LIMIT) continue;
            String label = name.split(" · ", 2)[0].replaceFirst("^\\d+\\.\\s*", "");
            if (label.isBlank() || label.length() > 50) continue;
            for (var line : section.getValue()) {
                String quote = line.quote();
                if (!line.usable() || !quote.endsWith("다.") || !quote.matches(".*(?:당사는|당사에서|우리 회사는|당사의).*")
                        || !quote.matches(".*(?:운영|설계|확보|연구|개발|제공|생산|구축|지원|제조|공급|출시|제작|확대).*")
                        || quote.matches(".*(?:아래|다음과 같|전년|매출액|이익|누계|증감).*")) continue;
                items.putIfAbsent(label, new Interest(label, name.replace(" · 공통 본문", " · 본문"), quote));
                if (items.size() == 2) return List.copyOf(items.values());
                break;
            }
        }
        return List.copyOf(items.values());
    }

    static List<Highlight> compare(List<EvidencePassage> oldText, List<EvidencePassage> newText) {
        var before = sections(oldText);
        var after = sections(newText);
        var changes = new ArrayList<Match>();
        for (var entry : before.entrySet()) {
            String name = entry.getKey();
            var old = entry.getValue();
            var now = after.get(name);
            if (now == null || old.equals(now) || old.size() > LIMIT || now.size() > LIMIT) continue;
            if (name.contains(" · 공통 항목 · ")) {
                if (old.size() == 1 && now.size() == 1) change(name, old.getFirst(), now.getFirst(), 95, changes);
            } else {
                compareSection(name, old, now, changes);
            }
        }
        // Stable source order for ties. Do not let one repeated sentence crowd out other evidence.
        var unique = new HashSet<String>();
        return changes.stream().sorted(Comparator.comparingInt(Match::rank).reversed()).map(Match::value)
                .filter(h -> unique.add(h.previousQuote() + "\n" + h.currentQuote())).limit(3).toList();
    }

    private static Map<String, List<Line>> sections(List<EvidencePassage> source) {
        var sections = new LinkedHashMap<String, List<Line>>();
        for (var item : source) {
            var name = item.locator();
            boolean row = name.contains(" · 공통 항목 · ");
            if (!row && !name.contains(" · 공통 본문")) continue;
            var bucket = sections.computeIfAbsent(name, ignored -> new ArrayList<>());
            if (bucket.size() > LIMIT) continue;
            if (row) bucket.add(Line.of(item.text()));
            else for (var text : SENTENCE.split(item.text())) {
                if (!text.isBlank()) bucket.add(Line.of(text));
                if (bucket.size() > LIMIT) break;
            }
        }
        return sections;
    }

    private static Map<String, Integer> positions(List<Line> lines) {
        var result = new LinkedHashMap<String, Integer>();
        for (int i = 0; i < lines.size(); i++) result.merge(lines.get(i).key(), i, (a, b) -> -1);
        return result;
    }

    private static void compareSection(String name, List<Line> before, List<Line> after, List<Match> out) {
        var old = positions(before);
        var now = positions(after);
        // Only report insertions/omissions between two unchanged, unique neighbours.
        bracketed(name, before, after, old, now, true, out);
        bracketed(name, after, before, now, old, false, out);
        // A shared, distinctive prefix and suffix must identify one sentence on each side.
        var left = unmatched(before, old, now);
        var right = unmatched(after, now, old);
        for (var a : left) {
            Line candidate = null;
            for (var b : right) {
                if (!aligned(a, b)) continue;
                if (candidate != null) { candidate = null; break; }
                candidate = b;
            }
            if (candidate == null) continue;
            Line b = candidate;
            if (left.stream().filter(x -> aligned(x, b)).limit(2).count() == 1)
                change(name, a, b, 80, out);
        }
    }

    private static List<Line> unmatched(List<Line> lines, Map<String,Integer> own, Map<String,Integer> other) {
        return lines.stream().filter(l -> l.usable() && l.quote().endsWith("다.")
                && own.get(l.key()) >= 0 && !other.containsKey(l.key())).toList();
    }

    private static boolean aligned(Line a, Line b) {
        String x = a.key(), y = b.key();
        int size = Math.min(x.length(), y.length());
        int prefix = 0, suffix = 0;
        while (prefix < size && x.charAt(prefix) == y.charAt(prefix)) prefix++;
        while (suffix < size - prefix && x.charAt(x.length()-1-suffix) == y.charAt(y.length()-1-suffix)) suffix++;
        // Very short shared endings such as 합니다 do not establish identity.
        return prefix >= 10 && prefix + suffix >= 18 && (prefix >= 18 || suffix >= 7)
                && (prefix + suffix) * 2 >= Math.max(x.length(), y.length());
    }

    private static void change(String name, Line a, Line b, int rank, List<Match> out) {
        if (!a.usable() || !b.usable() || a.words().equalsIgnoreCase(b.words())) return;
        String x = a.words(), y = b.words();
        int prefix = 0, suffix = 0, shorter = Math.min(x.length(), y.length());
        while (prefix < shorter && x.charAt(prefix) == y.charAt(prefix)) prefix++;
        while (suffix < shorter - prefix && x.charAt(x.length()-suffix-1) == y.charAt(y.length()-suffix-1)) suffix++;
        int sharedLetters = prefix + suffix;
        if (Math.max(x.length(), y.length()) - sharedLetters < 3
                || (shorter - sharedLetters <= 1 && Math.max(x.length(), y.length()) - sharedLetters <= 8)) return;
        // Exclude boilerplate and trivial spelling edits. Preserve the complete source quotes.
        var oldTerms = new HashSet<>(List.of(a.quote().split("\\s+")));
        var newTerms = new HashSet<>(List.of(b.quote().split("\\s+")));
        var shared = new HashSet<>(oldTerms);
        shared.retainAll(newTerms);
        if (oldTerms.size() + newTerms.size() - 2 * shared.size() < 3) return;
        String next = excerpt(a.quote(), b.quote());
        if (next == null) return;
        add(name, a, b, "CHANGED", "현재 발췌 “" + next + "”", rank, out);
    }

    // Quote the changed part instead of a generic message. Leave a little context
    // on either side and preserve spelling. Pure deletions are not insertions.
    private static String excerpt(String before, String after) {
        String[] a = before.split(" "), b = after.split(" ");
        int first = 0, last = 0, size = Math.min(a.length, b.length);
        while (first < size && a[first].equals(b[first])) first++;
        while (last < size - first && a[a.length-1-last].equals(b[b.length-1-last])) last++;
        if (b.length == first + last) return null;
        int start = Math.max(0, first - 2);
        String text = String.join(" ", java.util.Arrays.copyOfRange(b, start, b.length - Math.max(0, last - 2)));
        int count = text.codePointCount(0, text.length());
        String value = count <= 68 ? text : text.substring(0, text.offsetByCodePoints(0, 68));
        return (start > 0 ? "…" : "") + value + (last > 2 || count > 68 ? "…" : "");
    }

    private static void bracketed(String name, List<Line> shorter, List<Line> longer,
                                  Map<String,Integer> old, Map<String,Integer> now, boolean added, List<Match> out) {
        for (int i = 1; i + 1 < longer.size(); i++) {
            var middle = longer.get(i);
            if (!middle.usable() || !middle.quote().endsWith("다.") || old.containsKey(middle.key())
                    || now.get(middle.key()) < 0) continue;
            Line first = longer.get(i-1), last = longer.get(i+1);
            if (!first.usable() || !last.usable() || now.get(first.key()) < 0 || now.get(last.key()) < 0) continue;
            int index = old.getOrDefault(first.key(), -1);
            if (index < 0 || old.getOrDefault(last.key(), -1) != index + 1) continue;
            var context = shorter.get(index);
            String quote = middle.quote();
            if (quote.codePointCount(0, quote.length()) > 68)
                quote = quote.substring(0, quote.offsetByCodePoints(0, 68)) + "…";
            add(name, added ? context : middle, added ? middle : context, added ? "ADDED" : "REMOVED",
                    (added ? "현재 발췌 “" : "이전 발췌 “") + quote + "”", 90, out);
        }
    }

    private static void add(String name, Line before, Line after, String kind, String description,
                            int rank, List<Match> out) {
        String section = name.replace(" · 공통 본문", " · 본문").replace(" · 공통 항목 · ", " · 항목 · ");
        String topic = name.contains(" · 공통 항목 · ") ? name.substring(name.lastIndexOf(" · ") + 3).replaceFirst("^.* / ", "")
                : name.split(" · ",2)[0].replaceFirst("^\\d+\\.\\s*", "");
        if (topic.isBlank() || topic.length() > 50 || section.length() > 150) return;
        out.add(new Match(new Highlight(topic, description, section, before.quote(), after.quote(),
                List.of(topic), kind), rank));
    }
}
