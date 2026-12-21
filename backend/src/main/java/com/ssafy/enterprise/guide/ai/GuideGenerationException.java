package com.ssafy.enterprise.guide.ai;

/** Contains only safe diagnostics, never provider bodies, PDF contents or API keys. */
public class GuideGenerationException extends RuntimeException {

    private final String code;

    public GuideGenerationException(String code, String message) {
        super(message);
        this.code = code;
    }

    public String code() {
        return code;
    }
}
