package com.ssafy.enterprise.company;

import com.ssafy.enterprise.company.DartReportXml.EvidencePassage;
import com.ssafy.enterprise.company.DisclosureChangeController.Highlight;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import java.util.regex.Pattern;

/** Identify evidence in the filing. Never assign an applicant's role to a public excerpt. */
final class DisclosureHighlights {
    private static final Pattern MODEL = Pattern.compile("\\b([A-Z]{2,}[0-9]{2,}[A-Z0-9-]*)\\s+(개발|양산|출시)$");
    private static final Pattern AGENT = Pattern.compile("(?i)Agentic\\s*AI|AI\\s*(?:Agent|에이전트)");
    private static final Pattern CLOUD = Pattern.compile("(?i)클라우드|cloud");
    private static final Pattern CLOUD_AGENT = Pattern.compile("(?i)클라우드 기반 (?:personal )?AI (?:agent|에이전트)");
    private static final Pattern PLAN = Pattern.compile("예정된 ([0-9]+나노(?: [0-9]+세대)? [가-힣A-Za-z]+ 제품) 양산");
    private static final Pattern UNCERTAIN = Pattern.compile("예정|계획|검토|미정|지연|가능성|아니|취소|중단|보류|목표|실패|무산|연기|않았|어렵");
    private static final Pattern SENTENCE_END = Pattern.compile("(?<=다\\.)\\s*");

    private DisclosureHighlights() {}

    private static final Pattern CONTROL = Pattern.compile(
            "(?:AI|인공지능)\\s*기반\\s*(?:불완전\\s*판매\\s*모니터링|이상\\s*거래\\s*탐지|자금\\s*세탁\\s*방지)(?:\\s*시스템)?(?:\\([A-Z0-9-]{2,12}\\))?");

    // A consolidated report can discuss several subsidiaries under the same heading.
    // Keep the named issuer block and the management topic aligned on both sides.
    static List<Highlight> controlWording(List<EvidencePassage> previous, List<EvidencePassage> current) {
        var before = riskPolicy(previous);
        var after = riskPolicy(current);
        if (before == null || after == null || !before.locator().equals(after.locator())
                || CONTROL.matcher(before.text()).find()) return List.of();
        var term = CONTROL.matcher(after.text());
        if (!term.find() || !after.text().replace(" ", "").contains("내부통제")
                || !after.text().contains("활용") || UNCERTAIN.matcher(after.text()).find()) return List.of();
        String system = term.group();
        if (term.find()) return List.of();
        return List.of(new Highlight("내부통제", "리스크 관리 문구에 ‘" + system + "’ 활용이 언급됐습니다.",
                after.locator(), before.text(), after.text(), List.of("내부통제", system)));
    }

    private static EvidencePassage riskPolicy(List<EvidencePassage> passages) {
        String issuer = "";
        EvidencePassage found = null;
        for (var passage : passages) {
            if (!passage.locator().endsWith(" · 본문")) continue;
            var text = passage.text();
            if (text.startsWith("■")) {
                issuer = text.matches("■\\s*[^■]{1,40}(?:㈜|\\(주\\))") ? text.substring(1).strip() : "";
                continue;
            }
            if (issuer.isEmpty()) continue;
            for (String quote : sentences(List.of(text))) {
                String words = quote.replace(" ", "");
                if (!words.contains("리스크관리") || !words.contains("자산배분")) continue;
                if (found != null) return null;
                found = new EvidencePassage(passage.locator() + " · " + issuer, quote);
            }
        }
        return found;
    }

    static List<Highlight> compare(List<EvidencePassage> previous, List<EvidencePassage> current) {
        var after = sections(current);
        var results = new ArrayList<Highlight>();
        var edits = new ArrayList<Highlight>();
        var counts = new ArrayList<Highlight>();
        for (var entry : sections(previous).entrySet()) {
            String section = entry.getKey();
            var before = entry.getValue();
            var next = after.get(section);
            if (next == null || before.equals(next)) continue;
            if (section.contains(" · 상품 수 · ")) {
                ServiceDisclosures.compare(section, before, next, counts);
            } else if (section.contains(" · 서비스 · ")) {
                ServiceDisclosures.compare(section, before, next, edits);
            } else if (section.contains(" · 연구 주제 · ") || section.contains(" · 연구 활동 · ")) {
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
        // A catalogue may contain dozens of changing subtotals before its first service description.
        // Use counts as secondary evidence only when the report has no substantive wording changes.
        return results.isEmpty() ? counts.stream().limit(3).toList() : results.stream().limit(8).toList();
    }

    private static Map<String, List<String>> sections(List<EvidencePassage> source) {
        var sections = new LinkedHashMap<String, List<String>>();
        for (var item : source) {
            if (item.locator().contains(" · ") && !item.locator().contains(" · 공통 "))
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
        List<String> tags = List.of(product, from.group(1), to.group(2));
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
                section, prior, latest, List.of("클라우드", "AI 에이전트", "스토리지"), "ADDED"));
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
        out.add(new Highlight(product, "양산 예정 → 양산 시작", section, prior, latest, List.of(product, "양산")));
    }
}
