package com.ssafy.enterprise.guide.ai;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.function.Consumer;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;

import com.ssafy.enterprise.guide.dto.GuideGenerationInput;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class GuideResultValidatorTests {

    private static final ObjectMapper json = new ObjectMapper();

    @Test
    void acceptsLastActualPage() throws IOException {
        GuideResultValidator.validate(GuideAiResultParser.parse(validJson()), input(), 3);
    }

    @Test
    void rejectsCitationOutsideSelectedPageEvenIfItExistsInPdf() throws IOException {
        var input = input();
        var selected = new GuideGenerationInput.UserDocument(17L, "fixture.pdf", "unused", 2, "F1");
        var changed = new GuideGenerationInput(31L, input.targetRole(), selected, input.companyReport(), input.postingText());
        assertThatThrownBy(() -> GuideResultValidator.validate(GuideAiResultParser.parse(validJson()), changed, 3))
                .isInstanceOf(GuideGenerationException.class);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("invalidResults")
    void rejectsBrokenPageOrReference(String scenario, String content) throws IOException {
        var input = input();
        assertThatThrownBy(() -> GuideResultValidator.validate(GuideAiResultParser.parse(content), input, 3))
                .isInstanceOf(GuideGenerationException.class)
                .satisfies(error -> assertThat(((GuideGenerationException) error).code()).isEqualTo("ERR_AI_INVALID_RESULT"));
    }

    private static Stream<Arguments> invalidResults() throws IOException {
        String valid = validJson();
        return Stream.of(
                modified("nonexistent page", valid, node -> evidence(node).put("page", 4)),
                modified("zero page", valid, node -> evidence(node).put("page", 0)),
                modified("negative page", valid, node -> evidence(node).put("page", -1)),
                modified("wrong file", valid, node -> evidence(node).put("fileRef", "F2")),
                modified("blank quote", valid, node -> evidence(node).put("quote", " \n ")),
                modified("duplicate result ID", valid, node -> experience(node).put("id", "I1")),
                modified("duplicate citation", valid, node -> experience(node).putArray("documentCitationIds").add("D1").add("D1")),
                modified("unknown document citation", valid, node -> experience(node).putArray("documentCitationIds").add("D999")),
                modified("unknown company issue", valid, node -> experience(node).putArray("companyIssueIds").add("I999")),
                modified("unknown company source", valid, node -> ((ObjectNode) node.path("companyIssues").get(0)).putArray("companyCitationIds").add("C999")),
                modified("missing posting citation", valid, node -> experience(node).putArray("postingCitationIds")),
                modified("unknown question experience", valid, node -> question(node).put("experienceRef", "E999")),
                modified("wrong answer source type", valid, node -> question(node).putArray("answerCitationIds").add("C1_SUMMARY")),
                modified("missing questions", valid, node -> node.putArray("interviewQuestions")),
                modified("unknown writing experience", valid, node -> suggestion(node).put("experienceRef", "E77")),
                modified("company evidence for a personal claim", valid,
                        node -> suggestion(node).put("documentCitationId", "C1_SUMMARY")),
                modified("empty writing suggestion", valid, node -> suggestion(node).put("suggestion", " ")),
                modified("duplicate writing target", valid, node -> {
                    suggestion(node);
                    suggestion(node);
                }),
                modified("writing cites a different experience's page", valid, node -> {
                    node.withArray("documentEvidence").add(evidence(node).deepCopy().put("id", "D2"));
                    var second = experience(node).deepCopy().put("id", "E2");
                    second.putArray("documentCitationIds").add("D2");
                    node.withArray("recommendedExperiences").add(second);
                    suggestion(node).put("documentCitationId", "D2");
                }),
                modified("wrong schema version", valid, node -> node.put("schemaVersion", "guide-result-v3")),
                modified("too many experiences", valid, node -> {
                    var experiences = node.withArray("recommendedExperiences");
                    for (int index = 0; index < 3; index++) experiences.add(experience(node).deepCopy());
                }),
                modified("another experience's answer evidence", valid, node -> {
                    var otherEvidence = evidence(node).deepCopy().put("id", "D2");
                    node.withArray("documentEvidence").add(otherEvidence);
                    var otherExperience = experience(node).deepCopy().put("id", "E2");
                    otherExperience.putArray("documentCitationIds").add("D2");
                    node.withArray("recommendedExperiences").add(otherExperience);
                    question(node).putArray("answerCitationIds").add("D2");
                }));
    }

    private static Arguments modified(String scenario, String valid, Consumer<ObjectNode> mutation) {
        var node = (ObjectNode) json.readTree(valid);
        mutation.accept(node);
        return Arguments.of(scenario, json.writeValueAsString(node));
    }

    private static ObjectNode evidence(ObjectNode node) { return (ObjectNode) node.path("documentEvidence").get(0); }
    private static ObjectNode experience(ObjectNode node) { return (ObjectNode) node.path("recommendedExperiences").get(0); }
    private static ObjectNode question(ObjectNode node) { return (ObjectNode) node.path("interviewQuestions").get(0); }
    private static ObjectNode suggestion(ObjectNode node) {
        return node.withArray("writingSuggestions").addObject().put("kind", "COVER_LETTER")
                .put("experienceRef", "E1").put("documentCitationId", "D1")
                .put("suggestion", "결제 승인 재시도 로직을 구현했습니다.").put("reason", "공고의 API 연동과 연결합니다.");
    }

    private static String validJson() throws IOException { return Files.readString(Path.of("docs/examples/guide-model-output.json")); }
    private static GuideGenerationInput input() {
        return json.readValue(Path.of("docs/examples/guide-local-input.json").toFile(), GuideGenerationInput.class);
    }
}
