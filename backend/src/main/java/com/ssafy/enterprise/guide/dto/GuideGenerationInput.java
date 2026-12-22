package com.ssafy.enterprise.guide.dto;

import java.util.LinkedHashSet;
import java.util.Set;

import com.fasterxml.jackson.annotation.JsonProperty;
import io.swagger.v3.oas.annotations.media.Schema;

public record GuideGenerationInput(
        @JsonProperty("application_id") Long applicationId,
        @JsonProperty("target_role") String targetRole,
        @JsonProperty("user_document") UserDocument userDocument,
        @JsonProperty("company_report") CompanyReport companyReport,
        @JsonProperty("posting_text") String postingText,
        @JsonProperty("essay_question") String essayQuestion) {

    public GuideGenerationInput(Long applicationId, String targetRole, UserDocument userDocument, CompanyReport companyReport, String postingText) {
        this(applicationId, targetRole, userDocument, companyReport, postingText, null);
    }

    public record UserDocument(@JsonProperty("document_id") Long documentId,
                               @Schema(hidden = true) @JsonProperty("file_name") String fileName,
                               @Schema(hidden = true) @JsonProperty("local_file_path") String localFilePath,
                               Integer page, @JsonProperty("file_ref") String fileRef) {
    }

    public record CompanyReport(String summary, @JsonProperty("change_summary") String changeSummary) {

        public static final String SUMMARY_ID = "C1_SUMMARY";
        public static final String CHANGE_SUMMARY_ID = "C1_CHANGE_SUMMARY";

        public boolean hasSummary() {
            return summary != null && !summary.isBlank();
        }

        public boolean hasChangeSummary() {
            return changeSummary != null && !changeSummary.isBlank();
        }

        public Set<String> evidenceIds() {
            Set<String> ids = new LinkedHashSet<>();
            if (hasSummary()) ids.add(SUMMARY_ID);
            if (hasChangeSummary()) ids.add(CHANGE_SUMMARY_ID);
            return ids;
        }
    }

    public boolean hasCompanyReportText() {
        return companyReport != null && (companyReport.hasSummary() || companyReport.hasChangeSummary());
    }

    public boolean hasPosting() {
        return postingText != null && !postingText.isBlank();
    }
}
