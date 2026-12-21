package com.ssafy.enterprise.guide.ai;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.ssafy.enterprise.guide.dto.GuideAiResult;
import com.ssafy.enterprise.guide.dto.GuideGenerationInput;
import com.ssafy.enterprise.guide.dto.GuideGenerationInput.CompanyReport;

/** Validate links before checking writing citations against the PDF text. */
final class GuideResultValidator {

    private GuideResultValidator() {
    }

    static void validate(GuideAiResult result, GuideGenerationInput input, int pdfPageCount) {
        require(pdfPageCount > 0);
        require(result != null && "guide-result-v4".equals(result.schemaVersion()));
        require(result.companyIssues() != null && result.companyIssues().size() <= 3);
        require(result.recommendedExperiences() != null && result.recommendedExperiences().size() <= 3);
        require(result.interviewQuestions() != null && result.interviewQuestions().size() <= 5);
        require(result.writingSuggestions() != null && result.writingSuggestions().size() <= 6);
        require(result.documentEvidence() != null && result.documentEvidence().size() <= 20);
        require(result.warnings() != null && result.warnings().stream().allMatch(GuideResultValidator::hasText));
        Set<String> allIds = new HashSet<>(Set.of(CompanyReport.SUMMARY_ID, CompanyReport.CHANGE_SUMMARY_ID, "P1"));
        Set<String> companyEvidence = input.companyReport() == null ? Set.of() : input.companyReport().evidenceIds();
        Set<String> documents = new HashSet<>();
        Set<String> issues = new HashSet<>();
        Map<String, Set<String>> experiences = new HashMap<>();
        for (var evidence : result.documentEvidence()) {
            require(evidence != null);
            unique(allIds, evidence.id());
            require(input.userDocument().fileRef().equals(evidence.fileRef()));
            require(evidence.page() != null && evidence.page() > 0 && evidence.page() <= pdfPageCount
                    && hasText(evidence.quote()));
            require(input.userDocument().page() == null || input.userDocument().page().equals(evidence.page()));
            documents.add(evidence.id());
        }
        for (var issue : result.companyIssues()) {
            require(issue != null);
            unique(allIds, issue.id());
            require(hasText(issue.title()) && hasText(issue.summary()) && hasText(issue.roleRelevance()));
            references(issue.companyCitationIds(), companyEvidence, false);
            issues.add(issue.id());
        }
        for (var experience : result.recommendedExperiences()) {
            require(experience != null);
            unique(allIds, experience.id());
            require(hasText(experience.title()) && hasText(experience.reason()));
            references(experience.companyIssueIds(), issues, true);
            references(experience.documentCitationIds(), documents, false);
            references(experience.postingCitationIds(), input.hasPosting() ? Set.of("P1") : Set.of(), !input.hasPosting());
            experiences.put(experience.id(), new HashSet<>(experience.documentCitationIds()));
        }
        for (var question : result.interviewQuestions()) {
            require(question != null);
            unique(allIds, question.id());
            require(hasText(question.question()) && hasText(question.intent()));
            require(experiences.containsKey(question.experienceRef()));
            references(question.answerCitationIds(), experiences.get(question.experienceRef()), false);
        }
        Set<String> writingTargets = new HashSet<>();
        for (var suggestion : result.writingSuggestions()) {
            require(suggestion != null && suggestion.kind() != null && hasText(suggestion.experienceRef()));
            require(writingTargets.add(suggestion.kind() + "/" + suggestion.experienceRef()));
            require(experiences.containsKey(suggestion.experienceRef())
                    && experiences.get(suggestion.experienceRef()).contains(suggestion.documentCitationId()));
            require(hasText(suggestion.suggestion()) && suggestion.suggestion().length() <= 500
                    && hasText(suggestion.reason()) && suggestion.reason().length() <= 350);
        }
        if (experiences.isEmpty()) {
            require(result.interviewQuestions().isEmpty() && result.documentEvidence().isEmpty()
                    && !result.warnings().isEmpty());
            throw new GuideGenerationException("ERR_DOCUMENT_UNREADABLE", "No supported experience was found in the PDF.");
        }
        require(!result.interviewQuestions().isEmpty());
    }

    private static void references(List<String> values, Set<String> allowed, boolean allowEmpty) {
        require(values != null && (allowEmpty || !values.isEmpty()));
        require(values.stream().allMatch(value -> hasText(value) && allowed.contains(value)));
        require(new HashSet<>(values).size() == values.size());
    }

    private static void unique(Set<String> allIds, String id) {
        require(hasText(id) && allIds.add(id));
    }

    private static boolean hasText(String text) {
        return text != null && !text.isBlank();
    }

    private static void require(boolean valid) {
        if (!valid) {
            throw new GuideGenerationException("ERR_AI_INVALID_RESULT", "AI result failed structural or reference validation.");
        }
    }
}
