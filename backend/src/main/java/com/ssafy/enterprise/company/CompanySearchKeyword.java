package com.ssafy.enterprise.company;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/** Expands ASCII initialisms for name search without changing stored company names. */
final class CompanySearchKeyword {
    private static final String[] LETTER_NAMES = {
            "에이", "비", "씨", "디", "이", "에프", "지", "에이치", "아이",
            "제이", "케이", "엘", "엠", "엔", "오", "피", "큐", "알",
            "에스", "티", "유", "브이", "더블유", "엑스", "와이", "제트"
    };
    private static final Pattern SHORT_INITIALISM = Pattern.compile("(?<![a-z])[a-z]{4,8}(?![a-z])");
    private static final int MAX_PHONETIC_VARIANTS = 13;

    private CompanySearchKeyword() {}

    static String compact(String keyword) {
        if (keyword == null) return "";
        StringBuilder result = new StringBuilder();
        keyword.codePoints().filter(cp -> !Character.isWhitespace(cp) && !Character.isSpaceChar(cp))
                .forEach(result::appendCodePoint);
        return result.toString().toLowerCase(Locale.ROOT);
    }

    /** Null means no additional pronunciation search is necessary. */
    static String pronounced(String compact) {
        StringBuilder result = new StringBuilder();
        boolean expanded = false;
        for (int i = 0; i < compact.length(); i++) {
            char ch = compact.charAt(i);
            if (ch >= 'a' && ch <= 'z') {
                result.append(LETTER_NAMES[ch - 'a']);
                expanded = true;
            } else {
                result.append(ch);
            }
        }
        return expanded ? result.toString() : null;
    }

    /** Also search mixed spellings such as LG씨엔에스 for LGCNS, with bounded SQL expansion. */
    static List<String> phoneticVariants(String compact) {
        String full = pronounced(compact);
        if (full == null) return List.of();
        var variants = new LinkedHashSet<String>();
        variants.add(full);
        var runs = SHORT_INITIALISM.matcher(compact);
        while (runs.find()) {
            for (int split = runs.start() + 2; split <= runs.end() - 2; split++) {
                variants.add(compact.substring(0, runs.start())
                        + pronounced(compact.substring(runs.start(), split)) + compact.substring(split));
                if (variants.size() >= MAX_PHONETIC_VARIANTS) return List.copyOf(variants);
                variants.add(compact.substring(0, split)
                        + pronounced(compact.substring(split, runs.end())) + compact.substring(runs.end()));
                if (variants.size() >= MAX_PHONETIC_VARIANTS) return List.copyOf(variants);
            }
        }
        return List.copyOf(variants);
    }
}
