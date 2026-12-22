package com.ssafy.enterprise.company;

import com.ssafy.enterprise.company.DartReportXml.EvidencePassage;
import com.ssafy.enterprise.company.DisclosureChangeController.Highlight;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import java.util.regex.Pattern;

/** Conservative, source-only comparisons. Tags are for role filtering, not claims about hiring. */
final class DisclosureHighlights {
    private static final Pattern MODEL = Pattern.compile("\\b([A-Z]{2,}[0-9]{2,}[A-Z0-9-]*)\\s+(개발|양산|출시)$");
    private static final Pattern AGENT = Pattern.compile("(?i)Agentic\\s*AI|AI\\s*(?:Agent|에이전트)");
    private static final Pattern CLOUD = Pattern.compile("(?i)클라우드|cloud");
    private static final Pattern CLOUD_AGENT = Pattern.compile("(?i)클라우드 기반 (?:personal )?AI (?:agent|에이전트)");
    private static final Pattern PLAN = Pattern.compile("예정된 ([0-9]+나노(?: [0-9]+세대)? [가-힣A-Za-z]+ 제품) 양산");
    private static final Pattern UNCERTAIN = Pattern.compile("예정|계획|검토|미정|지연|가능성|아니|취소|중단|보류|목표|실패|무산|연기|않았|어렵");
    private static final Pattern SENTENCE_END = Pattern.compile("(?<=다\\.)\\s*");

    private DisclosureHighlights() {}

    static List<Highlight> compare(List<EvidencePassage> previous, List<EvidencePassage> current) {
        var after = sections(current);
        var results = new ArrayList<Highlight>();
        var edits = new ArrayList<Highlight>();
        for (var entry : sections(previous).entrySet()) {
            String section = entry.getKey();
            var before = entry.getValue();
            var next = after.get(section);
            if (next == null || before.equals(next)) continue;
            if (section.contains(" · 연구 주제 · ") || section.contains(" · 연구 활동 · ")) {
                ResearchChanges.compare(section, before, next, edits);
            } else if (section.contains("연구개발")) {
                product(section, before, next, results);
                DisclosureEdits.productList(section, before, next, edits);
            } else if (section.contains("기타 참고사항")) {
                var oldSentences = sentences(before);
                var newSentences = sentences(next);
                cloudDemand(section, before, next, results);
                production(section, oldSentences, newSentences, results);
                DisclosureEdits.modelMentions(section, before, next, edits);
                DisclosureEdits.sentences(section, before, next, edits);
            } else if (section.endsWith(" · 본문")) {
                DisclosureEdits.sentences(section, before, next, edits);
            }
        }
        // Prefer specific events; don't repeat one sentence as both an event and an insertion.
        for (var edit : edits) {
            if (results.stream().noneMatch(h -> (h.topic().equals(edit.topic()) && !edit.section().contains(" · 연구 활동 · "))
                    || h.currentQuote().equals(edit.currentQuote()) && h.previousQuote().equals(edit.previousQuote())))
                results.add(edit);
        }
        return results.stream().limit(8).toList();
    }

    private static Map<String, List<String>> sections(List<EvidencePassage> source) {
        var sections = new LinkedHashMap<String, List<String>>();
        for (var item : source) {
            if (item.locator().contains(" · "))
                sections.computeIfAbsent(item.locator(), ignored -> new ArrayList<>()).add(item.text());
        }
        return sections;
    }

    private static void product(String section, List<String> previous, List<String> current, List<Highlight> out) {
        if (previous.size() != 1 || current.size() != 1) return;
        String before = previous.getFirst(), after = current.getFirst();
        var from = MODEL.matcher(before);
        var to = MODEL.matcher(after);
        if (!from.find() || !to.find() || !from.group(1).equals(to.group(1))
                || !"개발".equals(from.group(2)) || "개발".equals(to.group(2))
                || UNCERTAIN.matcher(before + after).find()) return;
        String product = section.substring(section.lastIndexOf(" · ") + 3);
        String name = product + " " + from.group(1);
        List<String> tags = product.contains("서버") && product.contains("SSD") ? List.of("서버", "SSD", "스토리지", "백엔드", "인프라")
                : List.of(product, "연구개발", "생산관리", "품질");
        out.add(new Highlight(name, "개발 → " + to.group(2), section, before, after, tags));
    }

    static List<String> split(List<String> paragraphs) {
        return paragraphs.stream().flatMap(SENTENCE_END::splitAsStream)
                .map(String::strip).filter(s -> !s.isEmpty()).toList();
    }

    static List<String> sentences(List<String> paragraphs) {
        return split(paragraphs).stream().filter(s -> s.endsWith("다.") && s.length() <= 350).toList();
    }

    private static String only(List<String> values, Predicate<String> match) {
        var candidates = values.stream().filter(match).limit(2).toList();
        return candidates.size() == 1 ? candidates.getFirst() : null;
    }

    private static void cloudDemand(String section, List<String> before, List<String> after, List<Highlight> out) {
        // Both paragraphs must discuss the same memory demand and AI-agent context.
        // A new mention here says nothing about the issuer launching its own service.
        if (before.stream().anyMatch(s -> CLOUD.matcher(s).find())) return;
        Predicate<String> market = p -> p.contains("메모리") && p.contains("수요") && AGENT.matcher(p).find();
        String oldMarket = only(before, market), newMarket = only(after, market);
        if (oldMarket == null || newMarket == null) return;
        String prior = only(sentences(List.of(oldMarket)), s -> AGENT.matcher(s).find()
                && s.contains("메모리") && s.contains("수요"));
        String latest = only(sentences(List.of(newMarket)), s -> CLOUD_AGENT.matcher(s).find()
                && s.contains("스토리지 수요"));
        if (prior == null || latest == null || UNCERTAIN.matcher(latest).find()) return;
        out.add(new Highlight("클라우드 AI 에이전트", "같은 절에서 클라우드 기반 AI 에이전트의 스토리지 수요를 새로 언급했습니다.",
                section, prior, latest, List.of("클라우드", "AI 에이전트", "스토리지", "백엔드", "인프라"), "ADDED"));
    }

    private static void production(String section, List<String> before, List<String> after, List<Highlight> out) {
        String prior = only(before, s -> PLAN.matcher(s).find());
        if (prior == null) return;
        var plan = PLAN.matcher(prior);
        if (!plan.find()) return;
        String product = plan.group(1);
        String start = product + " 양산 시작";
        if (plan.find() || before.stream().anyMatch(s -> s.contains(start))) return;
        var began = Pattern.compile("(?<![0-9])" + Pattern.quote(start));
        String latest = only(after, s -> began.matcher(s).find());
        if (latest == null || UNCERTAIN.matcher(latest).find()) return;
        var tags = new ArrayList<>(List.of("반도체", "공정", "생산관리", "품질"));
        if (product.contains("모바일")) tags.add("모바일");
        out.add(new Highlight(product, "양산 예정 → 양산 시작", section, prior, latest, List.copyOf(tags)));
    }
}
