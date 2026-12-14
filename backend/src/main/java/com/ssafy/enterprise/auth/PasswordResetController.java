package com.ssafy.enterprise.auth;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/auth")
class PasswordResetController {

    private final PasswordResetMailService mail;
    private final PasswordResetService resets;

    PasswordResetController(PasswordResetMailService mail, PasswordResetService resets) {
        this.mail = mail;
        this.resets = resets;
    }

    @PostMapping("/password-reset-requests")
    @ResponseStatus(HttpStatus.ACCEPTED)
    void request(@Valid @RequestBody EmailRequest request) {
        mail.enqueue(request.email());
    }

    @PostMapping("/password-resets")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void reset(@Valid @RequestBody ResetRequest request) {
        resets.reset(request.token(), request.newPassword());
    }

    // 검증 오류에 담긴 토큰이나 새 비밀번호를 응답과 기본 예외 로그에 남기지 않는다.
    @ExceptionHandler(MethodArgumentNotValidException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    void invalidInput() {
    }

    record EmailRequest(@NotBlank @Email @Size(max = 255) String email) {
    }

    record ResetRequest(@NotBlank @Pattern(regexp = "[A-Za-z0-9_-]{43}") String token,
                        @NotBlank @Size(min = 8, max = 72) String newPassword) {
    }
}
