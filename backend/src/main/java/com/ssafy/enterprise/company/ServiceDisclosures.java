package com.ssafy.enterprise.company;

import com.ssafy.enterprise.company.DartReportXml.EvidencePassage;
import com.ssafy.enterprise.company.DisclosureChangeController.Highlight;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/** Match named rows under explicit column headings. A wording change isn't a service launch or withdrawal. */
final class ServiceDisclosures {
    enum Table { NONE, CONTENT, PRODUCT_COUNT }
    private static final Pattern DIGITAL = Pattern.compile(
            "오픈뱅킹|마이데이터|간편결제|비대면|전자금융|모바일|인터넷뱅킹|펌뱅킹|메신저|보안|인증|간편송금|지급결제|스마트OTP|ARS|챗봇|디지털금융",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern TECHNOLOGY = Pattern.compile(
            "클라우드|데이터센터|인공지능|스마트팩토리|스마트물류|스마트시티|소프트웨어|반도체|자동화|플랫폼|데이터분석|"
            + "하이브리드|디지털전환|생성형AI|로봇|AI전환|GPU|메모리|배터리|Cloud|AX컨설팅", Pattern.CASE_INSENSITIVE);
    private static final Pattern FORMAT = Pattern.compile("[\\s\\p{Z}·ㆍ]+");
    private static final Pattern WORDS = Pattern.compile("[^가-힣a-zA-Z]");
    private static final Pattern COUNT = Pattern.compile("(?:0|[1-9]\\d{0,5})");

    private ServiceDisclosures() {}

    static boolean relevant(String text) {
        String compact = compact(text);
        return DIGITAL.matcher(compact).find() || TECHNOLOGY.matcher(compact).find();
    }

    static boolean isHeader(List<String> row) {
        return compact(row.getFirst()).equals("구분");
    }

    static Table table(List<String> header) {
        if (header.size() == 2 && List.of("내용", "서비스현황", "주요내용").contains(compact(header.get(1))))
            return Table.CONTENT;
        if (header.size() == 4 && compact(header.get(1)).equals("상품수") && compact(header.get(2)).equals("주요상품"))
            return Table.PRODUCT_COUNT;
        return Table.NONE;
    }

    static EvidencePassage readRow(String section, Table table, List<String> row) {
        String label = row.getFirst();
        if (label.length() < 2 || label.length() > 52 || label.contains(" · ")
                || List.of("합계", "총계", "개요", "주요내용", "주요서비스", "내용", "기타", "소계",
                        "이용대상", "가입대상", "이용방법", "상품명", "주요서비스의내용").contains(compact(label)))
            return null;
        if (table == Table.PRODUCT_COUNT && row.size() == 4 && COUNT.matcher(row.get(1)).matches())
            return new EvidencePassage(section + " · 상품 수 · " + label, row.get(1));
        if (table != Table.CONTENT || row.size() != 2) return null;
        String value = row.get(1);
        if (value.length() < 24 || value.length() > 350 || words(value).length() < 12) return null;
        return new EvidencePassage(section + " · 서비스 · " + label, value);
    }

    static void compare(String section, List<String> before, List<String> after, List<Highlight> out) {
        if (before.size() != 1 || after.size() != 1) return;
        String label = section.substring(section.lastIndexOf(" · ") + 3);
        String old = before.getFirst(), now = after.getFirst();
        if (old.equals(now)) return;
        if (section.contains(" · 상품 수 · ")) {
            if (COUNT.matcher(old).matches() && COUNT.matcher(now).matches())
                out.add(new Highlight(label, "표에 기재된 상품 수 " + old + "개 → " + now + "개",
                        section, old, now, List.of(label, "상품 수")));
            return;
        }
        // Ignore formatting, changed phone/menu numbers, or dates alone.
        if (words(old).equals(words(now))) return;
        String topic = label;
        String description = "같은 서비스의 설명 문구가 달라졌습니다.";
        var from = detail(old);
        var to = detail(now);
        if (from != null && to != null && from[0].equals(to[0]) && !words(from[1]).equals(words(to[1]))) {
            topic += " · " + to[0];
            old = from[1];
            now = to[1];
            description = "‘" + to[0] + "’ 항목의 설명이 달라졌습니다.";
            if (now.length() <= 58) description = "이번 보고서의 ‘" + to[0] + "’ 설명은 “" + now + "”입니다.";
        }
        out.add(new Highlight(topic, description, section, old, now, List.of(label)));
    }

    // Keep an exact, short quote when the same named field is present in both cells.
    private static final Pattern FIELD = Pattern.compile(
            "(?:^|\\s)[ㅇ•ㆍ]\\s*([가-힣A-Za-z ]{2,18})\\s*[:：]\\s*(.{10,200}?)(?=\\s+[ㅇ•ㆍ]\\s|$)");
    private static String[] detail(String value) {
        var m = FIELD.matcher(value);
        if (!m.find()) return null;
        return new String[]{m.group(1).strip(), m.group(2).strip()};
    }

    private static String compact(String s) {
        return FORMAT.matcher(s).replaceAll("");
    }

    private static String words(String s) {
        return WORDS.matcher(s).replaceAll("").toLowerCase(Locale.ROOT);
    }
}
