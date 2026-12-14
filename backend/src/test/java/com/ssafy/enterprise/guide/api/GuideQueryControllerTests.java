package com.ssafy.enterprise.guide.api;

import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;

import com.ssafy.enterprise.guide.ai.GuideGenerationException;
import com.ssafy.enterprise.guide.persistence.GuideQueryService;

import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@Tag("integration")
@ActiveProfiles("guide-api")
@AutoConfigureMockMvc(addFilters = false)
@WebMvcTest(controllers = GuideQueryController.class)
class GuideQueryControllerTests {

    @Autowired MockMvc mvc;
    @MockitoBean GuideQueryService service;

    @Test
    void returnsGuideAsJsonObjectForFrontend() throws Exception {
        var saved = (ObjectNode) new ObjectMapper().readTree(Files.readString(Path.of("docs/examples/guide-api-response.json")));
        when(service.findById(1001L, 7L)).thenReturn(saved);
        mvc.perform(get("/api/v1/guides/1001").principal(() -> "7"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.guideId").value(1001))
                .andExpect(jsonPath("$.applicationId").value(31))
                .andExpect(jsonPath("$.companyIssues").isArray())
                .andExpect(jsonPath("$.recommendedExperiences").isArray())
                .andExpect(jsonPath("$.interviewQuestions").isArray());
    }

    @ParameterizedTest
    @ValueSource(strings = {"not-a-number", "99999999999999999999999999"})
    void rejectsInvalidPathTypeBeforeService(String id) throws Exception {
        mvc.perform(get("/api/v1/guides/" + id).principal(() -> "7")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("ERR_INVALID_INPUT"));
        verifyNoInteractions(service);
    }

    @ParameterizedTest
    @CsvSource({"ERR_INVALID_INPUT,400", "ERR_NOT_FOUND,404", "ERR_DB_UNAVAILABLE,503", "ERR_INTERNAL_ERROR,500"})
    void mapsQueryFailuresToHttpStatus(String code, int status) throws Exception {
        when(service.findById(1001L, 7L)).thenThrow(new GuideGenerationException(code, "Guide query failed."));
        mvc.perform(get("/api/v1/guides/1001").principal(() -> "7")).andExpect(status().is(status))
                .andExpect(jsonPath("$.code").value(code));
    }
}
