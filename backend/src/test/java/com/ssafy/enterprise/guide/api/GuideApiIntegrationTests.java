package com.ssafy.enterprise.guide.api;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;

import com.ssafy.enterprise.guide.ai.GuideTestPdf;
import com.ssafy.enterprise.guide.persistence.GuideMapper;

import static org.assertj.core.api.Assertions.assertThat;

/** Real HTTP + real MySQL, with only the remote AI provider replaced by a local fixture. */
@ActiveProfiles("guide-api")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@EnabledIfEnvironmentVariable(named = "GUIDE_MYSQL_TEST_URL", matches = "jdbc:mysql:.*")
class GuideApiIntegrationTests {

    private static final ObjectMapper json = new ObjectMapper();
    private static final AtomicReference<String> aiResult = new AtomicReference<>();
    private static final AtomicInteger aiCalls = new AtomicInteger();
    private static final Path storage = createStorage();
    private static final HttpServer provider = startProvider();
    private final HttpClient http = HttpClient.newHttpClient();

    @Value("${local.server.port}") int port;
    @Autowired JdbcTemplate jdbc;
    @Autowired GuideMapper mapper;

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", () -> System.getenv("GUIDE_MYSQL_TEST_URL"));
        registry.add("spring.datasource.username", () -> System.getenv().getOrDefault("GUIDE_MYSQL_TEST_USERNAME", "root"));
        registry.add("spring.datasource.password", () -> System.getenv().getOrDefault("GUIDE_MYSQL_TEST_PASSWORD", ""));
        registry.add("spring.ai.openai.api-key", () -> "local-http-integration-key");
        registry.add("spring.ai.openai.base-url", () -> "http://127.0.0.1:" + provider.getAddress().getPort() + "/v1");
        registry.add("guide.storage-root", storage::toString);
    }

    @BeforeEach
    void prepare() throws IOException {
        assertThat(jdbc.queryForObject("SELECT DATABASE()", String.class)).isEqualTo("career_guide_test");
        jdbc.execute("CREATE TABLE IF NOT EXISTS applications(application_id BIGINT NOT NULL PRIMARY KEY) ENGINE=InnoDB");
        jdbc.execute("CREATE TABLE IF NOT EXISTS guides(guide_id BIGINT NOT NULL PRIMARY KEY, application_id BIGINT NOT NULL, result_json JSON NOT NULL, created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP) ENGINE=InnoDB");
        jdbc.update("DELETE FROM guides");
        jdbc.update("DELETE FROM applications");
        jdbc.update("INSERT INTO applications(application_id) VALUES(31)");
        aiCalls.set(0);
        aiResult.set(Files.readString(Path.of("docs/examples/guide-model-output.json")));
    }

    @AfterAll
    static void stopProvider() { provider.stop(0); }

    @Test
    void http201MeansActualGuideWasSavedWithApplicationAndCompletionTime() throws Exception {
        var response = request(31, body());
        assertThat(response.statusCode()).isEqualTo(201);
        var result = json.readTree(response.body());
        long id = result.path("guideId").asLong();
        assertThat(id).isPositive();
        assertThat(result.at("/generation/savedToDatabase").asBoolean()).isTrue();
        var saved = mapper.findById(id);
        assertThat(saved.getApplicationId()).isEqualTo(31);
        assertThat(saved.getCreatedAt()).isEqualTo(LocalDateTime.ofInstant(Instant.parse(result.path("generatedAt").asString()), ZoneOffset.UTC));
        assertThat(json.readTree(saved.getResultJson()).path("recommendedExperiences")).isEqualTo(result.path("recommendedExperiences"));
        assertThat(aiCalls.get()).isEqualTo(1);

        var retrieved = getGuide(Long.toString(id));
        assertThat(retrieved.statusCode()).isEqualTo(200);
        assertThat(json.readTree(retrieved.body())).isEqualTo(result);
        assertThat(aiCalls.get()).isEqualTo(1); // GET must not regenerate the saved guide.
    }

    @Test
    void missingGuideReturns404WithoutCallingAi() throws Exception {
        var response = getGuide("1001");
        assertThat(response.statusCode()).isEqualTo(404);
        assertThat(json.readTree(response.body()).path("code").asString()).isEqualTo("ERR_NOT_FOUND");
        assertThat(aiCalls.get()).isZero();
    }

    @Test
    void invalidGuideIdReturns400WithoutCallingAi() throws Exception {
        for (var id : new String[]{"0", "-1", "not-a-number", "99999999999999999999999999"}) {
            var response = getGuide(id);
            assertThat(response.statusCode()).isEqualTo(400);
            assertThat(json.readTree(response.body()).path("code").asString()).isEqualTo("ERR_INVALID_INPUT");
        }
        assertThat(aiCalls.get()).isZero();
    }

    private HttpResponse<String> getGuide(String id) throws IOException, InterruptedException {
        return http.send(HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/api/v1/guides/" + id))
                .timeout(Duration.ofSeconds(20)).GET().build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    }

    @Test
    void invalidAiResultReturns502AndCreatesNoDatabaseRow() throws Exception {
        var invalid = (ObjectNode) json.readTree(aiResult.get());
        ((ObjectNode) invalid.path("documentEvidence").get(0)).put("page", 99);
        aiResult.set(invalid.toString());
        var response = request(31, body());
        assertThat(response.statusCode()).isEqualTo(502);
        assertThat(json.readTree(response.body()).path("code").asString()).isEqualTo("ERR_AI_INVALID_RESULT");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM guides", Integer.class)).isZero();
    }

    @Test
    void pathMismatchReturns400WithoutAiOrDatabaseInsert() throws Exception {
        var response = request(32, body());
        assertThat(response.statusCode()).isEqualTo(400);
        assertThat(json.readTree(response.body()).path("code").asString()).isEqualTo("ERR_INVALID_INPUT");
        assertThat(aiCalls.get()).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM guides", Integer.class)).isZero();
    }

    private HttpResponse<String> request(long id, String body) throws IOException, InterruptedException {
        return http.send(HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/api/v1/applications/" + id + "/guides"))
                .timeout(Duration.ofSeconds(20)).header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8)).build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    }

    private static String body() throws IOException {
        var body = (ObjectNode) json.readTree(Files.readString(Path.of("docs/examples/guide-api-request.json")));
        ((ObjectNode) body.path("user_document")).put("file_name", "fixture.pdf")
                .put("local_file_path", storage.resolve("fixture.pdf").toString());
        return body.toString();
    }

    private static Path createStorage() {
        try {
            var directory = Files.createTempDirectory("guide-http-storage");
            Files.write(directory.resolve("fixture.pdf"), GuideTestPdf.bytes(3));
            return directory;
        }
        catch (IOException exception) { throw new ExceptionInInitializerError(exception); }
    }

    private static HttpServer startProvider() {
        try {
            var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            server.createContext("/v1/responses", exchange -> {
                exchange.getRequestBody().readAllBytes();
                aiCalls.incrementAndGet();
                var response = json.createObjectNode().put("id", "resp_http_fixture").put("object", "response")
                        .put("created_at", 1).put("status", "completed").put("model", "gpt-6.1-sol");
                var message = response.putArray("output").addObject().put("id", "msg_http_fixture")
                        .put("type", "message").put("role", "assistant").put("status", "completed");
                message.putArray("content").addObject().put("type", "output_text").put("text", aiResult.get()).putArray("annotations");
                response.putObject("usage").put("input_tokens", 100).put("output_tokens", 50).put("total_tokens", 150);
                byte[] bytes = json.writeValueAsBytes(response);
                exchange.getResponseHeaders().set("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, bytes.length);
                try (var output = exchange.getResponseBody()) { output.write(bytes); }
                exchange.close();
            });
            server.start();
            return server;
        }
        catch (IOException exception) { throw new ExceptionInInitializerError(exception); }
    }
}
