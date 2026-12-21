package com.ssafy.enterprise.auth;

import java.time.Instant;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.web.server.ResponseStatusException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

class MemberSessionsTest {
    private final UserMapper users = mock(UserMapper.class);
    private final PasswordResetMapper resets = mock(PasswordResetMapper.class);
    private final RevokedTokenMapper revoked = mock(RevokedTokenMapper.class);
    private final PasswordEncoder passwords = mock(PasswordEncoder.class);
    private final JwtEncoder encoder = mock(JwtEncoder.class);
    private final MemberSessions sessions = new MemberSessions(users, resets, revoked, passwords, encoder, 1200);

    @Test
    void appliesTheConfiguredLifetimeAndDoesNotExposeTheHash() {
        when(encoder.encode(any())).thenReturn(token());
        var response = sessions.issue(new UserMapper.User(7L, "member@example.com", "name", "private-hash", 4L));
        var parameters = ArgumentCaptor.forClass(JwtEncoderParameters.class);
        verify(encoder).encode(parameters.capture());
        var claims = parameters.getValue().getClaims();
        assertThat(claims.getSubject()).isEqualTo("7");
        assertThat(claims.getClaims()).doesNotContainValue("private-hash");
        assertThat(claims.getExpiresAt()).isEqualTo(claims.getIssuedAt().plusSeconds(1200));
        assertThat(response.expiresIn()).isEqualTo(1200L);
        assertThat(response.expiresAt()).isEqualTo(claims.getExpiresAt().toString());
        for (long seconds : new long[]{1, 3600}) {
            var boundary = new MemberSessions(users, resets, revoked, passwords, encoder, seconds);
            assertThat(boundary.issue(new UserMapper.User(7L, "member@example.com", "name", "private-hash", 4L))
                    .expiresIn()).isEqualTo(seconds);
        }
        for (long seconds : new long[]{-1, 0, 3601, Long.MAX_VALUE}) {
            assertThatThrownBy(() -> new MemberSessions(users, resets, revoked, passwords, encoder, seconds))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("JWT_ACCESS_TOKEN_TTL_SECONDS").hasMessageContaining("1 and 3600");
        }
    }

    @Test
    void rejectsAStaleLoginAfterWaitingForTheMemberLock() {
        when(resets.lockActiveUser(7L)).thenReturn(7L);
        when(users.countActiveAccess(7L, "old", 4L)).thenReturn(0);
        assertThatThrownBy(() -> sessions.extend(token())).isInstanceOf(ResponseStatusException.class);
        assertThatThrownBy(() -> sessions.changePassword(token(), "current-password", "replacement"))
                .isInstanceOf(ResponseStatusException.class);
        verifyNoInteractions(revoked, encoder, passwords);
    }

    private Jwt token() {
        return Jwt.withTokenValue("test-only").header("alg", "HS256").subject("7").claim("jti", "old")
                .claim(SecurityConfig.VERSION_CLAIM, 4L).expiresAt(Instant.now().plusSeconds(90)).build();
    }
}
