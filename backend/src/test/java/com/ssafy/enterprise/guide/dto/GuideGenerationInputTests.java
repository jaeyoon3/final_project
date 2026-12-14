package com.ssafy.enterprise.guide.dto;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class GuideGenerationInputTests {

    private final ObjectMapper json = new ObjectMapper();

    @Test
    void receivesSnakeCaseFieldsAndOnlyTwoCompanyReportTexts() throws IOException {
        String example = Files.readString(Path.of("docs/examples/guide-demo-input.json"));
        GuideGenerationInput input = json.readerFor(GuideGenerationInput.class)
                .with(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES).readValue(example);
        assertThat(input.applicationId()).isEqualTo(31);
        assertThat(input.postingText()).contains("MIS");
        assertThat(input.companyReport().changeSummary()).isNotBlank();
        ObjectNode serialized = json.valueToTree(input);
        assertThat(serialized.has("application_id")).isTrue();
        assertThat(serialized.has("posting_text")).isTrue();
        assertThat(serialized.has("postingText")).isFalse();
        assertThat(serialized.path("company_report").size()).isEqualTo(2);
        assertThat(serialized.at("/company_report/change_summary").asString()).isEqualTo(input.companyReport().changeSummary());
        assertThat(serialized.at("/user_document/document_id").asLong()).isEqualTo(17);
    }

    @Test
    void rejectsOldCamelCaseInput() {
        assertThatThrownBy(() -> json.readerFor(GuideGenerationInput.class)
                .with(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
                .readValue("{\"applicationId\":31,\"postingText\":\"posting\"}"))
                .isInstanceOf(RuntimeException.class);
    }

    @Test
    void rejectsExtraCompanyMetadata() {
        assertThatThrownBy(() -> json.readerFor(GuideGenerationInput.class)
                .with(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
                .readValue("{\"company_report\":{\"summary\":\"a\",\"change_summary\":\"b\",\"companyName\":\"extra\"}}"))
                .isInstanceOf(RuntimeException.class);
    }
}
