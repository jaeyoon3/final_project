package com.ssafy.enterprise.guide.dto;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonProperty;

public record GuideAiResult(
        @JsonProperty(required = true) String schemaVersion,
        @JsonProperty(required = true) List<CompanyIssue> companyIssues,
        @JsonProperty(required = true) List<RecommendedExperience> recommendedExperiences,
        @JsonProperty(required = true) List<InterviewQuestion> interviewQuestions,
        @JsonProperty(required = true) List<WritingSuggestion> writingSuggestions,
        @JsonProperty(required = true) List<String> warnings,
        @JsonProperty(required = true) List<DocumentEvidence> documentEvidence) {

    public enum WritingKind { COVER_LETTER, RESUME }

    public record WritingSuggestion(
            @JsonProperty(required = true) WritingKind kind,
            @JsonProperty(required = true) String experienceRef,
            @JsonProperty(required = true) String documentCitationId,
            @JsonProperty(required = true) String companyIssueRef,
            @JsonProperty(required = true) String focus,
            @JsonProperty(required = true) String suggestion,
            @JsonProperty(required = true) String reason,
            @JsonProperty(required = true) String nextStep) {
    }

    public record CompanyIssue(
            @JsonProperty(required = true) String id,
            @JsonProperty(required = true) String title,
            @JsonProperty(required = true) String summary,
            @JsonProperty(required = true) String roleRelevance,
            @JsonProperty(required = true) String sourcePhrase,
            @JsonProperty(required = true) List<String> companyCitationIds) {
    }

    public record RecommendedExperience(
            @JsonProperty(required = true) String id,
            @JsonProperty(required = true) String title,
            @JsonProperty(required = true) String reason,
            @JsonProperty(required = true) List<String> companyIssueIds,
            @JsonProperty(required = true) List<String> documentCitationIds,
            @JsonProperty(required = true) List<String> postingCitationIds) {
    }

    public record InterviewQuestion(
            @JsonProperty(required = true) String id,
            @JsonProperty(required = true) String experienceRef,
            @JsonProperty(required = true) String companyIssueRef,
            @JsonProperty(required = true) String question,
            @JsonProperty(required = true) String intent,
            @JsonProperty(required = true) String answerGuide,
            @JsonProperty(required = true) List<String> answerCitationIds) {
    }

    public record DocumentEvidence(
            @JsonProperty(required = true) String id,
            @JsonProperty(required = true) String fileRef,
            @JsonProperty(required = true) Integer page,
            @JsonProperty(required = true) String quote) {
    }
}
