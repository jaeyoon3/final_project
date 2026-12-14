package com.ssafy.enterprise.auth;

import java.nio.charset.StandardCharsets;
import java.util.Locale;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/** 회원가입과 로그인, 비밀번호 재설정에서 같은 입력 규칙을 사용한다. */
final class AuthInput {

    private AuthInput() {
    }

    static String normalizeEmail(String email) {
        return email.strip().toLowerCase(Locale.ROOT);
    }

    static boolean exceedsBcryptLimit(String password) {
        // BCrypt의 제한은 문자 수가 아니라 UTF-8로 인코딩한 바이트 수다.
        return password.getBytes(StandardCharsets.UTF_8).length > 72;
    }

    static void checkPasswordLength(String password) {
        if (exceedsBcryptLimit(password)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "비밀번호는 UTF-8 기준 72바이트 이하여야 합니다.");
        }
    }
}
