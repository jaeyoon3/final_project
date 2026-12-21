package com.ssafy.enterprise.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.ObjectMapper;
import com.ssafy.enterprise.company.GuideDisclosureEvidence;
import com.ssafy.enterprise.guide.ai.GuideGenerationException;
import com.ssafy.enterprise.guide.ai.GuideGenerationService;
import com.ssafy.enterprise.guide.dto.GuideGenerationInput;
import com.ssafy.enterprise.guide.persistence.GuidePersistenceService;
import com.ssafy.enterprise.guide.persistence.GuideQueryService;

class ApplicationGuideControllerTest {
    private final ObjectMapper json = new ObjectMapper();
    private final ApplicationService applications = mock(ApplicationService.class);
    private final GuideGenerationService generator = mock(GuideGenerationService.class);
    private final GuidePersistenceService guides = mock(GuidePersistenceService.class);
    private final TransactionTemplate transaction = mock(TransactionTemplate.class);
    private final GuideDisclosureEvidence disclosures = mock(GuideDisclosureEvidence.class);
    private final GuideQueryService query = mock(GuideQueryService.class);
    private final ApplicationGuideController controller = new ApplicationGuideController(applications, generator, guides,
            transaction, disclosures, query);

    private final GuideGenerationInput input = new GuideGenerationInput(31L, "백엔드", new GuideGenerationInput.UserDocument(
            21L, null, null, null, "F1"), null, "공고");

    @BeforeEach
    void noCachedGuide() {
        when(applications.reusableGuide(anyLong(), anyLong(), any(), anyString())).thenReturn(null);
    }

    @Test
    void generatesWithServerInputAndChecksSnapshotBeforeSaving() {
        var snapshot = json.createObjectNode().put("applicationRevision", 1);
        var generated = json.createObjectNode().put("applicationId", 31);
        when(applications.prepareGeneration(31, 7, 1, 21L)).thenReturn(new ApplicationService.GenerationRequest(input, snapshot, 12, List.of()));
        when(generator.prepareSaved(input, 7, null, false)).thenReturn(new GuideGenerationService.Prepared("key", () -> generated));
        when(transaction.execute(any())).thenAnswer(invocation -> invocation.<TransactionCallback<?>>getArgument(0)
                .doInTransaction(new SimpleTransactionStatus()));
        when(guides.saveOwned(31, 21, 7, generated)).thenReturn(generated);

        var result = controller.create(31, new ApplicationGuideController.Request(1, 21L), () -> "7");
        assertThat(result.path("applicationInput")).isEqualTo(snapshot);
        var ordered = inOrder(applications, generator, guides);
        ordered.verify(applications).prepareGeneration(31, 7, 1, 21L);
        ordered.verify(generator).prepareSaved(input, 7, null, false);
        ordered.verify(applications).reusableGuide(31, 7, snapshot, "key");
        ordered.verify(applications).requireCurrentSnapshot(31, 7, snapshot);
        ordered.verify(guides).saveOwned(31, 21, 7, generated);
        verifyNoInteractions(disclosures);
    }

    @Test
    void onlyPassesSavedApplicationInterestsAsSeparateMemberInput() {
        var snapshot = json.createObjectNode().put("applicationRevision", 1);
        var interests = snapshot.putObject("preparationContext");
        interests.putArray("keywords").add("GPUaaS");
        interests.putArray("disclosures").addObject().put("rceptNo", "20261116001319").put("title", "사용자 입력");
        interests.putArray("recentIssues").add("클라우드");
        var generated = json.createObjectNode().put("applicationId", 31);
        var ids = List.of("20261116001319");
        when(applications.prepareGeneration(31, 7, 1, 21L)).thenReturn(new ApplicationService.GenerationRequest(input, snapshot, 12, ids));
        var row = new GuideDisclosureEvidence.Filing(ids.getFirst(), "분기보고서", "2026-11-16", "https://dart.fss.or.kr/");
        when(disclosures.resolve(12, ids)).thenReturn(new GuideDisclosureEvidence.Evidence(List.of(row), "확인한 공시", null, 0));
        var verified = new GuideGenerationInput(31L, input.targetRole(), input.userDocument(),
                new GuideGenerationInput.CompanyReport("확인한 공시", null), input.postingText());
        when(generator.prepareSaved(verified, 7, interests, true))
                .thenReturn(new GuideGenerationService.Prepared("key", () -> generated));
        when(transaction.execute(any())).thenAnswer(invocation -> invocation.<TransactionCallback<?>>getArgument(0)
                .doInTransaction(new SimpleTransactionStatus()));
        when(guides.saveOwned(31, 21, 7, generated)).thenReturn(generated);
        var result = controller.create(31, new ApplicationGuideController.Request(1, 21L), () -> "7");
        assertThat(result.at("/applicationInput/preparationContext")).isEqualTo(interests);
        assertThat(input.hasCompanyReportText()).isFalse();
        assertThat(input.postingText()).isEqualTo("공고");
        assertThat(result.at("/verifiedDisclosures/0/title").asString()).isEqualTo("분기보고서");
        assertThat(result.at("/generation/reused").asBoolean()).isFalse();
        verify(generator).prepareSaved(verified, 7, interests, true);
        verify(applications).requireCurrentSnapshot(31, 7, snapshot);
    }

