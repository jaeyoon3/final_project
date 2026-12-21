package com.ssafy.enterprise.auth;

import java.time.Instant;
import java.time.LocalDateTime;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.MockMvcPrint;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@Tag("integration")
@SpringBootTest
@ActiveProfiles("test")
@AutoConfigureMockMvc(print = MockMvcPrint.NONE)
class MemberSessionApiTest {
    private static final String EXTEND = "/api/auth/extend", ME = "/api/users/me";
    private static final String PASSWORD = "account-password";
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired JdbcTemplate jdbc;
    @Autowired JwtDecoder decoder;
    @Autowired JwtEncoder encoder;

    @Test
    void rotatesOnlyTheCallingSessionAndExposesExactExpirationAcrossReloads() throws Exception {
        var email = "session-rotation@example.com";
        var login = signup(email);
        var token = login.path("accessToken").asString();
        var claims = decoder.decode(token);
        var bearer = "Bearer " + token;
        assertThat(login.path("expiresIn").asLong()).isEqualTo(3600);
        assertThat(Instant.parse(login.path("expiresAt").asString())).isEqualTo(claims.getExpiresAt());
        assertThat(claims.getIssuedAt().plusSeconds(3600)).isEqualTo(claims.getExpiresAt());
        String other = bearer(read(login(email, PASSWORD)));
        for (int attempt = 0; attempt < 2; attempt++) {
            mvc.perform(get(ME).header("Authorization", bearer)).andExpect(status().isOk())
                    .andExpect(jsonPath("$.expiresAt").value(claims.getExpiresAt().toString()));
        }
        mvc.perform(post(EXTEND)).andExpect(status().isUnauthorized());
        var next = read(mvc.perform(post(EXTEND).header("Authorization", bearer)));
        var renewed = decoder.decode(next.path("accessToken").asString());
        assertThat(renewed.getSubject()).isEqualTo(claims.getSubject());
        assertThat(renewed.getId()).isNotEqualTo(claims.getId());
        assertThat(renewed.getExpiresAt()).isEqualTo(renewed.getIssuedAt().plusSeconds(3600));
        mvc.perform(post(EXTEND).header("Authorization", bearer)).andExpect(status().isUnauthorized());
        mvc.perform(get(ME).header("Authorization", bearer)).andExpect(status().isUnauthorized());
        mvc.perform(get(ME).header("Authorization", other)).andExpect(status().isOk());
        mvc.perform(get(ME).header("Authorization", bearer(next))).andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value(email));
        mvc.perform(post("/api/auth/logout").header("Authorization", bearer(next))).andExpect(status().isNoContent());
        mvc.perform(post(EXTEND).header("Authorization", bearer(next))).andExpect(status().isUnauthorized());
    }

    @Test
    void refusesEvenJustExpiredTokensInsteadOfApplyingClockSkewToRenewal() throws Exception {
        var member = signup("expired-session@example.com");
        String subject = decoder.decode(member.path("accessToken").asString()).getSubject();
        var claims = JwtClaimsSet.builder().issuer(SecurityConfig.ISSUER).subject(subject)
                .claim(SecurityConfig.VERSION_CLAIM, 0L).id(UUID.randomUUID().toString())
                .issuedAt(Instant.now().minusSeconds(3601)).expiresAt(Instant.now().minusSeconds(1)).build();
        var expired = encoder.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims));
        mvc.perform(post(EXTEND).header("Authorization", "Bearer " + expired.getTokenValue()))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void requiresTheCurrentPasswordAndInvalidatesOnlyTheOwnersTokensAndResetLinks() throws Exception {
        var email = "change-session@example.com";
        var first = bearer(signup(email));
        var second = bearer(read(login(email, PASSWORD)));
        var someone = bearer(signup("another-session@example.com"));
        var owner = jdbc.queryForObject("SELECT user_id FROM users WHERE email=?", Long.class, email);
        jdbc.update("INSERT INTO password_reset(token_hash,user_id,expires_at) VALUES(?,?,?)",
                new byte[32], owner, LocalDateTime.now().plusDays(1));
        mvc.perform(patch(ME + "/password").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isUnauthorized());
        change(first, "wrong-password", "new-password").andExpect(status().isForbidden());
        change(first, PASSWORD, "short").andExpect(status().isBadRequest());
        change(first, PASSWORD, PASSWORD).andExpect(status().isBadRequest());
        change(first, PASSWORD, "가".repeat(25)).andExpect(status().isBadRequest());
        assertThat(jdbc.queryForObject("SELECT token_version FROM users WHERE user_id=?", Long.class, owner)).isZero();
        change(first, PASSWORD, "new-password").andExpect(status().isNoContent());
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM password_reset WHERE user_id=? AND used_at IS NULL",
                Integer.class, owner)).isZero();
        for (String old : new String[]{first, second}) {
            mvc.perform(get(ME).header("Authorization", old)).andExpect(status().isUnauthorized());
            mvc.perform(post(EXTEND).header("Authorization", old)).andExpect(status().isUnauthorized());
        }
        mvc.perform(get(ME).header("Authorization", someone)).andExpect(status().isOk());
        login(email, PASSWORD).andExpect(status().isUnauthorized());
        login(email, "new-password").andExpect(status().isOk());
        login("another-session@example.com", PASSWORD).andExpect(status().isOk());
    }

    private ResultActions change(String token, String current, String replacement) throws Exception {
        return mvc.perform(patch(ME + "/password").header("Authorization", token).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("currentPassword", current, "newPassword", replacement))));
    }

    private JsonNode signup(String email) throws Exception {
        mvc.perform(post("/api/auth/signup").contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("name", "회원", "email", email, "password", PASSWORD))))
                .andExpect(status().isCreated());
        return read(login(email, PASSWORD));
    }

    private ResultActions login(String email, String password) throws Exception {
        return mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("email", email, "password", password))));
    }

    private JsonNode read(ResultActions result) throws Exception {
        return json.readTree(result.andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray());
    }

    private String bearer(JsonNode response) { return "Bearer " + response.path("accessToken").asString(); }
}
