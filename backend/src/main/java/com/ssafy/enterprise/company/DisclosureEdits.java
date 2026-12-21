package com.ssafy.enterprise.company;

import com.ssafy.enterprise.company.DisclosureChangeController.Highlight;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/** Textual additions/omissions only. The opposite quote is retained context, never a claim of discontinuation. */
final class DisclosureEdits {
    private static final Pattern MODEL = Pattern.compile("(?<![A-Za-z0-9])([A-Z]{2,}[0-9]+[A-Z]?)(?![a-zA-Z0-9])");
    private static final Pattern UNIT = Pattern.compile("[A-Za-z가-힣0-9 -]{0,40}[A-Za-z][0-9]+[A-Za-z]?(?: [0-9]+G)?");
    private static final Pattern TOPIC = Pattern.compile(
            "클라우드|보안|소프트웨어|데이터센터|데이터 센터|인공지능|반도체|플랫폼|물류|연구개발|신제품|신사업|"
            + "생산시설|생산설비|품질|디스플레이|모바일|배터리|스마트폰|서버|SSD|메모리|공급망|신규 계약|수출|투자|서비스");
    private static final Pattern ACTION = Pattern.compile("출시|개발|투자|확대|개시|양산|체결|준공|가동|공급|도입|구축|전환|신설|시작|운영|인수|매각|철수|종료|중단");

    private DisclosureEdits() {}

    static void productList(String section, List<String> oldRows, List<String> newRows, List<Highlight> out) {
        if (oldRows.size() != 1 || newRows.size() != 1) return;
        String oldText = oldRows.getFirst(), newText = newRows.getFirst();
        var oldItems = items(oldText);
        var newItems = items(newText);
        if (oldItems.isEmpty() || newItems.isEmpty() || oldItems.size() == newItems.size()) return;
        boolean added = newItems.size() > oldItems.size();
        var longer = added ? newItems : oldItems;
        var shorter = added ? oldItems : newItems;
        // A replacement, reordered family or renamed group isn't an insertion/deletion.
        if (!longer.stream().filter(shorter::contains).toList().equals(shorter)) return;
        var diff = longer.stream().filter(i -> !shorter.contains(i)).toList();
        String category = section.substring(section.lastIndexOf(" · ") + 3);
        String subject = String.join(", ", diff);
        if (subject.length() > 110) return;
        var tags = new ArrayList<>(List.of(category, "제품기획", "연구개발"));
        if (category.contains("OLED") || category.contains("LED")) tags.add("디스플레이");
        String topic = category + (subject.length() > 40 ? " 연구개발 실적" : " · " + subject);
        out.add(new Highlight(topic, description(subject, added), section,
                oldText, newText, List.copyOf(tags), added ? "ADDED" : "REMOVED"));
    }

    private static List<String> items(String text) {
        if (!(text.startsWith("ㆍ") || text.startsWith("•"))) return List.of();
        String content = text.substring(1).strip();
        List<String> parts;
        if (content.contains(",") && content.endsWith(" 출시")) {
            parts = List.of(content.substring(0, content.length() - 3).split(",\\s*"));
            if (parts.stream().anyMatch(s -> !UNIT.matcher(s).matches())) return List.of();
        } else {
            parts = List.of(content.split("[ㆍ•]"));
            if (parts.stream().anyMatch(s -> !s.matches(".{5,150} (개발|양산|출시|적용|출하)"))) return List.of();
        }
        return parts.stream().distinct().count() == parts.size() ? parts : List.of();
    }

    static void modelMentions(String section, List<String> before, List<String> after, List<Highlight> out) {
        // Match a specific retained model in both sentences; never pair unrelated product names.
        modelEdits(section, before, after, true, out);
        modelEdits(section, after, before, false, out);
    }

    private static void modelEdits(String section, List<String> without, List<String> with,
                                   boolean added, List<Highlight> out) {
        Set<String> otherIds = models(String.join(" ", without));
        var candidates = DisclosureHighlights.sentences(without);
        for (String quote : DisclosureHighlights.sentences(with)) {
            var ids = models(quote);
            if (ids.size() < 2 || !ACTION.matcher(quote).find()) continue;
            var absent = ids.stream().filter(id -> !otherIds.contains(id)).toList();
            if (absent.size() != 1) continue;
            String model = absent.getFirst();
            var common = ids.stream().filter(otherIds::contains).toList();
            var anchors = candidates.stream().filter(s -> models(s).containsAll(common)).toList();
            if (anchors.size() != 1 || !ids.containsAll(models(anchors.getFirst()))) continue;
            // Formatting changes (e.g. a space inside an identifier) are not removals.
            if (without.stream().anyMatch(s -> normalized(s).contains(normalized(model)))) continue;
            var tags = new ArrayList<>(List.of(model, "연구개발", "제품기획"));
            if (model.startsWith("HBM") || quote.contains("메모리")) tags.add("반도체");
            out.add(edit(section, model, quote, anchors.getFirst(), tags, added));
        }
    }

    private static Set<String> models(String text) {
        var result = new LinkedHashSet<String>();
        var match = MODEL.matcher(text);
        while (match.find()) result.add(match.group(1));
        return result;
    }

    static void sentences(String section, List<String> oldParagraphs, List<String> newParagraphs, List<Highlight> out) {
        var before = DisclosureHighlights.split(oldParagraphs);
        var after = DisclosureHighlights.split(newParagraphs);
        if (before.isEmpty() || after.isEmpty() || before.size() == after.size()) return;
        boolean added = before.size() < after.size();
        var longer = added ? after : before;
        var shorter = added ? before : after;
        var old = shorter.stream().map(DisclosureEdits::normalized).toList();
        var all = longer.stream().map(DisclosureEdits::normalized).toList();
        if (old.stream().distinct().count() != old.size() || all.stream().distinct().count() != all.size()) return;
        if (!all.stream().filter(old::contains).toList().equals(old)) return;
        for (int i = 0; i < longer.size(); i++) {
            String quote = longer.get(i);
            var topic = TOPIC.matcher(quote);
            if (old.contains(all.get(i)) || quote.length() < 12 || quote.length() > 350 || !quote.endsWith("다.")
                    || !topic.find() || !ACTION.matcher(quote).find()) continue;
            int anchor = i > 0 ? old.indexOf(all.get(i - 1)) : -1;
            if (anchor < 0 && i + 1 < longer.size()) anchor = old.indexOf(all.get(i + 1));
            if (anchor < 0) continue;
            String context = shorter.get(anchor);
            if (!context.endsWith("다.") || context.length() > 350) continue;
            String description = "같은 절에서 ‘" + topic.group() + "’ 관련 문장이 " + (added ? "추가됐습니다." : "빠졌습니다.");
            out.add(new Highlight(topic.group(), description, section, added ? context : quote, added ? quote : context,
                    List.of(topic.group(), "사업기획"), added ? "ADDED" : "REMOVED"));
        }
    }

    private static Highlight edit(String section, String term, String quote, String context,
                                  List<String> tags, boolean added) {
        return new Highlight(term, description(term, added), section,
                added ? context : quote, added ? quote : context, List.copyOf(tags), added ? "ADDED" : "REMOVED");
    }

    private static String description(String term, boolean added) {
        return "이번 보고서의 같은 절에 ‘" + term + "’" + (added ? " 관련 표현이 추가됐습니다." : " 관련 표현이 더 이상 보이지 않습니다.");
    }

    private static String normalized(String value) {
        return Normalizer.normalize(value, Normalizer.Form.NFKC).toLowerCase(Locale.ROOT).replaceAll("[\\p{Z}\\s\\p{P}]", "");
    }
}
