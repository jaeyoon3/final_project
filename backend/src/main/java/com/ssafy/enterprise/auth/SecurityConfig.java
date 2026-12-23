package com.ssafy.enterprise.auth;

import java.time.Instant;
import java.util.Base64;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;

import com.nimbusds.jose.jwk.source.ImmutableSecret;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.security.web.SecurityFilterChain;

/** API의 접근 규칙과 JWT 발급·검증에 사용하는 구성 요소를 정의한다. */
@Configuration
class SecurityConfig {

    static final String ISSUER = "career";
    static final String VERSION_CLAIM = "token_version";

    @Bean
    @ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
    SecurityFilterChain bApiSecurity(HttpSecurity http) throws Exception {
        // 비밀번호를 잊은 회원도 로그인 없이 재설정 링크를 요청하고 사용할 수 있다.
        // 클라이언트는 세션 쿠키 대신 Authorization 헤더로 JWT를 전달하고, 서버는 세션을 만들지 않는다.
        return http.securityMatcher("/api/auth/**", "/api/users/me", "/api/users/me/**", "/api/documents", "/api/documents/**",
                        "/api/v1/applications", "/api/v1/applications/**", "/api/v1/guides/*",
                        "/api/v1/companies/*/disclosures/changes/interpret",
                        "/api/v1/companies/*/disclosures/changes/deep",
                        "/api/v1/companies/*/disclosures/brief")
                .csrf(AbstractHttpConfigurer::disable)
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(requests -> requests
                        .requestMatchers(HttpMethod.GET, "/api/auth/google/config",
                                "/api/v1/companies/*/disclosures/changes/interpret",
                                "/api/v1/companies/*/disclosures/changes/deep",
                                "/api/v1/companies/*/disclosures/brief").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/auth/google/challenge", "/api/auth/google",
                                "/api/auth/google/signup").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/auth/signup", "/api/auth/login",
                                "/api/auth/password-reset-requests", "/api/auth/password-resets").permitAll()
                        .anyRequest().authenticated())
                .oauth2ResourceServer(server -> server.jwt(Customizer.withDefaults()))
                .build();
    }

    @Bean
    PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    SecretKey jwtKey(Environment environment) {
        // 서명 키는 실행 환경에서 읽는다. HS256에 필요한 최소 길이는 Base64를 풀어낸 뒤 검사한다.
        byte[] key = Base64.getDecoder().decode(environment.getRequiredProperty("app.auth.jwt-secret"));
        if (key.length < 32) {
            throw new IllegalArgumentException("JWT_SECRET_BASE64에는 32바이트 이상의 키를 사용해야 합니다.");
        }
        return new SecretKeySpec(key, "HmacSHA256");
    }

    @Bean
    JwtEncoder jwtEncoder(SecretKey key) {
        return new NimbusJwtEncoder(new ImmutableSecret<>(key));
    }

    @Bean
    JwtDecoder jwtDecoder(SecretKey key, UserMapper users) {
        NimbusJwtDecoder decoder = NimbusJwtDecoder.withSecretKey(key).build();
        var standardValidator = JwtValidators.createDefaultWithIssuer(ISSUER);
        decoder.setJwtValidator(jwt -> {
            // 서명은 디코더가 먼저 확인한다. 발급자·유효 기간 검증이 성공한 토큰만 DB에서 확인한다.
            var validation = standardValidator.validate(jwt);
            if (validation.hasErrors()) {
                return validation;
            }
            String tokenId = jwt.getId();
            if (tokenId == null || tokenId.isBlank() || jwt.getExpiresAt() == null
                    || !jwt.getExpiresAt().isAfter(Instant.now())) {
                return invalidToken();
            }
            long userId;
            try {
                userId = Long.parseLong(jwt.getSubject());
            } catch (NumberFormatException exception) {
                return invalidToken();
            }
            // 도입 전에 발급된 JWT는 버전 0으로 보고, 첫 재설정부터 모든 이전 로그인을 거절한다.
            Object version = jwt.getClaims().getOrDefault(VERSION_CLAIM, 0L);
            return version instanceof Number number && users.countActiveAccess(userId, tokenId, number.longValue()) == 1
                    ? OAuth2TokenValidatorResult.success() : invalidToken();
        });
        return decoder;
    }

    private OAuth2TokenValidatorResult invalidToken() {
        return OAuth2TokenValidatorResult.failure(new OAuth2Error("invalid_token", "유효하지 않은 로그인입니다.", null));
    }
}
