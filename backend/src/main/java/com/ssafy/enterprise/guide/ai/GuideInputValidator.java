package com.ssafy.enterprise.guide.ai;

import com.ssafy.enterprise.guide.dto.GuideGenerationInput;

/** Shared validation for HTTP requests and direct Java/CLI calls, before DB or AI work. */
public final class GuideInputValidator {

    private GuideInputValidator() {
    }

    public static void validate(GuideGenerationInput input) {
        if (input == null || input.applicationId() == null || input.applicationId() <= 0
                || !hasText(input.targetRole()) || input.userDocument() == null
                || input.userDocument().documentId() == null || input.userDocument().documentId() <= 0
                || !"F1".equals(input.userDocument().fileRef())
                || (input.userDocument().page() != null && input.userDocument().page() < 1)) {
            throw new GuideGenerationException("ERR_INVALID_INPUT", "Application, role and one local PDF with file_ref F1 are required.");
        }
        if (input.hasPosting() && input.postingText().strip().matches("(?is)^https?://\\S+$")) {
            throw new GuideGenerationException("ERR_POSTING_TEXT_REQUIRED", "Provide the posting body, not only its URL.");
        }
        if (input.essayQuestion() != null && input.essayQuestion().length() > 2000) {
            throw new GuideGenerationException("ERR_INVALID_INPUT", "Essay question must be at most 2000 characters.");
        }
    }

    private static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }
}