    @Test
    void keepsUnverifiedTitlesOutOfCompanyFactsAndReportsTheMissingCount() {
        var snapshot = json.createObjectNode().put("applicationRevision", 1);
        var interests = snapshot.putObject("preparationContext");
        interests.putArray("disclosures").addObject().put("rceptNo", "20260105000001").put("title", "확인되지 않은 제목");
        var ids = List.of("20260105000001");
        var legacy = new GuideGenerationInput(31L, input.targetRole(), input.userDocument(),
                new GuideGenerationInput.CompanyReport("선택하지 않은 과거 요약", null), input.postingText());
        var noReport = new GuideGenerationInput(31L, input.targetRole(), input.userDocument(),
                new GuideGenerationInput.CompanyReport(null, null), input.postingText());
        when(applications.prepareGeneration(31, 7, 1, 21L))
                .thenReturn(new ApplicationService.GenerationRequest(legacy, snapshot, 12, ids));
        when(disclosures.resolve(12, ids)).thenReturn(new GuideDisclosureEvidence.Evidence(List.of(), null, null, 1));
        var generated = json.createObjectNode().put("applicationId", 31);
        generated.putArray("warnings");
        when(generator.prepareSaved(noReport, 7, interests, true))
                .thenReturn(new GuideGenerationService.Prepared("absent", () -> generated));
        when(transaction.execute(any())).thenAnswer(invocation -> invocation.<TransactionCallback<?>>getArgument(0)
                .doInTransaction(new SimpleTransactionStatus()));
        when(guides.saveOwned(31, 21, 7, generated)).thenReturn(generated);
        var result = controller.create(31, new ApplicationGuideController.Request(1, 21L), () -> "7");
        assertThat(result.path("verifiedDisclosures").isEmpty()).isTrue();
        assertThat(result.path("unverifiedDisclosureCount").asInt()).isOne();
        assertThat(result.at("/warnings/0").asString()).contains("1건");
    }

    @Test
    void doesNotPublishWhenInputChangedDuringGeneration() {
        var snapshot = json.createObjectNode().put("applicationRevision", 1);
        when(applications.prepareGeneration(31, 7, 1, null)).thenReturn(new ApplicationService.GenerationRequest(input, snapshot, 12, List.of()));
        when(generator.prepareSaved(input, 7, null, false))
                .thenReturn(new GuideGenerationService.Prepared("key", json::createObjectNode));
        when(transaction.execute(any())).thenAnswer(invocation -> invocation.<TransactionCallback<?>>getArgument(0)
                .doInTransaction(new SimpleTransactionStatus()));
        doThrow(new GuideGenerationException("ERR_REVISION_CONFLICT", "changed")).when(applications).requireCurrentSnapshot(31, 7, snapshot);
        assertThatThrownBy(() -> controller.create(31, new ApplicationGuideController.Request(1, null), () -> "7"))
                .isInstanceOf(GuideGenerationException.class).hasMessage("changed");
        verifyNoInteractions(guides);
    }

