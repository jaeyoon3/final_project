package com.ssafy.enterprise.guide.ai;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.ai.openai.responses.OpenAiResponsesChatModel;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.context.support.GenericApplicationContext;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;

import com.ssafy.enterprise.guide.dto.GuideGenerationInput;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@Tag("integration")
@ActiveProfiles({"test", "gms"})
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
class GuideGenerationServiceTests {

    // Real three-page blank PDF: no personal data or real credentials are used in tests.
    private static final byte[] PDF_BYTES = GuideTestPdf.bytes(3);
    private static final ObjectMapper json = new ObjectMapper();
    private static final AtomicReference<String> requestBody = new AtomicReference<>();
    private static final AtomicReference<String> requestPath = new AtomicReference<>();
    private static final AtomicReference<String> authorization = new AtomicReference<>();
    private static final AtomicInteger calls = new AtomicInteger();
    private static final AtomicInteger status = new AtomicInteger(200);
    private static final AtomicReference<String> resultJson = new AtomicReference<>();
    private static final AtomicReference<String> responseState = new AtomicReference<>("completed");
    private static final Path storage = createStorage();
    private static final HttpServer server = startServer();

    @Autowired
    private GuideGenerationService service;

    @Autowired
    private OpenAiResponsesChatModel model;

    @Autowired
    private GuideCreationService creationService;

