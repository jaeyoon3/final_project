package com.ssafy.enterprise.company;

import org.springframework.http.HttpStatus;

final class CompanyAnalysisFailure extends RuntimeException {
    final HttpStatus status;
    final String code;
    final boolean retryable;

    CompanyAnalysisFailure(HttpStatus status, String code, String message, boolean retryable) {
        super(message);
        this.status = status;
        this.code = code;
        this.retryable = retryable;
    }

    static CompanyAnalysisFailure invalidResult() {
        return new CompanyAnalysisFailure(HttpStatus.BAD_GATEWAY, "ERR_AI_INVALID_RESULT",
                "생성된 결과의 출처와 인용문을 검증할 수 없습니다.", true);
    }

    static CompanyAnalysisFailure unavailable() {
        return new CompanyAnalysisFailure(HttpStatus.SERVICE_UNAVAILABLE, "ERR_AI_UNAVAILABLE",
                "기업 분석 서비스를 이용할 수 없습니다. 잠시 후 다시 시도해 주세요.", true);
    }

    static CompanyAnalysisFailure missing() {
        return new CompanyAnalysisFailure(HttpStatus.NOT_FOUND, "ERR_NOT_FOUND",
                "기업 또는 요청한 분석 버전을 찾을 수 없습니다.", false);
    }
}
