package com.ssafy.enterprise.auth;

import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jwt.Jwt;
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
    private final MemberSessions sessions;

    GoogleAuthController(GoogleIdentityVerifier google, GoogleChallenges challenges, GoogleIdentityMapper identities,
                         UserMapper users, PasswordEncoder passwords, MemberSessions sessions) {
        this.google = google;
        this.challenges = challenges;
        this.identities = identities;
        this.users = users;
        this.passwords = passwords;
        this.sessions = sessions;
    }

    record Config(String clientId) {}
    record Challenge(String nonce) {
        @Override public String toString() { return "Challenge[redacted]"; }
    }
    record Credentials(String credential, String password) {
        @Override public String toString() { return "Credentials[redacted]"; }
    }

    record SignupOffer(String signupToken, String email, String name) {
        @Override public String toString() { return "SignupOffer[redacted]"; }
    }
    record Confirmation(@NotBlank @Size(max = 64) String signupToken, @NotBlank @Size(max = 50) String name) {
        @Override public String toString() { return "Confirmation[redacted]"; }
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
        bind(entry, request, response);
        return new Challenge(entry.nonce());
    }

    private void bind(GoogleChallenges.Entry entry, HttpServletRequest request, HttpServletResponse response) {
        var cookie = ResponseCookie.from(COOKIE, entry.browser()).httpOnly(true)
                .secure(request.isSecure()).sameSite("Strict").path("/api/auth/google")
                .maxAge(GoogleChallenges.TTL).build();
        response.addHeader(HttpHeaders.SET_COOKIE, cookie.toString());
    }

    @PostMapping
    @ApiResponse(responseCode = "200", description = "연결된 계정 로그인",
            content = @Content(schema = @Schema(implementation = AuthController.LoginResponse.class)))
    @ApiResponse(responseCode = "202", description = "신규 가입 확인 필요",
            content = @Content(schema = @Schema(implementation = SignupOffer.class)))
    @ApiResponse(responseCode = "409", description = "기존 계정 로그인 후 연결 필요")
    ResponseEntity<?> login(@RequestHeader(value = "X-Career-Google", required = false) String header,
                            @CookieValue(value = COOKIE, required = false) String browser,
                            @RequestBody Credentials body, HttpServletRequest request, HttpServletResponse response) {
        checkRequest(header);
        var identity = google.verify(body.credential(), challenges.consume(browser));
        Long owner = identities.owner(identity.subject());
        if (owner == null) {
            if (users.emailExists(identity.email())) throw existingMember();
            var pending = challenges.prepareSignup(browser, identity);
            bind(pending, request, response);
            return ResponseEntity.accepted().body(new SignupOffer(pending.nonce(), identity.email(), identity.name()));
        }
        var user = users.findById(owner);
        if (user == null) throw GoogleIdentityVerifier.denied();
        return ResponseEntity.ok(sessions.issue(user));
    }

    @PostMapping("/signup")
    @Transactional
    public AuthController.LoginResponse signup(@RequestHeader(value = "X-Career-Google", required = false) String header,
                                               @CookieValue(value = COOKIE, required = false) String browser,
                                               @Valid @RequestBody Confirmation body) {
        checkRequest(header);
        var identity = challenges.confirm(browser, body.signupToken());
        // Unique constraints arbitrate concurrent signups. Never attach a subject to an existing user here.
        try {
            users.insert(identity.email(), UserMapper.NO_PASSWORD, body.name().strip());
            var user = users.findByEmail(identity.email());
            if (user == null || identities.link(identity.subject(), user.userId(), user.tokenVersion()) != 1) {
                throw existingMember();
            }
            return sessions.issue(user);
        } catch (DuplicateKeyException duplicate) {
            throw existingMember();
        }
    }

    private ResponseStatusException existingMember() {
        return new ResponseStatusException(HttpStatus.CONFLICT, "기존 계정에서 Google 계정을 먼저 연결해 주세요.");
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
                || version.longValue() != user.tokenVersion() || !user.hasPassword()
                || body.password() == null || body.password().isBlank()
                || AuthInput.exceedsBcryptLimit(body.password()) || !passwords.matches(body.password(), user.passwordHash())) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "현재 계정과 비밀번호를 확인해 주세요.");
        }
        String subject = google.verify(body.credential(), nonce).subject();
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
