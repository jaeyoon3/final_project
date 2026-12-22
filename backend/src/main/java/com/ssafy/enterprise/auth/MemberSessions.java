package com.ssafy.enterprise.auth;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/** The same lifetime applies to password login, linked Google accounts and explicit renewal. */
@Service
class MemberSessions {
    private final UserMapper users;
    private final PasswordResetMapper resets;
    private final RevokedTokenMapper revoked;
    private final PasswordEncoder passwords;
    private final JwtEncoder tokens;
    private final long lifetime;

    MemberSessions(UserMapper users, PasswordResetMapper resets, RevokedTokenMapper revoked,
                   PasswordEncoder passwords, JwtEncoder tokens,
                   @Value("${app.auth.access-token-ttl-seconds:3600}") long lifetime) {
        if (lifetime < 1 || lifetime > 3600) {
            throw new IllegalArgumentException("JWT_ACCESS_TOKEN_TTL_SECONDS must be between 1 and 3600 seconds inclusive.");
        }
        this.users = users;
        this.resets = resets;
        this.revoked = revoked;
        this.passwords = passwords;
        this.tokens = tokens;
        this.lifetime = lifetime;
    }

    AuthController.LoginResponse issue(UserMapper.User user) {
        Instant now = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        Instant expires = now.plusSeconds(lifetime);
        var claims = JwtClaimsSet.builder().issuer(SecurityConfig.ISSUER)
                .subject(Long.toString(user.userId())).claim(SecurityConfig.VERSION_CLAIM, user.tokenVersion())
                .id(UUID.randomUUID().toString()).issuedAt(now).expiresAt(expires).build();
        var parameters = JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims);
        return new AuthController.LoginResponse(tokens.encode(parameters).getTokenValue(), "Bearer", lifetime, expires.toString());
    }

    @Transactional
    public AuthController.LoginResponse extend(Jwt jwt) {
        var user = lockCurrent(jwt);
        revoked.deleteExpired(Instant.now());
        try {
            revoked.revoke(jwt.getId(), jwt.getExpiresAt());
        } catch (DuplicateKeyException alreadyRevoked) {
            throw unauthorized();
        }
        // Encoding failure rolls back revocation. A delayed request cannot renew an expired token.
        if (!jwt.getExpiresAt().isAfter(Instant.now())) throw unauthorized();
        return issue(user);
    }

    @Transactional
    public void changePassword(Jwt jwt, String current, String replacement) {
        AuthInput.checkPasswordLength(replacement);
        var user = lockCurrent(jwt);
        if (!user.hasPassword() || AuthInput.exceedsBcryptLimit(current) || !passwords.matches(current, user.passwordHash())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "현재 비밀번호가 일치하지 않습니다.");
        }
        if (current.equals(replacement)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "현재와 다른 비밀번호를 입력해 주세요.");
        }
        // This update also increments token_version. Invalidate outstanding recovery links atomically.
        if (users.resetPassword(user.userId(), passwords.encode(replacement)) != 1) throw unauthorized();
        resets.invalidateOthers(user.userId(), LocalDateTime.now(ZoneOffset.UTC));
    }

    private UserMapper.User lockCurrent(Jwt jwt) {
        long id = Long.parseLong(jwt.getSubject());
        if (resets.lockActiveUser(id) == null) throw unauthorized();
        Object version = jwt.getClaims().getOrDefault(SecurityConfig.VERSION_CLAIM, 0L);
        if (!(version instanceof Number number) || jwt.getExpiresAt() == null
                || !jwt.getExpiresAt().isAfter(Instant.now())
                || users.countActiveAccess(id, jwt.getId(), number.longValue()) != 1) throw unauthorized();
        var user = users.findById(id);
        if (user == null || user.tokenVersion() != number.longValue()) throw unauthorized();
        return user;
    }

    private ResponseStatusException unauthorized() {
        return new ResponseStatusException(HttpStatus.UNAUTHORIZED, "다시 로그인해 주세요.");
    }
}
