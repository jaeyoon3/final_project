package com.ssafy.enterprise.auth;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.UUID;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseCookie;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/auth/google")
class GoogleAuthController {
    private static final String COOKIE = "career_google_browser";
    private final GoogleIdentityVerifier google;
    private final GoogleChallenges challenges;
    private final GoogleIdentityMapper identities;
    private final UserMapper users;
    private final PasswordEncoder passwords;
    private final JwtEncoder tokens;
    private final TransactionTemplate transactions;

    GoogleAuthController(GoogleIdentityVerifier google, GoogleChallenges challenges, GoogleIdentityMapper identities,
                         UserMapper users, PasswordEncoder passwords, JwtEncoder tokens, TransactionTemplate transactions) {
        this.transactions = transactions;
        this.google = google;
        this.challenges = challenges;
        this.identities = identities;
        this.users = users;
        this.passwords = passwords;
        this.tokens = tokens;
    }

    record Config(String clientId) {}
    record Challenge(String nonce) {
        @Override public String toString() { return "Challenge[redacted]"; }
    }
    record Credentials(String credential, String password) {
        @Override public String toString() { return "Credentials[redacted]"; }
    }

    @GetMapping("/config")
    Config config() { return new Config(google.clientId()); }

    private void checkRequest(String header) {
        google.requireEnabled();
        if (!"1".equals(header)) throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
    }

    @PostMapping("/challenge")
    Challenge challenge(@RequestHeader(value = "X-Career-Google", required = false) String header,
                        @CookieValue(value = COOKIE, required = false) String previous,
                        HttpServletRequest request, HttpServletResponse response) {
        checkRequest(header);
        var entry = challenges.start(previous);
        var cookie = ResponseCookie.from(COOKIE, entry.browser()).httpOnly(true)
                .secure(request.isSecure()).sameSite("Strict").path("/api/auth/google")
                .maxAge(GoogleChallenges.TTL).build();
        response.addHeader(HttpHeaders.SET_COOKIE, cookie.toString());
        return new Challenge(entry.nonce());
    }

    @PostMapping
    AuthController.LoginResponse login(@RequestHeader(value = "X-Career-Google", required = false) String header,
                                       @CookieValue(value = COOKIE, required = false) String browser,
                                       @RequestBody Credentials body) {
        checkRequest(header);
        var identity = google.verify(body.credential(), challenges.consume(browser));
        Long owner = identities.owner(identity.subject());
        if (owner == null) owner = register(identity);
        var user = users.findById(owner);
        if (user == null) throw GoogleIdentityVerifier.denied();
        return AuthController.issueLogin(tokens, user);
    }

    private Long register(GoogleIdentityVerifier.Identity identity) {
        if (identity.email() == null) throw GoogleIdentityVerifier.denied();
        String email = AuthInput.normalizeEmail(identity.email());
        if (email.length() > 255 || !email.matches("[^@\\s]+@[^@\\s]+")) throw GoogleIdentityVerifier.denied();
        String name = identity.name() == null ? "" : identity.name().strip();
        String displayName = name.isBlank() || name.length() > 50 ? "Google 회원" : name;
        // No shared default password. Only a password reset can establish a local credential.
        String hash = passwords.encode(UUID.randomUUID().toString());
        try {
            return transactions.execute(status -> {
                users.insert(email, hash, displayName);
                var user = users.findByEmail(email);
                if (user == null || identities.link(identity.subject(), user.userId(), user.tokenVersion()) != 1)
                    throw GoogleIdentityVerifier.denied();
                return user.userId();
            });
        } catch (DuplicateKeyException duplicate) {
            // A concurrent signup may have won. Never authenticate by email alone.
            Long owner = identities.owner(identity.subject());
            if (owner != null) return owner;
            throw new ResponseStatusException(HttpStatus.CONFLICT, "기존 계정에서 Google 계정을 먼저 연결해 주세요.");
        }
    }

    @PostMapping("/link")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void link(@AuthenticationPrincipal Jwt jwt,
              @RequestHeader(value = "X-Career-Google", required = false) String header,
              @CookieValue(value = COOKIE, required = false) String browser,
              @RequestBody Credentials body) {
        checkRequest(header);
        String nonce = challenges.consume(browser);
        var user = users.findById(Long.parseLong(jwt.getSubject()));
        if (user == null || !(jwt.getClaims().get(SecurityConfig.VERSION_CLAIM) instanceof Number version)
                || version.longValue() != user.tokenVersion() || body.password() == null || body.password().isBlank()
                || AuthInput.exceedsBcryptLimit(body.password()) || !passwords.matches(body.password(), user.passwordHash())) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "현재 계정과 비밀번호를 확인해 주세요.");
        }
        String subject = google.subject(body.credential(), nonce);
        try {
            if (identities.link(subject, user.userId(), user.tokenVersion()) != 1) throw GoogleIdentityVerifier.denied();
        } catch (DuplicateKeyException duplicate) {
            if (!Long.valueOf(user.userId()).equals(identities.owner(subject))) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "이미 연결된 계정입니다.");
            }
        }
    }

    @ExceptionHandler(DataAccessException.class)
    @ResponseStatus(HttpStatus.SERVICE_UNAVAILABLE)
    void unavailable() { /* Never include SQL parameters or database error text in the response. */ }
}
