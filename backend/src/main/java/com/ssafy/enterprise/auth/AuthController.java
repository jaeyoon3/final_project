package com.ssafy.enterprise.auth;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/**
 * 회원가입, 로그인, 내 정보 조회 요청을 처리한다.
 * 비밀번호 검증은 PasswordEncoder에, 회원 데이터 조회 및 저장은 UserMapper에 위임한다.
 */
@RestController
class AuthController {

    private static final Duration TOKEN_TTL = Duration.ofMinutes(30);

    private final UserMapper users;
    private final PasswordEncoder passwords;
    private final JwtEncoder tokens;
    private final RevokedTokenMapper revokedTokens;

    AuthController(UserMapper users, PasswordEncoder passwords, JwtEncoder tokens, RevokedTokenMapper revokedTokens) {
        this.users = users;
        this.passwords = passwords;
        this.tokens = tokens;
        this.revokedTokens = revokedTokens;
    }

    /** 회원을 등록한다. 데이터베이스에는 평문 비밀번호 대신 해시만 저장한다. */
    @PostMapping("/api/auth/signup")
    @ResponseStatus(HttpStatus.CREATED)
    void signup(@Valid @RequestBody SignupRequest request) {
        AuthInput.checkPasswordLength(request.password());
        try {
            // 가입 요청이 동시에 들어와도 DB의 고유 제약이 중복 이메일을 막는다.
            users.insert(AuthInput.normalizeEmail(request.email()), passwords.encode(request.password()),
                    request.name().strip());
        } catch (DuplicateKeyException exception) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "이미 가입된 이메일입니다.");
        }
    }

    /** 가입한 회원의 비밀번호를 검증하고 이후 요청에 사용할 액세스 토큰을 발급한다. */
    @PostMapping("/api/auth/login")
    LoginResponse login(@Valid @RequestBody LoginRequest request) {
        UserMapper.User user = users.findByEmail(AuthInput.normalizeEmail(request.email()));
        if (user == null || AuthInput.exceedsBcryptLimit(request.password())
                || !passwords.matches(request.password(), user.passwordHash())) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "이메일 또는 비밀번호가 올바르지 않습니다.");
        }

        return issueLogin(tokens, user);
    }

    static LoginResponse issueLogin(JwtEncoder tokens, UserMapper.User user) {
        // 토큰의 subject에는 서버에서 확인한 회원 ID만 넣는다. 문서 API도 이 값을 소유자 ID로 사용한다.
        // JWT는 서명되더라도 내부 내용을 읽을 수 있으므로 비밀번호나 비밀번호 해시는 넣지 않는다.
        Instant now = Instant.now();
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer(SecurityConfig.ISSUER)
                .subject(Long.toString(user.userId()))
                .claim(SecurityConfig.VERSION_CLAIM, user.tokenVersion())
                // 각각의 로그인에 ID를 부여해 한 토큰만 로그아웃해도 다른 기기는 그대로 이용할 수 있게 한다.
                .id(UUID.randomUUID().toString())
                .issuedAt(now)
                .expiresAt(now.plus(TOKEN_TTL))
                .build();
        JwtEncoderParameters parameters = JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims);
        return new LoginResponse(tokens.encode(parameters).getTokenValue(), "Bearer", TOKEN_TTL.toSeconds());
    }

    /** 인증 필터가 검증한 토큰의 회원 ID로 현재 회원 정보를 다시 조회한다. */
    @GetMapping("/api/users/me")
    UserResponse me(@AuthenticationPrincipal Jwt jwt) {
        UserMapper.User user = users.findById(Long.parseLong(jwt.getSubject()));
        if (user == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        }
        return new UserResponse(user.userId(), user.email(), user.name());
    }

    @PatchMapping("/api/users/me")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void updateMe(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody UpdateProfileRequest request) {
        // 변경 대상은 로그인한 본인이다. 현재 수정 가능 항목은 표시 이름이다.
        users.updateName(Long.parseLong(jwt.getSubject()), request.name().strip());
    }

    @PostMapping("/api/auth/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void logout(@AuthenticationPrincipal Jwt jwt) {
        revokedTokens.deleteExpired(Instant.now());
        try {
            revokedTokens.revoke(jwt.getId(), jwt.getExpiresAt());
        } catch (DuplicateKeyException exception) {
            // 같은 토큰의 로그아웃 요청이 동시에 검증됐다면 먼저 처리된 요청의 기록을 그대로 사용한다.
        }
    }

    @DeleteMapping("/api/users/me")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void deactivateMe(@AuthenticationPrincipal Jwt jwt) {
        // 계정 접근을 막되, 연결 데이터 처리 정책이 정해질 때까지 기존 PDF와 지원 기록을 보존한다.
        users.deactivate(Long.parseLong(jwt.getSubject()));
    }

    record SignupRequest(@NotBlank @Email @Size(max = 255) String email,
                         @NotBlank @Size(min = 8, max = 72) String password,
                         @NotBlank @Size(max = 50) String name) {
    }

    record LoginRequest(@NotBlank @Email @Size(max = 255) String email,
                        @NotBlank @Size(max = 72) String password) {
    }

    record UpdateProfileRequest(@NotBlank @Size(max = 50) String name) {
    }

    record LoginResponse(String accessToken, String tokenType, long expiresIn) {
        @Override public String toString() { return "LoginResponse[redacted]"; }
    }

    /** 화면에 필요한 회원 정보만 담는다. UserMapper의 내부 회원 데이터와 구분한다. */
    record UserResponse(long userId, String email, String name) {
    }
}
