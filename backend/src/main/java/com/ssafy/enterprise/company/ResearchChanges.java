package com.ssafy.enterprise.company;

import com.ssafy.enterprise.company.DisclosureChangeController.Highlight;
import com.ssafy.enterprise.company.DisclosureChangeController.Interest;
import com.ssafy.enterprise.company.DartReportXml.EvidencePassage;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/** Compare only uniquely identified research topics and complete activity rows from the same section. */
final class ResearchChanges {
    private static final Pattern FORMATTING = Pattern.compile("[\\s\\p{P}\\p{Z}·ㆍ]+");
    private static final Pattern ACTIVITY = Pattern.compile("개발|기술|연구|구축|서비스|플랫폼|자동화|모델|운영|확보");
    private static final Pattern BULLET = Pattern.compile("\\s+-\\s+");
    private static final Pattern PERIOD = Pattern.compile(
            "(?:19|20)\\d{2}(?:[./-]\\d{1,2}){1,2}|\\d+\\s*(?:년(?:도)?|월|일|분기|반기)|[상하]반기|\\d+[Qq]|[Qq]\\d+");
    private static final Pattern WORD = Pattern.compile("[\\p{L}\\p{N}]+");
    // This vocabulary labels a current statement only. Diffs use the reports' own words.
    private static final List<String> TERMS = List.of("NPU", "DPU", "XPU", "AI 가속기", "GPUaaS",
            "Agentic AI", "AI 에이전트", "Programmable Money", "스마트 컨트랙트", "테스트 자동화",
            "데이터 플랫폼", "멀티모달", "오케스트레이션", "자율주행", "로봇", "클라우드");

    private ResearchChanges() {}

    static void compare(String section, List<String> previous, List<String> current, List<Highlight> out) {
        if (previous.size() != 1 || current.size() != 1) return;
        String before = previous.getFirst(), after = current.getFirst();
        String topic = section.substring(section.lastIndexOf(" · ") + 3);
        if (rowKey(before).equals(rowKey(after))) return;
        if (section.contains(" · 연구 주제 · ")) {
            if (before.length() > 350 || after.length() > 350) return;
            var oldWords = words(before);
            var newWords = words(after);
            if (oldWords.isEmpty() || newWords.isEmpty()) return;
            String added = changedPhrase(after, newWords, oldWords);
            String removed = changedPhrase(before, oldWords, newWords);
            if (added.isEmpty() && removed.isEmpty()) return;
            var tags = new ArrayList<>(List.of(topic, "연구개발"));
            newWords.forEach((k, word) -> {
                if (oldWords.containsKey(k) && word.matches("[A-Za-z][A-Za-z0-9]+") && tags.size() < 6)
                    tags.add(word);
            });
            var diff = new ArrayList<String>();
            if (!added.isEmpty()) diff.add("새 표현  " + added);
            if (!removed.isEmpty()) diff.add("빠진 표현  " + removed);
            out.add(new Highlight(topic, String.join(" / ", diff),
                    section, before, after, List.copyOf(tags), "CHANGED"));
            return;
        }

        var a = items(before);
        var b = items(after);
        var shared = a.keySet().stream().filter(b::containsKey).toList();
        if (shared.size() < 2) return;
        // A shared item provides context, not a previous version of the new activity.
        differences(section, topic, a, b, shared, true, out);
        differences(section, topic, b, a, shared, false, out);
    }

    private static void differences(String section, String topic, Map<String,String> other,
                                    Map<String,String> source, List<String> shared, boolean added, List<Highlight> out) {
        String context = other.get(shared.getFirst());
        int kept = 0;
        for (var entry : source.entrySet()) {
            if (shared.contains(entry.getKey())) {
                context = other.get(entry.getKey());
                continue;
            }
            String text = entry.getValue();
            var terms = words(text).keySet();
            if (text.length() < 8 || terms.size() < 2) continue;
            // Do not label an expanded or abbreviated version of one row as a new activity.
            if (other.keySet().stream().anyMatch(k -> k.contains(entry.getKey()) || entry.getKey().contains(k))) continue;
            if (other.values().stream().anyMatch(row -> words(row).keySet().equals(terms))) continue;
            out.add(new Highlight(topic + " 연구 활동", text, section, added ? context : text,
                    added ? text : context, List.of(topic, "연구개발"), added ? "ADDED" : "REMOVED"));
            if (++kept == 4) break;
        }
    }

    private static Map<String,String> items(String cell) {
        var result = new LinkedHashMap<String,String>();
        if (!cell.startsWith("- ")) return result;
        for (String raw : BULLET.split(cell.substring(2), -1)) {
            String text = raw.strip();
            String key = rowKey(text);
            if (key.isEmpty() || text.length() > 350 || result.put(key, text) != null) return Map.of();
        }
        return result;
    }

    private static String rowKey(String text) {
        return key(PERIOD.matcher(text).replaceAll(""));
    }

    private static Map<String, String> words(String text) {
        var result = new LinkedHashMap<String, String>();
        var matcher = WORD.matcher(PERIOD.matcher(text).replaceAll(" "));
        while (matcher.find()) {
            String word = matcher.group();
            if (word.length() < 2 || word.length() > 35 || !Character.isLetter(word.codePointAt(0))) continue;
            result.putIfAbsent(word.toLowerCase(Locale.ROOT), word);
        }
        return result;
    }

