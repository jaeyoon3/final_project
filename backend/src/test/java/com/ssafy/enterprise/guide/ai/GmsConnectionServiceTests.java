package com.ssafy.enterprise.guide.ai;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.ai.openai.responses.OpenAiResponsesChatModel;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import tools.jackson.databind.ObjectMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@Tag("integration")
@ActiveProfiles({"test", "gms"})
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
class GmsConnectionServiceTests {

    private static final AtomicReference<String> path = new AtomicReference<>();
    private static final AtomicReference<String> authorization = new AtomicReference<>();
    private static final AtomicReference<String> body = new AtomicReference<>();
    private static final AtomicInteger calls = new AtomicInteger();
    private static final AtomicInteger responseStatus = new AtomicInteger(200);
    private static final HttpServer server = startServer();

    @Autowired
    private GmsConnectionService service;

    @Autowired
    private OpenAiResponsesChatModel model;

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("spring.ai.openai.api-key", () -> "local-test-key");
        registry.add("spring.ai.openai.base-url",
                () -> "http://127.0.0.1:" + server.getAddress().getPort() + "/gmsapi/api.openai.com/v1");
    }

    @BeforeEach
    void reset() {
        calls.set(0);
        responseStatus.set(200);
    }

    @AfterAll
    static void stopServer() {
        server.stop(0);
    }

    @Test
    void sendsResponsesRequestThroughSpringAiAndReadsText() {
        assertThat(model).isNotNull();
        assertThat(service.checkConnection()).isEqualTo("GMS_OK");
        assertThat(calls.get()).isEqualTo(1);
        assertThat(path.get()).isEqualTo("/gmsapi/api.openai.com/v1/responses");
        assertThat(authorization.get()).isEqualTo("Bearer local-test-key");
        var request = new ObjectMapper().readTree(body.get());
        assertThat(request.path("model").asText()).isEqualTo("gpt-6.1-sol");
        assertThat(request.path("input").toString()).contains("GMS_OK");
        assertThat(request.path("store").asBoolean()).isFalse();
    }

    @Test
    void doesNotAutomaticallyRetryFailedConnectionCheck() {
        responseStatus.set(503);
        assertThatThrownBy(service::checkConnection).isInstanceOf(RuntimeException.class);
        assertThat(calls.get()).isEqualTo(1);
    }

    private static HttpServer startServer() {
        try {
            HttpServer httpServer = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            httpServer.createContext("/", exchange -> {
                calls.incrementAndGet();
                path.set(exchange.getRequestURI().getPath());
                authorization.set(exchange.getRequestHeaders().getFirst("Authorization"));
                body.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
                String response = responseStatus.get() == 200 ? """
                        {
                          "id": "resp_local", "object": "response", "created_at": 1,
                          "status": "completed", "model": "gpt-6.1-sol",
                          "output": [{"id": "msg_local", "type": "message",
                            "role": "assistant", "status": "completed",
                            "content": [{"type": "output_text", "text": "GMS_OK", "annotations": []}]}],
                          "usage": {"input_tokens": 10, "output_tokens": 3, "total_tokens": 13}
                        }
                        """ : """
                        {"error":{"message":"Temporarily unavailable","type":"server_error"}}
                        """;
                byte[] bytes = response.getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().set("Content-Type", "application/json");
                exchange.sendResponseHeaders(responseStatus.get(), bytes.length);
                try (var output = exchange.getResponseBody()) {
                    output.write(bytes);
                }
                exchange.close();
            });
            httpServer.start();
            return httpServer;
        }
        catch (IOException exception) {
            throw new ExceptionInInitializerError(exception);
        }
    }
}
