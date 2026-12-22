package com.ssafy.enterprise.auth;

import java.time.Clock;
import java.time.Instant;
import java.util.Date;
import java.util.List;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.web.server.ResponseStatusException;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class GoogleIdentityVerifierTest {
    static final String CLIENT = "local.apps.googleusercontent.com";
    private static final RSAKey KEY = key();
    private static RSAKey key() {
        try { return new RSAKeyGenerator(2048).generate(); }
        catch (Exception error) { throw new IllegalStateException(error); }
    }

    static GoogleIdentityVerifier verifier() throws Exception {
        return new GoogleIdentityVerifier(CLIENT, NimbusJwtDecoder.withPublicKey(KEY.toRSAPublicKey()).build());
    }

    static JWTClaimsSet.Builder claims(String nonce) {
        return new JWTClaimsSet.Builder().issuer("https://accounts.google.com").audience(CLIENT)
                .subject("google-test-subject").claim("azp", CLIENT).claim("nonce", nonce)
                .claim("email_verified", true).claim("email", "google-first@example.com")
                .issueTime(new Date()).expirationTime(Date.from(Instant.now().plusSeconds(3600)));
    }

    static String sign(JWTClaimsSet.Builder claims, RSAKey key) throws Exception {
        var jwt = new SignedJWT(new JWSHeader(JWSAlgorithm.RS256), claims.build());
        jwt.sign(new RSASSASigner(key));
        return jwt.serialize();
    }

    static String credential(String nonce) throws Exception { return sign(claims(nonce), KEY); }

    static String credential(String nonce, String subject, String email) throws Exception {
        return sign(claims(nonce).subject(subject).claim("email", email).claim("name", "새 회원"), KEY);
    }

    @Test
    void checksSignatureIssuerAudienceAuthorizedPartyTimeSubjectEmailAndNonce() throws Exception {
        var google = verifier();
        assertEquals("google-test-subject", google.verify(credential("test"), "test").subject());
        assertThrows(ResponseStatusException.class, () -> google.verify(sign(claims("test"), key()), "test"));
        for (var claims : List.of(claims("test").issuer("https://other.invalid"),
                claims("test").audience("other"), claims("test").claim("azp", "other"),
                claims("test").audience(List.of(CLIENT, "other")), claims("test").subject(" "),
                claims("test").issueTime(Date.from(Instant.now().plusSeconds(100))),
                claims("test").expirationTime(Date.from(Instant.now().minusSeconds(1))),
                claims("test").claim("email_verified", false), claims("test").claim("email", "missing-at"), claims("different"))) {
            var failure = assertThrows(ResponseStatusException.class, () -> google.verify(sign(claims, KEY), "test"));
            assertEquals(401, failure.getStatusCode().value());
            assertNull(failure.getCause());
        }
    }

    @Test
    void expiresReplacesAndConsumesChallenges() {
        var clock = mock(Clock.class);
        when(clock.instant()).thenReturn(Instant.EPOCH);
        var challenges = new GoogleChallenges(clock);
        var first = challenges.start(null);
        var second = challenges.start(first.browser());
        assertThrows(ResponseStatusException.class, () -> challenges.consume(first.browser()));
        assertEquals(second.nonce(), challenges.consume(second.browser()));
        assertThrows(ResponseStatusException.class, () -> challenges.consume(second.browser()));
        var expired = challenges.start(null);
        when(clock.instant()).thenReturn(Instant.EPOCH.plus(GoogleChallenges.TTL));
        assertThrows(ResponseStatusException.class, () -> challenges.consume(expired.browser()));
    }

    @Test
    void signupConfirmationIsSeparateSingleUseAndExpires() {
        var clock = mock(Clock.class);
        when(clock.instant()).thenReturn(Instant.EPOCH);
        var challenges = new GoogleChallenges(clock);
        var identity = new GoogleIdentityVerifier.Identity("id", "new@example.test", "회원");
        var nonce = challenges.start(null);
        assertThrows(ResponseStatusException.class, () -> challenges.confirm(nonce.browser(), nonce.nonce()));
        var pending = challenges.prepareSignup(null, identity);
        assertThrows(ResponseStatusException.class, () -> challenges.consume(pending.browser()));
        var wrong = challenges.prepareSignup(null, identity);
        assertThrows(ResponseStatusException.class, () -> challenges.confirm(wrong.browser(), "invalid"));
        var expired = challenges.prepareSignup(null, identity);
        when(clock.instant()).thenReturn(Instant.EPOCH.plus(GoogleChallenges.TTL));
        assertThrows(ResponseStatusException.class, () -> challenges.confirm(expired.browser(), expired.nonce()));
    }

    @Test
    void noClientIdDisablesTheExchange() {
        var google = new GoogleIdentityVerifier(new MockEnvironment());
        assertNull(google.clientId());
        assertEquals(503, assertThrows(ResponseStatusException.class, google::requireEnabled).getStatusCode().value());
    }
}