    @Test
    void reusesOnlyAnOwnedGuideWithoutCallingTheModelOrSavingAgain() {
        var snapshot = json.createObjectNode().put("applicationRevision", 1);
        when(applications.prepareGeneration(31, 7, 1, null)).thenReturn(new ApplicationService.GenerationRequest(input, snapshot, 12, List.of()));
        when(generator.prepareSaved(input, 7, null, false)).thenReturn(new GuideGenerationService.Prepared(
                "same", () -> { throw new AssertionError("A cached request must not call GMS"); }));
        when(applications.reusableGuide(31, 7, snapshot, "same")).thenReturn(33L);
        when(query.findById(33L, 7)).thenReturn(json.createObjectNode().put("guideId", 33));
        var result = controller.create(31, new ApplicationGuideController.Request(1, null), () -> "7");
        assertThat(result.path("guideId").asLong()).isEqualTo(33);
        assertThat(result.at("/generation/reused").asBoolean()).isTrue();
        verifyNoInteractions(guides, disclosures);
    }

    @Test
    void forceRegenerateCreatesANewGuideWithoutReadingOrReplacingAnExistingGuide() {
        var snapshot = json.createObjectNode().put("applicationRevision", 1);
        var generated = json.createObjectNode().put("applicationId", 31);
        when(applications.prepareGeneration(31, 7, 1, 21L))
                .thenReturn(new ApplicationService.GenerationRequest(input, snapshot, 12, List.of()));
        when(generator.prepareSaved(input, 7, null, false))
                .thenReturn(new GuideGenerationService.Prepared("same", () -> generated));
        when(applications.reusableGuide(31, 7, snapshot, "same")).thenReturn(33L);
        when(transaction.execute(any())).thenAnswer(invocation -> invocation.<TransactionCallback<?>>getArgument(0)
                .doInTransaction(new SimpleTransactionStatus()));
        when(guides.saveOwned(31, 21, 7, generated)).thenAnswer(invocation -> generated.deepCopy().put("guideId", 34));
        var request = json.readValue("""
                {"expectedRevision":1,"documentId":21,"forceRegenerate":true}
                """, ApplicationGuideController.Request.class);
        var result = controller.create(31, request, () -> "7");
        assertThat(result.path("guideId").asLong()).isEqualTo(34);
        assertThat(result.at("/generation/reused").asBoolean()).isFalse();
        verify(applications, never()).reusableGuide(anyLong(), anyLong(), any(), anyString());
        verify(applications, times(2)).requireCurrentSnapshot(31, 7, snapshot);
        verify(applications, never()).deleteGuide(anyLong(), anyLong());
        verify(guides).saveOwned(31, 21, 7, generated);
        verifyNoInteractions(query);
    }

    @Test
    void missingOrFalseForceRegenerateStillReusesExistingGuides() {
        var snapshot = json.createObjectNode().put("applicationRevision", 1);
        when(applications.prepareGeneration(31, 7, 1, null))
                .thenReturn(new ApplicationService.GenerationRequest(input, snapshot, 12, List.of()));
        when(generator.prepareSaved(input, 7, null, false)).thenReturn(new GuideGenerationService.Prepared(
                "same", () -> { throw new AssertionError("A cached request must not call GMS"); }));
        when(applications.reusableGuide(31, 7, snapshot, "same")).thenReturn(33L);
        when(query.findById(33L, 7)).thenReturn(json.createObjectNode().put("guideId", 33));
        for (String body : List.of("{\"expectedRevision\":1}", "{\"expectedRevision\":1,\"forceRegenerate\":false}")) {
            var result = controller.create(31, json.readValue(body, ApplicationGuideController.Request.class), () -> "7");
            assertThat(result.path("guideId").asLong()).isEqualTo(33);
        }
        verifyNoInteractions(guides);
    }

    @Test
    void noExternalLookupsForAnotherMembersApplication() {
        when(applications.prepareGeneration(31, 9, 1, 21L))
                .thenThrow(new GuideGenerationException("ERR_NOT_FOUND", "not found"));
        assertThatThrownBy(() -> controller.create(31, new ApplicationGuideController.Request(1, 21L), () -> "9"))
                .isInstanceOf(GuideGenerationException.class);
        verifyNoInteractions(disclosures, generator, guides, query);
    }
}
