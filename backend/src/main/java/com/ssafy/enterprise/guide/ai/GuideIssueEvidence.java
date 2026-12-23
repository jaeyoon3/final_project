package com.ssafy.enterprise.guide.ai;

import com.ssafy.enterprise.guide.dto.GuideAiResult.CompanyIssue;
import com.ssafy.enterprise.guide.dto.GuideGenerationInput.CompanyReport;

/** Resolve the phrase against the cited body only, never a filing title or the applicant's notes. */
final class GuideIssueEvidence {
    private GuideIssueEvidence() {}

    static boolean matches(CompanyIssue issue, CompanyReport report) {
        String phrase = issue.sourcePhrase();
        if (report == null || phrase == null || phrase.length() > 80 || !phrase.equals(phrase.strip())
                || phrase.lines().count() != 1 || phrase.codePoints().filter(Character::isLetter).count() < 3) {
            return false;
        }
        for (String id : issue.companyCitationIds()) {
            String source = CompanyReport.SUMMARY_ID.equals(id) ? report.summary() : report.changeSummary();
            if (source == null) continue;
            if (source.startsWith("[공시 접수]") || source.startsWith("[보고서 발췌]")) {
                if (source.lines().filter(line -> line.startsWith("[보고서 발췌]"))
                        .map(line -> line.split(" · ", 4))
                        .anyMatch(fields -> fields.length == 4 && containsQuote(fields[3], phrase))) return true;
            } else if (source.contains("이전 발췌:") || source.contains("현재 발췌:")) {
                if (source.lines().filter(line -> line.startsWith("이전 발췌:") || line.startsWith("현재 발췌:"))
                        .map(line -> line.substring(line.indexOf(':') + 1).strip())
                        .anyMatch(body -> containsQuote(body, phrase))) return true;
            } else if (source.contains(phrase)) {
                // Previously stored company_sources contain plain summary text.
                return true;
            }
        }
        return false;
    }

    private static boolean containsQuote(String body, String phrase) {
        return !body.equals("(해당 절의 인용 없음)") && body.contains(phrase);
    }
}
