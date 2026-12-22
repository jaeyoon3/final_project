package com.ssafy.enterprise.auth;

import java.time.Instant;
import java.util.List;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.env.Environment;
import org.springframework.http.HttpStatus;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.server.ResponseStatusException;

/** Google tokens are accepted only for this exchange, never as application bearer tokens. */
@Component
class GoogleIdentityVerifier {
    private final String clientId;
    private final JwtDecoder decoder;

    @Autowired
    GoogleIdentityVerifier(Environment environment) {
        this(environment.getProperty("GOOGLE_CLIENT_ID", "").strip(), null);
    }

    GoogleIdentityVerifier(String clientId, JwtDecoder localDecoder) {
        this.clientId = clientId.isBlank() ? null : clientId;
        this.decoder = this.clientId == null ? null : localDecoder != null ? localDecoder : googleDecoder();
    }

    private static JwtDecoder googleDecoder() {
        var requests = new SimpleClientHttpRequestFactory();
        requests.setConnectTimeout(3000);
        requests.setReadTimeout(5000);
        return NimbusJwtDecoder.withJwkSetUri("https://www.googleapis.com/oauth2/v3/certs")
                .jwsAlgorithm(SignatureAlgorithm.RS256)
                .restOperations(new RestTemplate(requests)).build();
    }

    String clientId() { return clientId; }

    void requireEnabled() {
        if (clientId == null) throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE);
    }

    record Identity(String subject, String email, String name) {
        @Override public String toString() { return "Identity[redacted]"; }
    }

    Identity verify(String credential, String nonce) {
        requireEnabled();
        if (credential == null || credential.isBlank() || credential.length() > 8192 || nonce == null) throw denied();
        try {
            var jwt = decoder.decode(credential);
            var claims = jwt.getClaims();
            var now = Instant.now();
            var issuer = jwt.getClaimAsString("iss");
            if (("https://accounts.google.com".equals(issuer) || "accounts.google.com".equals(issuer))
                    && List.of(clientId).equals(jwt.getAudience())
                    && (!claims.containsKey("azp") || clientId.equals(claims.get("azp")))
                    && jwt.getExpiresAt() != null && jwt.getExpiresAt().isAfter(now)
                    && jwt.getIssuedAt() != null && !jwt.getIssuedAt().isAfter(now.plusSeconds(30))
                    && jwt.getIssuedAt().isAfter(now.minusSeconds(240))
                    && jwt.getExpiresAt().isAfter(jwt.getIssuedAt())
                    && (jwt.getNotBefore() == null || !jwt.getNotBefore().isAfter(now))
                    && nonce.equals(claims.get("nonce"))
                    && Boolean.TRUE.equals(claims.get("email_verified"))
                    && claims.get("email") instanceof String email && email.length() <= 255
                    && email.matches("[^@\\s]+@[^@\\s]+")
                    && claims.get("sub") instanceof String subject && subject.matches("[!-~]{1,255}")) {
                String name = claims.get("name") instanceof String value ? value.strip() : "";
                return new Identity(subject, AuthInput.normalizeEmail(email), name.length() <= 50 ? name : "");
            }
        } catch (RuntimeException invalid) {
            // Parsing and verifier exceptions can contain provider data or the original input.
            throw denied();
        }
        throw denied();
    }

    static ResponseStatusException denied() {
        return new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Google 인증을 다시 진행해 주세요.");
    }
}