    // Prefer the first multi-word span. Keep the original separators and never concatenate
    // unrelated words across a date, sentence break or a shared expression.
    private static String changedPhrase(String text, Map<String, String> source, Map<String, String> other) {
        var matcher = WORD.matcher(text);
        String first = "";
        int start = -1, end = 0, count = 0;
        while (matcher.find()) {
            String word = matcher.group().toLowerCase(Locale.ROOT);
            boolean changed = source.containsKey(word) && !other.containsKey(word);
            if (!changed || (start >= 0 && !text.substring(end, matcher.start()).matches("[\\s,·/-]+"))) {
                if (count >= 2) break;
                start = -1;
                count = 0;
                if (!changed) continue;
            }
            if (first.isEmpty()) first = matcher.group();
            if (start < 0) start = matcher.start();
            end = matcher.end();
            if (++count == 4) break;
        }
        return count >= 2 ? text.substring(start, end) : first;
    }

    private static final List<String> BUSINESS_TERMS = List.of(
            "AI 기반 불완전판매 모니터링", "이상거래 탐지", "자금세탁 방지 시스템",
            "임베디드 금융", "모바일 뱅킹", "디지털 금융", "마이데이터", "오픈뱅킹", "비대면", "전자금융", "대표앱",
            "디지털 전환", "생성형 AI", "스마트팩토리", "스마트물류", "스마트시티", "정보보호", "반도체", "배터리");
    private static final Pattern BUSINESS_ACTIVITY = Pattern.compile("사업|서비스|플랫폼|기술|개발|생산|제조|제공|도입|판매|구축|운영|전환|지원");
    private static final Pattern REPRESENTATIVE_APP = Pattern.compile("대표\\s*앱\\s+([A-Za-z가-힣0-9]{2,24})(?:을|를)\\s");

    // These are current statements, not inferred launches, priorities or changes.
    static List<Interest> interests(List<EvidencePassage> passages) {
        var selected = new LinkedHashMap<String, Interest>();
        for (var item : passages) {
            String locator = item.locator();
            if (!locator.contains(" · 연구 주제 · ")) continue;
            String topic = locator.substring(locator.lastIndexOf(" · ") + 3);
            if (item.text().length() <= 350 && ACTIVITY.matcher(item.text()).find())
                selected.putIfAbsent(topic, new Interest(topic, locator, item.text()));
            if (selected.size() == 3) return List.copyOf(selected.values());
        }
        for (var item : passages) {
            if (!item.locator().endsWith(" · 본문") && !item.locator().contains("기타 참고사항")) continue;
            for (String sentence : DisclosureHighlights.sentences(List.of(item.text()))) {
                if (!ACTIVITY.matcher(sentence).find() || sentence.length() < 18) continue;
                var term = TERMS.stream().filter(t -> has(sentence, t)).findFirst();
                if (term.isPresent() && selected.values().stream().noneMatch(i -> i.quote().equals(sentence)))
                    selected.putIfAbsent(term.get(), new Interest(term.get(), item.locator(), sentence));
                if (selected.size() == 3) return List.copyOf(selected.values());
            }
        }
        // Fall back to the company's own descriptions. Do not infer a trend from a single report.
        // Prefer the product description over generic subsidiary lists in the business overview.
        for (String suffix : List.of(" · 사업 설명", " · 본문")) {
            addBusinessTopics(passages, suffix, selected);
            if (selected.size() == 3) return List.copyOf(selected.values());
        }
        for (var item : passages) {
            if (!item.locator().contains(" · 서비스 · ") || !BUSINESS_ACTIVITY.matcher(item.text()).find()
                    || item.text().contains("자주 묻는 질문")) continue;
            String label = item.locator().substring(item.locator().lastIndexOf(" · ") + 3);
            if (ServiceDisclosures.relevant(label))
                selected.putIfAbsent(label, new Interest(label, item.locator(), item.text()));
            if (selected.size() == 3) break;
        }
        if (selected.isEmpty()) return DisclosureTextDiff.currentTopics(passages);
        return List.copyOf(selected.values());
    }

    private static void addBusinessTopics(List<EvidencePassage> passages, String suffix, Map<String, Interest> selected) {
        for (var item : passages) {
            if (!item.locator().endsWith(suffix)) continue;
            for (String sentence : DisclosureHighlights.split(List.of(item.text()))) {
                if (sentence.length() < 18 || sentence.length() > 350 || !BUSINESS_ACTIVITY.matcher(sentence).find()
                        || selected.values().stream().anyMatch(i -> i.quote().equals(sentence))) continue;
                var app = REPRESENTATIVE_APP.matcher(sentence);
                String topic = app.find() ? app.group(1) : BUSINESS_TERMS.stream()
                        .filter(t -> has(sentence, t)).findFirst().orElse(null);
                if (topic != null) selected.putIfAbsent(topic, new Interest(topic, item.locator(), sentence));
                if (selected.size() == 3) return;
            }
        }
    }

    private static boolean has(String value, String term) {
        return key(value).contains(key(term));
    }

    private static String key(String text) {
        return FORMATTING.matcher(text).replaceAll("").toLowerCase(Locale.ROOT);
    }
}
