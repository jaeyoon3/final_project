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
    void acceptsOnlyReportBodyAndNotFilingTitlesOrGeneratedChangeLabels() throws IOException {
        var node = (ObjectNode) json.readTree(validJson());
        var issue = (ObjectNode) node.at("/companyIssues/0");
        var receipts = "[공시 접수] 20261112000001 · 2026-11-12 · 데이터 연계 보고서";
        var changes = "접수번호 · ADDED · 데이터 연계\n이전 발췌: (해당 절의 인용 없음)\n현재 발췌: 전산망 점검";
        var originals = input();
        var metadata = new GuideGenerationInput.CompanyReport(receipts, changes);
        assertThat(GuideIssueEvidence.matches(GuideAiResultParser.parse(node.toString()).companyIssues().getFirst(), metadata))
                .isFalse();
        var selected = new GuideGenerationInput.CompanyReport(receipts + "\n[보고서 발췌] 20261112000001 · 사업 · 활동 · 데이터 연계 확대", changes);
        assertThat(GuideIssueEvidence.matches(GuideAiResultParser.parse(node.toString()).companyIssues().getFirst(), selected))
                .isTrue();
        issue.putArray("companyCitationIds").add("C1_CHANGE_SUMMARY");
        assertThat(GuideIssueEvidence.matches(GuideAiResultParser.parse(node.toString()).companyIssues().getFirst(), selected))
                .isFalse();
        var changeOnly = new GuideGenerationInput.CompanyReport(receipts, changes.replace("전산망 점검", "데이터 연계 확대"));
        var request = new GuideGenerationInput(originals.applicationId(), originals.targetRole(), originals.userDocument(),
                changeOnly, originals.postingText());
        GuideResultValidator.validate(GuideAiResultParser.parse(node.toString()), request, 3);
    }

    @Test
    void missingQuoteMarkerCannotBeAnIssue() throws IOException {
        var node = (ObjectNode) json.readTree(validJson());
        ((ObjectNode) node.at("/companyIssues/0")).put("sourcePhrase", "해당 절의 인용 없음");
        var report = new GuideGenerationInput.CompanyReport(
                "[보고서 발췌] 20261112000001 · 사업 · 활동 · (해당 절의 인용 없음)", null);
        assertThat(GuideIssueEvidence.matches(GuideAiResultParser.parse(node.toString()).companyIssues().getFirst(),
                report)).isFalse();
    }

    @Test
    void roleOnlyPracticeNeedsAnExplanationAndCannotKeepStaleIssueLinks() throws IOException {
        var node = (ObjectNode) json.readTree(validJson());
        node.putArray("companyIssues");
        experience(node).putArray("companyIssueIds");
        question(node).put("companyIssueRef", "").put("question", "외부 결제 승인 후 저장이 실패하면 무엇을 확인할까요?");
        var advice = suggestion(node).put("companyIssueRef", "").put("reason", "재시도 시 중복 차단 원리를 설명합니다.");
        node.putArray("warnings").add("직무와 연결 가능한 회사 근거가 없습니다.");
        GuideResultValidator.validate(GuideAiResultParser.parse(node.toString()), input(), 3);
        advice.put("companyIssueRef", "I1");
        assertThatThrownBy(() -> GuideResultValidator.validate(GuideAiResultParser.parse(node.toString()), input(), 3))
                .isInstanceOf(GuideGenerationException.class);
        advice.put("companyIssueRef", "");
        node.putArray("warnings");
        assertThatThrownBy(() -> GuideResultValidator.validate(GuideAiResultParser.parse(node.toString()), input(), 3))
                .isInstanceOf(GuideGenerationException.class);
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
                modified("invented issue phrase", valid, node -> ((ObjectNode) node.at("/companyIssues/0")).put("sourcePhrase", "공시에 없는 사례")),
                modified("phrase outside cited summary", valid, node -> {
                    var issue = (ObjectNode) node.at("/companyIssues/0");
                    issue.putArray("companyCitationIds").add("C1_SUMMARY");
                    issue.put("sourcePhrase", "테스트 자동화");
                    question(node).put("question", "테스트 자동화를 어떻게 할까요?");
                }),
                modified("question without issue", valid, node -> question(node).put("companyIssueRef", "")),
                modified("question on an unlinked issue", valid, node -> experience(node).putArray("companyIssueIds")),
                modified("generic question with correct ID", valid, node -> question(node).put("question", "가장 힘들었던 일은 무엇인가요?")),
                modified("missing answer direction", valid, node -> question(node).put("answerGuide", " ")),
                modified("writing on unknown issue", valid, node -> suggestion(node).put("companyIssueRef", "I2")),
                modified("generic feedback with correct ID", valid, node -> suggestion(node).put("reason", "더 구체적으로 작성하세요.")),
                modified("empty focus", valid, node -> suggestion(node).put("focus", "")),
                modified("no next step", valid, node -> suggestion(node).put("nextStep", " ")),
                modified("missing questions", valid, node -> node.putArray("interviewQuestions")),
                modified("more than three questions", valid, node -> {
                    for (int n = 2; n <= 4; n++) {
                        node.withArray("interviewQuestions").add(question(node).deepCopy().put("id", "Q" + n)
                                .put("question", "데이터 연계 단계 " + n + "에서 어떤 근거를 확인했나요?"));
                    }
                }),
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
                .put("companyIssueRef", "I1").put("focus", "외부 승인 처리의 정합성").put("nextStep", "재시도 기록 확인")
                .put("suggestion", "결제 승인 재시도 로직을 구현했습니다.").put("reason", "데이터 연계 단계의 중복을 막는 판단을 설명합니다.");
    }

    private static String validJson() throws IOException { return Files.readString(Path.of("docs/examples/guide-model-output.json")); }
    private static GuideGenerationInput input() {
        return json.readValue(Path.of("docs/examples/guide-local-input.json").toFile(), GuideGenerationInput.class);
    }
}
