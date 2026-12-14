package com.ssafy.enterprise.auth;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.Optional;

import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
class PasswordResetService {

    static final Duration LINK_TTL = Duration.ofMinutes(15);
    private static final int MAX_REQUESTS = 3;
    private static final SecureRandom RANDOM = new SecureRandom();

    private final PasswordResetMapper resets;
    private final UserMapper users;
    private final PasswordEncoder passwords;

    PasswordResetService(PasswordResetMapper resets, UserMapper users, PasswordEncoder passwords) {
        this.resets = resets;
        this.users = users;
        this.passwords = passwords;
    }

    /** 메일 전송 전에 발급 트랜잭션을 끝내 SMTP 응답을 기다리는 동안 회원 행을 잠그지 않는다. */
    @Transactional
    public Optional<Delivery> issue(String email) {
        var recipient = resets.lockRecipient(AuthInput.normalizeEmail(email));
        if (recipient == null) {
            return Optional.empty();
        }

        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        resets.deleteExpired(recipient.userId(), now);
        if (resets.countRecent(recipient.userId()) >= MAX_REQUESTS) {
            return Optional.empty();
        }

        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        resets.insert(hash(token), recipient.userId(), now.plus(LINK_TTL));
        // 요청 본문 주소를 그대로 쓰지 않고 가입 시 저장된 주소로만 발송한다.
        return Optional.of(new Delivery(recipient.email(), token));
    }

    @Transactional
    public void reset(String token, String newPassword) {
        AuthInput.checkPasswordLength(newPassword);
        byte[] hash = hash(token);
        Long userId = resets.findOwner(hash);
        if (userId == null || resets.lockActiveUser(userId) == null) {
            throw invalidLink();
        }

        // 잠금을 기다리는 동안 만료되거나 다른 요청이 사용한 링크도 여기서 거절한다.
        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        if (resets.consume(userId, hash, now) != 1) {
            throw invalidLink();
        }
        // 비밀번호, JWT 버전, 나머지 링크를 함께 변경한다. 실패하면 링크 사용도 취소된다.
        if (users.resetPassword(userId, passwords.encode(newPassword)) != 1) {
            throw invalidLink();
        }
        resets.invalidateOthers(userId, now);
    }

    void discardUnsent(String token) {
        resets.discardUnsent(hash(token));
    }

    private byte[] hash(String token) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.US_ASCII));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256을 사용할 수 없습니다.", exception);
        }
    }

    private ResponseStatusException invalidLink() {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, "유효하지 않거나 만료된 재설정 링크입니다.");
    }

    record Delivery(String email, String token) {
        @Override
        public String toString() {
            return "Delivery[비공개]";
        }
    }
}