    @TempDir
    Path outputDirectory;

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("spring.ai.openai.api-key", () -> "test-guide-key");
        registry.add("spring.ai.openai.base-url",
                () -> "http://127.0.0.1:" + server.getAddress().getPort() + "/gmsapi/api.openai.com/v1");
        registry.add("guide.storage-root", storage::toString);
    }

    @BeforeEach
    void reset() throws IOException {
        calls.set(0);
        status.set(200);
        responseState.set("completed");
        resultJson.set(Files.readString(Path.of("docs/examples/guide-model-output.json")));
    }

    @AfterAll
    static void stopServer() {
        server.stop(0);
    }

    @Test
    void sendsVerifiedReportAndMemberNotesSeparatelyAndHashesAllGenerationInputs() throws IOException {
        var loader = mock(LocalPdfLoader.class);
        var generation = new GuideGenerationService(model, json, loader, 6000, "gpt-6.1-sol");
        var input = withReport(input(), new GuideGenerationInput.CompanyReport(
                "[공시 접수] 20261116001319 · 2026-11-16 · 분기보고서\n[공시 접수] 20260814002448 · 2026-08-14 · 반기보고서",
                "20260814002448 → 20261116001319 · 보고서에서 확인한 변화\n현재 발췌: 데이터 연계 확대"));
        var notes = json.createObjectNode();
        notes.putArray("keywords").add("직접 입력한 단어");
        notes.putArray("recentIssues").add("관심 이슈");
        when(loader.loadForOwner(31L, input.userDocument(), 7L))
                .thenReturn(new LocalPdfLoader.LoadedPdf(PDF_BYTES, "file-hash", 3, "fixture.pdf"));
        var request = generation.prepareSaved(input, 7L, notes, true);
        assertThat(calls.get()).isZero();
        assertThat(generation.prepareSaved(input, 7L, notes, true).fingerprint()).isEqualTo(request.fingerprint());
        assertThat(generation.prepareSaved(input, 7L, null, true).fingerprint()).isNotEqualTo(request.fingerprint());
        var updated = withReport(input, new GuideGenerationInput.CompanyReport("수정된 발췌", null));
        assertThat(generation.prepareSaved(updated, 7L, notes, true).fingerprint()).isNotEqualTo(request.fingerprint());
        var result = request.generate().get();
        assertThat(calls.get()).isOne();
        assertThat(sentContext().path("applicant_interests")).isEqualTo(notes);
        assertThat(sentContext().at("/company_report/summary").asString())
                .contains("20261116001319", "20260814002448").doesNotContain("직접 입력한 단어");
        assertThat(sentContext().at("/company_report/change_summary").asString()).contains("보고서에서 확인한 변화");
        assertThat(result.at("/companyIssues/0/evidence/0/source").asString()).isEqualTo("OpenDART");
        assertThat(result.at("/companyIssues/0/evidence/0/sourceTable").isMissingNode()).isTrue();
    }

    @Test
    void returnsBothWritingSuggestionsFromOneCallOnlyAfterMatchingThePdfPage() throws IOException {
        var loader = mock(LocalPdfLoader.class);
        var generation = new GuideGenerationService(model, json, loader, 6000, "gpt-6.1-sol");
        var input = input();
        String quote = "Implemented idempotency checks for payment retries.";
        byte[] bytes = GuideTestPdf.withText("Portfolio", "Project", quote);
        when(loader.loadForOwner(31L, input.userDocument(), 7L))
                .thenReturn(new LocalPdfLoader.LoadedPdf(bytes, "example-hash", 3, "portfolio.pdf"));
        var response = (ObjectNode) json.readTree(resultJson.get());
        ((ObjectNode) response.at("/documentEvidence/0")).put("quote", quote);
        var suggestions = response.putArray("writingSuggestions");
        suggestions.addObject().put("kind", "COVER_LETTER").put("experienceRef", "E1").put("documentCitationId", "D1")
                .put("companyIssueRef", "I1").put("focus", "외부 승인 처리의 정합성").put("nextStep", "재시도 기록 확인")
                .put("suggestion", "결제 재시도 시 멱등성을 검사했습니다.").put("reason", "데이터 연계 시 중복을 막는 판단을 드러냅니다.");
        suggestions.addObject().put("kind", "RESUME").put("experienceRef", "E1").put("documentCitationId", "D1")
                .put("companyIssueRef", "I1").put("focus", "외부 승인 처리의 정합성").put("nextStep", "재시도 기록 확인")
                .put("suggestion", "결제 재시도 멱등성 검사 구현").put("reason", "데이터 연계 과정의 검증 범위를 구체화합니다.");
        resultJson.set(response.toString());
        var result = generation.prepareSaved(input, 7L, json.createObjectNode(), true).generate().get();
        assertThat(calls.get()).isOne();
        assertThat(result.at("/generation/promptVersion").asString()).isEqualTo("guide-prompt-v5-disclosures");
        assertThat(result.at("/writingSuggestions/0/companyIssueRef").asString()).isEqualTo("I1");
        assertThat(result.at("/writingSuggestions/0/nextStep").asString()).isEqualTo("재시도 기록 확인");
        assertThat(result.at("/writingSuggestions/1/focus").asString()).isEqualTo("외부 승인 처리의 정합성");
        assertThat(result.at("/interviewQuestions/0/answerGuide").asString()).contains("대조");
        assertThat(result.at("/writingSuggestions/0/kind").asString()).isEqualTo("COVER_LETTER");
        assertThat(result.at("/writingSuggestions/1/kind").asString()).isEqualTo("RESUME");
        assertThat(result.at("/recommendedExperiences/0/evidence/0/validationStatus").asString()).isEqualTo("PDF_TEXT_MATCHED");
        assertThat(json.readTree(requestBody.get()).at("/text/format/schema/properties/writingSuggestions").isObject()).isTrue();
    }

    @Test
    void sendsPdfBytesAndRequestedContextWithStructuredOutputThroughSpringAi() throws IOException {
        var input = input();
        var response = service.generate(input);
        var request = json.readTree(requestBody.get());
        assertThat(calls.get()).isEqualTo(1);
        assertThat(requestPath.get()).isEqualTo("/gmsapi/api.openai.com/v1/responses");
        assertThat(authorization.get()).isEqualTo("Bearer test-guide-key");
        assertThat(request.path("model").asString()).isEqualTo("gpt-6.1-sol");
        assertThat(request.path("store").asBoolean()).isFalse();
        assertThat(request.path("max_output_tokens").asInt()).isEqualTo(6000);
        assertThat(request.at("/text/format/type").asString()).isEqualTo("json_schema");
        assertThat(request.at("/text/format/schema/properties/companyIssues").isMissingNode()).isFalse();
        boolean pdfFound = false;
        boolean contextFound = false;
        for (var message : request.path("input")) {
            for (var content : message.path("content")) {
                if ("input_file".equals(content.path("type").asString())) {
                    assertThat(content.path("filename").asString()).isEqualTo(input.userDocument().fileName());
                    String data = content.path("file_data").asString();
                    assertThat(data).startsWith("data:application/pdf;base64,");
                    assertThat(Base64.getDecoder().decode(data.substring(data.indexOf(',') + 1))).isEqualTo(PDF_BYTES);
                    pdfFound = true;
                }
                if ("input_text".equals(content.path("type").asString())
                        && content.path("text").asString().contains("guide-input-v4")) {
                    var context = json.readTree(content.path("text").asString());
                    assertThat(context.path("target_role").asString()).isEqualTo(input.targetRole());
                    assertThat(context.path("posting_text").asString()).isEqualTo(input.postingText());
                    assertThat(context.at("/company_report/summary").asString()).isEqualTo(input.companyReport().summary());
                    assertThat(context.at("/company_report/change_summary").asString()).isEqualTo(input.companyReport().changeSummary());
                    assertThat(context.path("company_report").size()).isEqualTo(2);
                    assertThat(context.has("companyDisclosure")).isFalse();
                    assertThat(context.at("/user_document/local_file_path").isMissingNode()).isTrue();
                    assertThat(context.at("/user_document/page_count").asInt()).isEqualTo(3);
                    contextFound = true;
                }
            }
        }
        assertThat(pdfFound).isTrue();
        assertThat(contextFound).isTrue();
        assertThat(response.at("/recommendedExperiences/0/evidence/0/validationStatus").asString()).isEqualTo("MODEL_REPORTED");
        assertThat(response.path("writingSuggestions").isEmpty()).isTrue();
        assertThat(response.at("/recommendedExperiences/0/evidence/0/documentId").asLong()).isEqualTo(17);
        assertThat(response.at("/companyIssues/0/evidence/0").has("sourceId")).isFalse();
        assertThat(response.at("/companyIssues/0/evidence/0").has("companyName")).isFalse();
        assertThat(response.at("/companyIssues/0/evidence/0").has("title")).isFalse();
        assertThat(response.at("/companyIssues/0/evidence/0").has("sourceUrl")).isFalse();
        assertThat(response.at("/companyIssues/0/evidence/0/sourceField").asString()).isEqualTo("summary");
        assertThat(response.at("/companyIssues/0/evidence/0/quote").asString()).isEqualTo(input.companyReport().summary());
        assertThat(response.at("/companyIssues/0/evidence/1/sourceField").asString()).isEqualTo("change_summary");
        assertThat(response.at("/companyIssues/0/evidence/1/quote").asString()).isEqualTo(input.companyReport().changeSummary());
        assertThat(response.at("/generation/savedToDatabase").asBoolean()).isFalse();
        assertThat(response.at("/generation/pdfSha256").asString()).hasSize(64);
        assertThat(response.at("/generation/pdfPageCount").asInt()).isEqualTo(3);
        assertThat(response.has("guideId")).isFalse();
        assertThat(response.toString()).doesNotContain(input.userDocument().localFilePath());
    }

    @Test
    void refusesPdfOutsideStorageBeforeCallingAi() throws IOException {
        var original = input();
        Path outside = Files.createTempFile("outside-guide-storage", ".pdf");
        try {
            Files.write(outside, PDF_BYTES);
            var document = new GuideGenerationInput.UserDocument(17L, outside.getFileName().toString(), outside.toString(), null, "F1");
            var invalid = new GuideGenerationInput(31L, original.targetRole(), document, original.companyReport(), original.postingText());
            assertThatThrownBy(() -> service.generate(invalid)).isInstanceOf(GuideGenerationException.class)
                    .hasMessageContaining("storage root");
            assertThat(calls.get()).isZero();
        }
        finally {
            Files.deleteIfExists(outside);
        }
    }

    @Test
    void rejectsInventedCitationReference() throws IOException {
        ObjectNode result = (ObjectNode) json.readTree(resultJson.get());
        ((ObjectNode) result.path("recommendedExperiences").get(0)).putArray("documentCitationIds").add("D999");
        resultJson.set(json.writeValueAsString(result));
        assertThatThrownBy(() -> service.generate(input())).isInstanceOf(GuideGenerationException.class)
                .hasMessageContaining("reference validation");
    }

    @Test
    void reportsProviderFailureWithoutRetryOrLeakingItsBody() {
        status.set(503);
        assertThatThrownBy(() -> service.generate(input())).isInstanceOf(GuideGenerationException.class)
                .hasMessageNotContaining("private-provider-body");
        assertThat(calls.get()).isEqualTo(1);
    }

    @Test
    void usesSummaryWhenChangeSummaryIsMissing() throws IOException {
        var original = input();
        var report = new GuideGenerationInput.CompanyReport(original.companyReport().summary(), null);
        keepOnlyCompanyCitation("C1_SUMMARY");
        var response = service.generate(withReport(original, report));
        assertThat(response.path("companyDataStatus").asString()).isEqualTo("AVAILABLE");
        assertThat(response.at("/companyIssues/0/evidence").size()).isEqualTo(1);
        assertThat(response.at("/companyIssues/0/evidence/0/sourceField").asString()).isEqualTo("summary");
        assertThat(sentContext().at("/company_report/change_summary").isNull()).isTrue();
        assertThat(sentContext().path("company_report").size()).isEqualTo(2);
    }

    @Test
    void usesChangeSummaryWhenSummaryIsBlank() throws IOException {
        var original = input();
        var report = new GuideGenerationInput.CompanyReport("  ", original.companyReport().changeSummary());
        keepOnlyCompanyCitation("C1_CHANGE_SUMMARY");
        var response = service.generate(withReport(original, report));
        assertThat(response.path("companyDataStatus").asString()).isEqualTo("AVAILABLE");
        assertThat(response.at("/companyIssues/0/evidence/0/sourceField").asString()).isEqualTo("change_summary");
        assertThat(sentContext().at("/company_report/summary").asString()).isBlank();
        assertThat(sentContext().path("company_report").size()).isEqualTo(2);
    }

    @Test
    void treatsMissingOrEmptyReportTextsAsNoCompanyData() throws IOException {
        var original = input();
        var result = (ObjectNode) json.readTree(resultJson.get());
        result.putArray("companyIssues");
        ((ObjectNode) result.path("recommendedExperiences").get(0)).putArray("companyIssueIds");
        ((ObjectNode) result.at("/interviewQuestions/0")).put("companyIssueRef", "")
                .put("question", "결제 재시도 시 중복을 어떻게 막았나요?");
        result.putArray("warnings").add("회사 자료를 확보하지 못해 직무 기준으로 연습합니다.");
        resultJson.set(json.writeValueAsString(result));
        var emptyReport = new GuideGenerationInput.CompanyReport(null, " \n ");
        for (var report : new GuideGenerationInput.CompanyReport[] {null, emptyReport}) {
            var response = service.generate(withReport(original, report));
            assertThat(response.path("companyDataStatus").asString()).isEqualTo("NO_DATA");
            assertThat(response.path("companyIssues").isEmpty()).isTrue();
            assertThat(sentContext().path("company_report").isNull()).isTrue();
        }
    }

    @Test
    void rejectsCitationToAnUnavailableChangeSummary() throws IOException {
        var original = input();
        var summaryOnly = new GuideGenerationInput.CompanyReport(original.companyReport().summary(), null);
        // The fixture still cites both fields; a missing change_summary must not be accepted.
        assertThatThrownBy(() -> service.generate(withReport(original, summaryOnly)))
                .isInstanceOf(GuideGenerationException.class).hasMessageContaining("reference validation");
    }

    @Test
    void rejectsSelectedPageBeforeCallingAi() throws IOException {
        var original = input();
        var document = new GuideGenerationInput.UserDocument(17L, "fixture.pdf", storage.resolve("fixture.pdf").toString(), 4, "F1");
        var invalid = new GuideGenerationInput(31L, original.targetRole(), document, original.companyReport(), original.postingText());
        assertThatThrownBy(() -> service.generate(invalid)).isInstanceOf(GuideGenerationException.class)
                .hasMessageContaining("page does not exist");
        assertThat(calls.get()).isZero();
    }

    @Test
    void rejectsNonexistentPageReturnedByAi() throws IOException {
        var result = (ObjectNode) json.readTree(resultJson.get());
        ((ObjectNode) result.path("documentEvidence").get(0)).put("page", 4);
        resultJson.set(json.writeValueAsString(result));
        assertThatThrownBy(() -> service.generate(input())).isInstanceOf(GuideGenerationException.class)
                .satisfies(error -> assertThat(((GuideGenerationException) error).code()).isEqualTo("ERR_AI_INVALID_RESULT"));
        assertThat(calls.get()).isEqualTo(1);
    }

    @Test
    void rejectsIncompleteResponseEvenIfItsJsonLooksValid() {
        responseState.set("incomplete");
        assertThatThrownBy(() -> service.generate(input())).isInstanceOf(GuideGenerationException.class)
                .satisfies(error -> assertThat(((GuideGenerationException) error).code()).isEqualTo("ERR_AI_INVALID_RESULT"));
    }

    @ParameterizedTest(name = "existing output = {0}")
    @ValueSource(booleans = {false, true})
    void doesNotCreateOrOverwriteResultFileWhenGenerationIsInvalid(boolean exists) throws IOException {
        var inputFile = outputDirectory.resolve("input.json");
        var outputFile = outputDirectory.resolve("result.json");
        json.writeValue(inputFile.toFile(), input());
        if (exists) Files.writeString(outputFile, "previous successful result");
        resultJson.set("{private-invalid-result");
        try (var isolatedContext = new GenericApplicationContext()) {
            isolatedContext.refresh();
            var runner = new GuideDemoRunner(creationService, json, isolatedContext, inputFile.toString(), outputFile.toString());
            assertThatThrownBy(runner::run).isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("ERR_AI_INVALID_RESULT").hasMessageNotContaining("private-invalid-result");
        }
        if (exists) assertThat(Files.readString(outputFile)).isEqualTo("previous successful result");
        else assertThat(Files.exists(outputFile)).isFalse();
    }

    private static void keepOnlyCompanyCitation(String id) {
        var result = (ObjectNode) json.readTree(resultJson.get());
        ((ObjectNode) result.path("companyIssues").get(0)).putArray("companyCitationIds").add(id);
        resultJson.set(json.writeValueAsString(result));
    }

    private static ObjectNode sentContext() {
        for (var message : json.readTree(requestBody.get()).path("input")) {
            for (var content : message.path("content")) {
                if ("input_text".equals(content.path("type").asString())
                        && content.path("text").asString().contains("guide-input-v4")) {
                    return (ObjectNode) json.readTree(content.path("text").asString());
                }
            }
        }
        throw new AssertionError("Guide context was not sent");
    }

    private static GuideGenerationInput withReport(GuideGenerationInput original,
                                                    GuideGenerationInput.CompanyReport report) {
        return new GuideGenerationInput(original.applicationId(), original.targetRole(), original.userDocument(), report, original.postingText());
    }

    private static GuideGenerationInput input() throws IOException {
        var example = json.readValue(Path.of("docs/examples/guide-local-input.json").toFile(), GuideGenerationInput.class);
        var document = new GuideGenerationInput.UserDocument(17L, "fixture.pdf", storage.resolve("fixture.pdf").toString(), null, "F1");
        return new GuideGenerationInput(31L, example.targetRole(), document, example.companyReport(), example.postingText());
    }

    private static Path createStorage() {
        try {
            Path directory = Files.createTempDirectory("guide-storage");
            Files.write(directory.resolve("fixture.pdf"), PDF_BYTES);
            return directory;
        }
        catch (IOException exception) {
            throw new ExceptionInInitializerError(exception);
        }
    }

    private static HttpServer startServer() {
        try {
            HttpServer httpServer = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            httpServer.createContext("/", exchange -> {
                calls.incrementAndGet();
                requestPath.set(exchange.getRequestURI().getPath());
                authorization.set(exchange.getRequestHeaders().getFirst("Authorization"));
                requestBody.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
                var response = json.createObjectNode();
                if (status.get() == 200) {
                    response.put("id", "resp_guide_fixture").put("object", "response").put("created_at", 1)
                            .put("status", responseState.get()).put("model", "gpt-6.1-sol");
                    var message = response.putArray("output").addObject().put("id", "msg_guide_fixture")
                            .put("type", "message").put("role", "assistant").put("status", "completed");
                    message.putArray("content").addObject().put("type", "output_text").put("text", resultJson.get()).putArray("annotations");
                    response.putObject("usage").put("input_tokens", 100).put("output_tokens", 50).put("total_tokens", 150);
                }
                else {
                    response.putObject("error").put("message", "private-provider-body").put("type", "server_error");
                }
                byte[] bytes = json.writeValueAsBytes(response);
                exchange.getResponseHeaders().set("Content-Type", "application/json");
                exchange.sendResponseHeaders(status.get(), bytes.length);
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

