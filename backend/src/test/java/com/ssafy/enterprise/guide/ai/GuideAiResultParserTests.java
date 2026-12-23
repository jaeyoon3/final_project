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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class GuideAiResultParserTests {

    private static final ObjectMapper json = new ObjectMapper();

    @Test
    void parsesCompleteTypedGuide() throws IOException {
        var result = GuideAiResultParser.parse(validJson());
        assertThat(result.schemaVersion()).isEqualTo("guide-result-v5");
        assertThat(result.documentEvidence().get(0).page()).isEqualTo(3);
        assertThat(result.writingSuggestions()).isEmpty();
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("invalidResults")
    void rejectsInvalidOutputWithoutExposingItsContents(String scenario, String content) {
        assertThatThrownBy(() -> GuideAiResultParser.parse(content))
                .isInstanceOf(GuideGenerationException.class).hasNoCause()
                .satisfies(error -> assertThat(((GuideGenerationException) error).code()).isEqualTo("ERR_AI_INVALID_RESULT"));
    }

    private static Stream<Arguments> invalidResults() throws IOException {
        String valid = validJson();
        return Stream.of(
                Arguments.of("null response", (String) null),
                Arguments.of("blank response", "  "),
                Arguments.of("null JSON", "null"),
                Arguments.of("broken JSON", "{private-response"),
                Arguments.of("truncated JSON", valid.substring(0, valid.length() / 2)),
                Arguments.of("trailing JSON", valid + " {}"),
                Arguments.of("markdown wrapper", "```json\n" + valid + "\n```"),
                Arguments.of("duplicate JSON property", valid.replaceFirst("\\{", "{\"schemaVersion\":\"guide-result-v5\",")),
                modified("missing interview issue", valid, node -> ((ObjectNode) node.at("/interviewQuestions/0")).remove("companyIssueRef")),
                modified("missing writing array", valid, node -> node.remove("writingSuggestions")),
                modified("missing field", valid, node -> node.remove("warnings")),
                modified("null writing suggestions", valid, node -> node.putNull("writingSuggestions")),
                modified("unknown writing kind", valid, node -> suggestion(node).put("kind", "MESSAGE")),
                modified("numeric writing kind", valid, node -> suggestion(node).put("kind", 0)),
                modified("missing reason", valid, node -> suggestion(node).remove("reason")),
                modified("null field", valid, node -> node.putNull("warnings")),
                modified("unknown field", valid, node -> node.put("unexpected", "private-response")),
                modified("non-array field", valid, node -> node.put("warnings", "warning")),
                modified("string page number", valid, node -> evidence(node).put("page", "3")),
                modified("fractional page number", valid, node -> evidence(node).put("page", 1.5)),
                modified("number instead of text", valid, node -> evidence(node).put("quote", 123)),
                modified("null page", valid, node -> evidence(node).putNull("page")));
    }

    private static Arguments modified(String scenario, String valid, Consumer<ObjectNode> mutation) {
        var node = (ObjectNode) json.readTree(valid);
        mutation.accept(node);
        return Arguments.of(scenario, json.writeValueAsString(node));
    }

    private static ObjectNode evidence(ObjectNode result) {
        return (ObjectNode) result.path("documentEvidence").get(0);
    }

    private static ObjectNode suggestion(ObjectNode result) {
        return result.putArray("writingSuggestions").addObject().put("kind", "RESUME")
                .put("experienceRef", "E1").put("documentCitationId", "D1")
                .put("companyIssueRef", "I1").put("focus", "외부 승인 처리의 정합성").put("nextStep", "재시도 기록 확인")
                .put("suggestion", "결제 API 재시도 처리").put("reason", "구현한 동작을 명시합니다.");
    }

    private static String validJson() throws IOException {
        return Files.readString(Path.of("docs/examples/guide-model-output.json"));
    }
}
