package com.ssafy.enterprise.auth;

import java.util.Map;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.MockMvcPrint;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.jackson.databind.ObjectMapper;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@Tag("integration")
@SpringBootTest(properties = "GOOGLE_CLIENT_ID=")
@AutoConfigureMockMvc(print = MockMvcPrint.NONE)
@ActiveProfiles("test")
class GoogleAuthApiTest {
    static final String BASE = "/api/auth/google", HEADER = "X-Career-Google";
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;

    @TestConfiguration
    static class Offline {
        @Bean @Primary GoogleIdentityVerifier localVerification() throws Exception {
            return GoogleIdentityVerifierTest.verifier();
        }
    }

    private String signup(String email) throws Exception {
        var content = json.writeValueAsString(Map.of("email", email, "name", "tester", "password", "account-pass"));
        mvc.perform(post("/api/auth/signup").contentType(MediaType.APPLICATION_JSON).content(content))
                .andExpect(status().isCreated());
        var result = mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON).content(content))
                .andExpect(status().isOk()).andReturn();
        return "Bearer " + json.readTree(result.getResponse().getContentAsByteArray()).get("accessToken").asString();
    }

    private MockHttpServletRequestBuilder exchange(String path, String password) throws Exception {
        var challenge = mvc.perform(post(BASE + "/challenge").secure(true).header(HEADER, "1"))
                .andExpect(status().isOk()).andReturn().getResponse();
        var cookie = challenge.getCookie("career_google_browser");
        assertNotNull(cookie);
        assertTrue(cookie.isHttpOnly() && cookie.getSecure());
        assertEquals("Strict", cookie.getAttribute("SameSite"));
        assertEquals(180, cookie.getMaxAge());
        var nonce = json.readTree(challenge.getContentAsByteArray()).get("nonce").asString();
        String credential = GoogleIdentityVerifierTest.credential(nonce);
        return post(BASE + path).secure(true).cookie(cookie).header(HEADER, "1")
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(password == null ? Map.of("credential", credential)
                        : Map.of("credential", credential, "password", password)));
    }

    @Test
    void requiresHeaderAndBrowserCookie() throws Exception {
        mvc.perform(get(BASE + "/config")).andExpect(status().isOk())
                .andExpect(jsonPath("$.clientId").value(GoogleIdentityVerifierTest.CLIENT));
        mvc.perform(post(BASE + "/challenge")).andExpect(status().isBadRequest());
        mvc.perform(post(BASE).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest());
        mvc.perform(post(BASE).contentType(MediaType.APPLICATION_JSON).header(HEADER, "1")
                .cookie(new Cookie("career_google_browser", "unbound")).content("{}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @org.springframework.transaction.annotation.Transactional
    void firstGoogleExchangeCreatesAccountAndNextExchangeReusesIt() throws Exception {
        var first = mvc.perform(exchange("", null)).andExpect(status().isOk()).andReturn().getResponse();
        var bearer = "Bearer " + json.readTree(first.getContentAsByteArray()).get("accessToken").asString();
        var me = mvc.perform(get("/api/users/me").header("Authorization", bearer))
                .andExpect(status().isOk()).andExpect(jsonPath("$.email").value("google-first@example.com"))
                .andReturn().getResponse();
        var second = mvc.perform(exchange("", null)).andExpect(status().isOk()).andReturn().getResponse();
        var again = "Bearer " + json.readTree(second.getContentAsByteArray()).get("accessToken").asString();
        mvc.perform(get("/api/users/me").header("Authorization", again))
                .andExpect(status().isOk()).andExpect(content().bytes(me.getContentAsByteArray()));
    }

    @Test
    @org.springframework.transaction.annotation.Transactional
    void sameEmailDoesNotLinkWithoutPasswordAndBearerAndGoogleCannotChangeOwner() throws Exception {
        var first = signup("google-first@example.com");
        var other = signup("google-second@example.com");
        mvc.perform(exchange("", null)).andExpect(status().isConflict());
        mvc.perform(exchange("/link", "account-pass")).andExpect(status().isUnauthorized());
        mvc.perform(exchange("/link", "wrong-password").header("Authorization", first))
                .andExpect(status().isUnauthorized());
        mvc.perform(exchange("/link", "account-pass").header("Authorization", first))
                .andExpect(status().isNoContent());
        mvc.perform(exchange("/link", "account-pass").header("Authorization", other))
                .andExpect(status().isConflict());
        var login = exchange("", null);
        var response = mvc.perform(login).andExpect(status().isOk()).andExpect(jsonPath("$.tokenType").value("Bearer"))
                .andExpect(jsonPath("$.expiresIn").value(1800)).andReturn().getResponse();
        mvc.perform(login).andExpect(status().isUnauthorized());
        var bearer = "Bearer " + json.readTree(response.getContentAsByteArray()).get("accessToken").asString();
        mvc.perform(get("/api/users/me").header("Authorization", bearer))
                .andExpect(status().isOk()).andExpect(jsonPath("$.email").value("google-first@example.com"));
        mvc.perform(post("/api/auth/logout").header("Authorization", bearer)).andExpect(status().isNoContent());
        mvc.perform(get("/api/users/me").header("Authorization", bearer)).andExpect(status().isUnauthorized());
        mvc.perform(delete("/api/users/me").header("Authorization", first)).andExpect(status().isNoContent());
        mvc.perform(exchange("", null)).andExpect(status().isUnauthorized());
    }
}
