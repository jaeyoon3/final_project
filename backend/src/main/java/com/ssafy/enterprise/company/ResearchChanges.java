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
    private static final List<String> TERMS = List.of("NPU", "DPU", "XPU", "AI 가속기", "GPUaaS",
            "Agentic AI", "AI 에이전트", "Programmable Money", "스마트 컨트랙트", "테스트 자동화",
            "데이터 플랫폼", "멀티모달", "오케스트레이션", "자율주행", "로봇", "클라우드");

    private ResearchChanges() {}

    static void compare(String section, List<String> previous, List<String> current, List<Highlight> out) {
        if (previous.size() != 1 || current.size() != 1) return;
        String before = previous.getFirst(), after = current.getFirst();
        String topic = section.substring(section.lastIndexOf(" · ") + 3);
        if (key(before).equals(key(after))) return;
        if (section.contains(" · 연구 주제 · ")) {
            if (before.length() > 350 || after.length() > 350 || !ACTIVITY.matcher(after).find()) return;
            var added = TERMS.stream().filter(t -> !has(before, t) && has(after, t)).toList();
            var removed = TERMS.stream().filter(t -> has(before, t) && !has(after, t) && !has(topic, t)).toList();
            if (added.isEmpty() && removed.isEmpty()) return;
            boolean gpu = has(before, "GPUaaS") && has(after, "GPUaaS");
            var tags = gpu ? List.of("GPUaaS", "클라우드", "인프라", "백엔드") : List.of(topic, "연구개발");
            var diff = new ArrayList<String>();
            if (!added.isEmpty()) diff.add("새 표현  " + String.join(", ", added));
            if (!removed.isEmpty()) diff.add("빠진 표현  " + String.join(", ", removed));
            String description = String.join(" / ", diff);
            if (gpu && added.containsAll(List.of("NPU", "DPU")) && after.contains("단일 플랫폼") && after.contains("통합 제공"))
                description = "GPU·NPU·DPU를 단일 플랫폼에서 통합 제공한다는 설명이 추가됐습니다.";
            out.add(new Highlight(topic + (gpu ? " · GPUaaS" : ""), description,
                    section, before, after, tags, "CHANGED"));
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
            if (text.length() < 8 || !ACTIVITY.matcher(text).find()) continue;
            // Do not label an expanded or abbreviated version of one row as a new activity.
            if (other.keySet().stream().anyMatch(k -> k.contains(entry.getKey()) || entry.getKey().contains(k))) continue;
            var tags = new ArrayList<>(List.of(topic, "연구개발"));
            if (text.contains("플랫폼") || text.contains("데이터") || text.contains("서비스"))
                tags.addAll(List.of("플랫폼", "백엔드"));
            if (text.contains("보안")) tags.add("보안");
            out.add(new Highlight(topic + " 연구 활동", text, section, added ? context : text,
                    added ? text : context, List.copyOf(tags), added ? "ADDED" : "REMOVED"));
            if (++kept == 4) break;
        }
    }

    private static Map<String,String> items(String cell) {
        var result = new LinkedHashMap<String,String>();
        if (!cell.startsWith("- ")) return result;
        for (String raw : BULLET.split(cell.substring(2), -1)) {
            String text = raw.strip();
            String key = key(text);
            if (key.isEmpty() || text.length() > 350 || result.put(key, text) != null) return Map.of();
        }
        return result;
    }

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
        return List.copyOf(selected.values());
    }

    private static boolean has(String value, String term) {
        return key(value).contains(key(term));
    }

    private static String key(String text) {
        return FORMATTING.matcher(text).replaceAll("").toLowerCase(Locale.ROOT);
    }
}
