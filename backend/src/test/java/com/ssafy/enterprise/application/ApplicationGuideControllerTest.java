package com.ssafy.enterprise.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.ObjectMapper;
import com.ssafy.enterprise.guide.ai.GuideGenerationException;
import com.ssafy.enterprise.guide.ai.GuideGenerationService;
import com.ssafy.enterprise.guide.dto.GuideGenerationInput;
import com.ssafy.enterprise.guide.persistence.GuidePersistenceService;

class ApplicationGuideControllerTest {
    private final ObjectMapper json = new ObjectMapper();
    private final ApplicationService applications = mock(ApplicationService.class);
    private final GuideGenerationService generator = mock(GuideGenerationService.class);
    private final GuidePersistenceService guides = mock(GuidePersistenceService.class);
    private final TransactionTemplate transaction = mock(TransactionTemplate.class);
    private final ApplicationGuideController controller = new ApplicationGuideController(applications, generator, guides, transaction, mock(com.ssafy.enterprise.experience.ExperienceService.class), mock(com.ssafy.enterprise.experience.ConfirmedExperienceAiService.class));

    private final GuideGenerationInput input = new GuideGenerationInput(31L, "백엔드", new GuideGenerationInput.UserDocument(
            21L, null, null, null, "F1"), null, "공고");

    @Test
    void generatesWithServerInputAndChecksSnapshotBeforeSaving() {
        var snapshot = json.createObjectNode().put("applicationRevision", 1);
        var generated = json.createObjectNode().put("applicationId", 31);
        when(applications.prepareGeneration(31, 7, 1, 21L)).thenReturn(new ApplicationService.GenerationRequest(input, snapshot));
        when(generator.generate(input, 7)).thenReturn(generated);
        when(transaction.execute(any())).thenAnswer(invocation -> invocation.<TransactionCallback<?>>getArgument(0)
                .doInTransaction(new SimpleTransactionStatus()));
        when(guides.saveOwned(31, 21, 7, generated)).thenReturn(generated);

        var result = controller.create(31, new ApplicationGuideController.Request(1, 21L), () -> "7");
        assertThat(result.path("applicationInput")).isEqualTo(snapshot);
        var ordered = inOrder(applications, generator, guides);
        ordered.verify(applications).prepareGeneration(31, 7, 1, 21L);
        ordered.verify(generator).generate(input, 7);
        ordered.verify(applications).requireCurrentSnapshot(31, 7, snapshot);
        ordered.verify(guides).saveOwned(31, 21, 7, generated);
    }

    @Test
    void doesNotPublishWhenInputChangedDuringGeneration() {
        var snapshot = json.createObjectNode().put("applicationRevision", 1);
        when(applications.prepareGeneration(31, 7, 1, null)).thenReturn(new ApplicationService.GenerationRequest(input, snapshot));
        when(generator.generate(input, 7)).thenReturn(json.createObjectNode());
        when(transaction.execute(any())).thenAnswer(invocation -> invocation.<TransactionCallback<?>>getArgument(0)
                .doInTransaction(new SimpleTransactionStatus()));
        doThrow(new GuideGenerationException("ERR_REVISION_CONFLICT", "changed")).when(applications).requireCurrentSnapshot(31, 7, snapshot);
        assertThatThrownBy(() -> controller.create(31, new ApplicationGuideController.Request(1, null), () -> "7"))
                .isInstanceOf(GuideGenerationException.class).hasMessage("changed");
        verifyNoInteractions(guides);
    }
}
