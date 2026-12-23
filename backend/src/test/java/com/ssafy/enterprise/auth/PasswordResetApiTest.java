package com.ssafy.enterprise.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.List;
import java.util.Map;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.ObjectMapper;

@Tag("integration")
@SpringBootTest(properties = {
        "spring.mail.host=localhost",
        "app.auth.mail-from=career@example.com",
        "app.auth.reset-url=https://career.example.com/reset-password.html"
})
@AutoConfigureMockMvc
@ActiveProfiles("test")
class PasswordResetApiTest {

    private static final String OLD_PASSWORD = "old-password";
    private static final String NEW_PASSWORD = "new-password";
    private final BlockingQueue<SimpleMailMessage> inbox = new LinkedBlockingQueue<>();

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired JdbcTemplate db;
    @MockitoBean JavaMailSender mail;

    @Test
    void showsServiceNameOnResetPageAndApiDocumentation() throws Exception {
        var page = mvc.perform(get("/reset-password.html")).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertThat(page).contains("<title>비밀번호 재설정 | JOB초투성이</title>", "<span>JOB초</span>투성이</small>");
        var spec = mvc.perform(get("/v3/api-docs")).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsByteArray();
        assertThat(json.readTree(spec).path("info").path("title").asString()).isEqualTo("JOB초투성이 API");
    }

    @BeforeEach
    void captureMail() {
        // 실제 주소로 발송하지 않고 메일 본문에 들어간 링크로 API를 호출한다.
        doAnswer(call -> {
            inbox.add(call.getArgument(0));
            return null;
        }).when(mail).send(any(SimpleMailMessage.class));
    }

    @Test
    void changesPasswordOnceAndRevokesEverySessionForOnlyThisMember() throws Exception {
        String email = "reset@example.com";
        signup(email);
        signup("different@example.com");
        String first = login(email);
        String second = login(email);
        String other = login("different@example.com");

        String token = requestLink(email);
        byte[] expected = MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.US_ASCII));
        assertThat(db.queryForObject("SELECT COUNT(*) FROM password_reset WHERE token_hash = ?", Integer.class, expected))
                .isEqualTo(1);
        String another = requestLink(email);

        reset(token, NEW_PASSWORD).andExpect(status().isNoContent());
        reset(token, "another-password").andExpect(status().isBadRequest());
        reset(another, "another-password").andExpect(status().isBadRequest());
        signIn(email, OLD_PASSWORD).andExpect(status().isUnauthorized());
        signIn(email, NEW_PASSWORD).andExpect(status().isOk());
        for (String bearer : new String[]{first, second}) {
            mvc.perform(get("/api/users/me").header(HttpHeaders.AUTHORIZATION, bearer))
                    .andExpect(status().isUnauthorized());
        }
        mvc.perform(get("/api/users/me").header(HttpHeaders.AUTHORIZATION, other)).andExpect(status().isOk());
    }

    @Test
    void rejectsInvalidExpiredAndDeactivatedLinksWithoutChangingPassword() throws Exception {
        String email = "expired@example.com";
        signup(email);
        reset("a".repeat(43), NEW_PASSWORD).andExpect(status().isBadRequest());
        String token = requestLink(email);
        db.update("""
                UPDATE password_reset SET expires_at = '2000-01-01 00:00:00'
                WHERE user_id = (SELECT user_id FROM users WHERE email = ?)
                """, email);
        reset(token, NEW_PASSWORD).andExpect(status().isBadRequest());
        String valid = requestLink(email);
        mvc.perform(delete("/api/users/me").header(HttpHeaders.AUTHORIZATION, login(email)))
                .andExpect(status().isNoContent());
        reset(valid, NEW_PASSWORD).andExpect(status().isBadRequest());
        request(email).andExpect(status().isAccepted());
        request("missing@example.com").andExpect(status().isAccepted());
        assertThat(inbox.poll(300, TimeUnit.MILLISECONDS)).isNull();
    }

    @Test
    void invalidPasswordDoesNotConsumeTheLink() throws Exception {
        String email = "length@example.com";
        signup(email);
        request("invalid").andExpect(status().isBadRequest());
        String token = requestLink(email);
        reset(token, "short").andExpect(status().isBadRequest());
        reset(token, "가".repeat(25)).andExpect(status().isBadRequest());
        reset(token, NEW_PASSWORD).andExpect(status().isNoContent());
    }

    @Test
    void limitsMailPerAccount() throws Exception {
        String email = "limited@example.com";
        signup(email);
        for (int i = 0; i < 3; i++) {
            requestLink(email);
        }
        request(email).andExpect(status().isAccepted());
        assertThat(inbox.poll(300, TimeUnit.MILLISECONDS)).isNull();
    }

    @Test
    void concurrentSubmissionsCanOnlyChangePasswordOnce() throws Exception {
        String email = "race@example.com";
        signup(email);
        String token = requestLink(email);
        var start = new CountDownLatch(1);
        try (var executor = Executors.newFixedThreadPool(2)) {
            var first = executor.submit(() -> submitAfter(start, token));
            var second = executor.submit(() -> submitAfter(start, token));
            start.countDown();
            assertThat(List.of(first.get(10, TimeUnit.SECONDS), second.get(10, TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder(204, 400);
        }
    }

    private int submitAfter(CountDownLatch start, String token) throws Exception {
        start.await();
        return reset(token, NEW_PASSWORD).andReturn().getResponse().getStatus();
    }

    private String requestLink(String email) throws Exception {
        var response = request(email).andExpect(status().isAccepted()).andReturn().getResponse();
        assertThat(response.getContentAsString()).isEmpty();
        var message = inbox.poll(5, TimeUnit.SECONDS);
        assertThat(message).isNotNull();
        assertThat(message.getTo()).containsExactly(email);
        assertThat(message.getSubject()).isEqualTo("[JOB초투성이] 비밀번호 재설정");
        assertThat(message.getText()).contains("https://career.example.com/reset-password.html#token=");
        return message.getText().split("#token=")[1].lines().findFirst().orElseThrow();
    }

    private void signup(String email) throws Exception {
        postJson("signup", Map.of("email", email, "password", OLD_PASSWORD, "name", "테스트"))
                .andExpect(status().isCreated());
    }

    private String login(String email) throws Exception {
        var response = signIn(email, OLD_PASSWORD).andExpect(status().isOk()).andReturn().getResponse();
        return "Bearer " + json.readTree(response.getContentAsString()).path("accessToken").asString();
    }

    private ResultActions signIn(String email, String password) throws Exception {
        return postJson("login", Map.of("email", email, "password", password));
    }

    private ResultActions request(String email) throws Exception {
        return postJson("password-reset-requests", Map.of("email", email));
    }

    private ResultActions reset(String token, String password) throws Exception {
        return postJson("password-resets", Map.of("token", token, "newPassword", password));
    }

    private ResultActions postJson(String action, Map<String, String> body) throws Exception {
        return mvc.perform(post("/api/auth/" + action).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsBytes(body)));
    }
}
