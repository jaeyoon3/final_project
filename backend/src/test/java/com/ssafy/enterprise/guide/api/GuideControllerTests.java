package com.ssafy.enterprise.guide.api;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.function.Consumer;
import java.util.stream.Stream;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;

import com.ssafy.enterprise.guide.ai.GuideCreationService;
import com.ssafy.enterprise.guide.ai.GuideGenerationException;
import com.ssafy.enterprise.guide.dto.GuideGenerationInput;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@Tag("integration")
@ActiveProfiles("guide-api")
@AutoConfigureMockMvc(addFilters = false)
@WebMvcTest(controllers = GuideController.class, properties = "guide.persistence.enabled=true")
class GuideControllerTests {

    private static final String URL = "/api/v1/applications/31/guides";
    private static final ObjectMapper json = new ObjectMapper();

    @Autowired MockMvc mvc;
    @MockitoBean GuideCreationService service;

    @Test
    void receivesSnakeCaseRequestAndReturnsStoredGuideWith201() throws Exception {
        when(service.createOwned(any(), eq(7L))).thenReturn(savedGuide());
        mvc.perform(post(URL).principal(() -> "7").contentType(MediaType.APPLICATION_JSON).content(validBody()))
                .andExpect(status().isCreated())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.guideId").value(1001))
                .andExpect(jsonPath("$.applicationId").value(31))
                .andExpect(jsonPath("$.generation.savedToDatabase").value(true))
                .andExpect(jsonPath("$.companyIssues").isArray())
                .andExpect(jsonPath("$.recommendedExperiences").isArray())
                .andExpect(jsonPath("$.interviewQuestions").isArray());
        var capture = ArgumentCaptor.forClass(GuideGenerationInput.class);
        verify(service).createOwned(capture.capture(), eq(7L));
        assertThat(capture.getValue().applicationId()).isEqualTo(31);
        assertThat(capture.getValue().postingText()).isNotBlank();
        assertThat(capture.getValue().companyReport().changeSummary()).isNotBlank();
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("invalidBodies")
    void rejectsInvalidRequestBeforeService(String scenario, String body) throws Exception {
        mvc.perform(post(URL).principal(() -> "7").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("ERR_INVALID_INPUT"));
        verifyNoInteractions(service);
    }

    @Test
    void rejectsDifferentPathAndBodyIds() throws Exception {
        mvc.perform(post("/api/v1/applications/32/guides").principal(() -> "7").contentType(MediaType.APPLICATION_JSON).content(validBody()))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("ERR_INVALID_INPUT"));
        verifyNoInteractions(service);
    }

    @ParameterizedTest
    @CsvSource({"0", "-1", "not-a-number", "99999999999999999999999999"})
    void rejectsInvalidPathId(String id) throws Exception {
        mvc.perform(post("/api/v1/applications/" + id + "/guides").principal(() -> "7").contentType(MediaType.APPLICATION_JSON).content(validBody()))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("ERR_INVALID_INPUT"));
        verifyNoInteractions(service);
    }

    @Test
    void rejectsPostingUrlBeforeService() throws Exception {
        var body = (ObjectNode) json.readTree(validBody());
        body.put("posting_text", "https://example.com/posting");
        mvc.perform(post(URL).principal(() -> "7").contentType(MediaType.APPLICATION_JSON).content(body.toString()))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("ERR_POSTING_TEXT_REQUIRED"));
        verifyNoInteractions(service);
    }

    @Test
    void rejectsMissingBody() throws Exception {
        mvc.perform(post(URL).principal(() -> "7").contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("ERR_INVALID_INPUT"));
        verifyNoInteractions(service);
    }

    @Test
    void requiresJsonAndPostAndJsonAccept() throws Exception {
        mvc.perform(post(URL).principal(() -> "7").contentType(MediaType.TEXT_PLAIN).content(validBody())).andExpect(status().isUnsupportedMediaType());
        mvc.perform(get(URL)).andExpect(status().isMethodNotAllowed());
        mvc.perform(post(URL).principal(() -> "7").contentType(MediaType.APPLICATION_JSON).accept(MediaType.TEXT_PLAIN).content(validBody()))
                .andExpect(status().isNotAcceptable());
        verifyNoInteractions(service);
    }

    @ParameterizedTest
    @CsvSource({
            "ERR_INVALID_INPUT,400", "ERR_POSTING_TEXT_REQUIRED,400", "ERR_NOT_FOUND,404",
            "ERR_DOCUMENT_UNREADABLE,422", "ERR_AI_INVALID_RESULT,502", "ERR_AI_UNAVAILABLE,503", "ERR_DB_UNAVAILABLE,503"
    })
    void mapsServiceErrorsToHttp(String code, int expectedStatus) throws Exception {
        when(service.createOwned(any(), eq(7L))).thenThrow(new GuideGenerationException(code, "safe failure"));
        mvc.perform(post(URL).principal(() -> "7").contentType(MediaType.APPLICATION_JSON).content(validBody()))
                .andExpect(status().is(expectedStatus))
                .andExpect(jsonPath("$.code").value(code)).andExpect(jsonPath("$.message").value("safe failure"));
    }

    @Test
    void hidesUnexpectedExceptionDetails() throws Exception {
        when(service.createOwned(any(), eq(7L))).thenThrow(new IllegalStateException("private SQL password and request text"));
        var result = mvc.perform(post(URL).principal(() -> "7").contentType(MediaType.APPLICATION_JSON).content(validBody()))
                .andExpect(status().isInternalServerError()).andExpect(jsonPath("$.code").value("ERR_INTERNAL_ERROR")).andReturn();
        assertThat(result.getResponse().getContentAsString()).doesNotContain("private SQL", "password", "request text");
    }

    @Test
    void doesNotReturnCreatedForAnUnsavedGuide() throws Exception {
        var guide = savedGuide();
        ((ObjectNode) guide.path("generation")).put("savedToDatabase", false);
        when(service.createOwned(any(), eq(7L))).thenReturn(guide);
        mvc.perform(post(URL).principal(() -> "7").contentType(MediaType.APPLICATION_JSON).content(validBody()))
                .andExpect(status().isServiceUnavailable()).andExpect(jsonPath("$.code").value("ERR_DB_UNAVAILABLE"));
    }

    @Test
    void rejectsDisabledPersistenceBeforeService() throws Exception {
        var isolatedMvc = MockMvcBuilders.standaloneSetup(new GuideController(service, false))
                .setControllerAdvice(new GuideApiExceptionHandler()).build();
        isolatedMvc.perform(post(URL).principal(() -> "7").contentType(MediaType.APPLICATION_JSON).content(validBody()))
                .andExpect(status().isServiceUnavailable()).andExpect(jsonPath("$.code").value("ERR_DB_UNAVAILABLE"));
        verifyNoInteractions(service);
    }

    private static Stream<Arguments> invalidBodies() throws IOException {
        String valid = validBody();
        return Stream.of(
                Arguments.of("null JSON", "null"),
                Arguments.of("broken JSON", "{private request text"),
                Arguments.of("duplicate field", valid.replaceFirst("\\{", "{\"application_id\":31,")),
                Arguments.of("trailing JSON", valid + "{}"),
                changed("missing application_id", valid, node -> node.remove("application_id")),
                changed("old camelCase", valid, node -> { node.remove("application_id"); node.put("applicationId", 31); }),
                changed("extra company field", valid, node -> ((ObjectNode) node.path("company_report")).put("companyName", "extra")),
                changed("string ID", valid, node -> node.put("application_id", "31")),
                changed("blank role", valid, node -> node.put("target_role", "  ")),
                changed("missing PDF", valid, node -> node.putNull("user_document")),
                changed("invalid document ID", valid, node -> document(node).put("document_id", 0)),
                changed("invalid file reference", valid, node -> document(node).put("file_ref", "F2")),
                changed("zero page", valid, node -> document(node).put("page", 0)),
                changed("fractional page", valid, node -> document(node).put("page", 1.5)));
    }

    private static Arguments changed(String name, String valid, Consumer<ObjectNode> mutation) {
        var node = (ObjectNode) json.readTree(valid);
        mutation.accept(node);
        return Arguments.of(name, node.toString());
    }

    private static ObjectNode document(ObjectNode node) { return (ObjectNode) node.path("user_document"); }
    private static String validBody() throws IOException { return Files.readString(Path.of("docs/examples/guide-api-request.json")); }
    private static ObjectNode savedGuide() throws IOException {
        return (ObjectNode) json.readTree(Files.readString(Path.of("docs/examples/guide-api-response.json")));
    }
}
