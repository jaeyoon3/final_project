package com.ssafy.enterprise.guide.ai;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.support.StaticListableBeanFactory;
import org.springframework.transaction.CannotCreateTransactionException;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;

import com.ssafy.enterprise.guide.dto.GuideGenerationInput;
import com.ssafy.enterprise.guide.persistence.GuidePersistenceService;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class GuideCreationServiceTests {

    private final GuideGenerationService generator = mock(GuideGenerationService.class);
    private final GuidePersistenceService store = mock(GuidePersistenceService.class);
    private final GuideGenerationInput input = new GuideGenerationInput(31L, "백엔드 개발자",
            new GuideGenerationInput.UserDocument(17L, "fixture.pdf", "unused", null, "F1"), null, "posting");
    private final ObjectNode generated = new ObjectMapper().createObjectNode().put("applicationId", 31);

    @Test
    void checksApplicationThenGeneratesAndSaves() {
        when(generator.generate(input)).thenReturn(generated);
        when(store.save(31L, generated)).thenReturn(generated);
        assertThat(service(true, true).create(input)).isSameAs(generated);
        var order = inOrder(store, generator);
        order.verify(store).requireApplication(31L);
        order.verify(generator).generate(input);
        order.verify(store).save(31L, generated);
    }

    @Test
    void doesNotGenerateIfApplicationDoesNotExist() {
        doThrow(new GuideGenerationException("ERR_NOT_FOUND", "Missing application")).when(store).requireApplication(31L);
        assertThatThrownBy(() -> service(true, true).create(input)).isInstanceOf(GuideGenerationException.class);
        verifyNoInteractions(generator);
    }

    @Test
    void doesNotSaveIfGenerationFailsValidation() {
        when(generator.generate(input)).thenThrow(new GuideGenerationException("ERR_AI_INVALID_RESULT", "Invalid guide"));
        assertThatThrownBy(() -> service(true, true).create(input)).isInstanceOf(GuideGenerationException.class);
        var order = inOrder(store);
        order.verify(store).requireApplication(31L);
        order.verifyNoMoreInteractions();
    }

    @Test
    void keepsFileOnlyModeWithoutDatabase() {
        when(generator.generate(input)).thenReturn(generated);
        assertThat(service(false, false).create(input)).isSameAs(generated);
        verifyNoInteractions(store);
    }

    @Test
    void failsBeforeAiWhenDatabaseModeIsNotConfigured() {
        assertThatThrownBy(() -> service(true, false).create(input)).isInstanceOf(GuideGenerationException.class);
        verifyNoInteractions(generator);
    }

    @Test
    void hidesTransactionFailureDetails() {
        when(generator.generate(input)).thenReturn(generated);
        when(store.save(eq(31L), any())).thenThrow(new CannotCreateTransactionException("private database details"));
        assertThatThrownBy(() -> service(true, true).create(input))
                .isInstanceOf(GuideGenerationException.class).hasNoCause().hasMessageNotContaining("private database details")
                .satisfies(error -> assertThat(((GuideGenerationException) error).code()).isEqualTo("ERR_DB_UNAVAILABLE"));
    }

    private GuideCreationService service(boolean enabled, boolean configured) {
        var beans = new StaticListableBeanFactory();
        if (configured) beans.addBean("store", store);
        return new GuideCreationService(generator, beans.getBeanProvider(GuidePersistenceService.class), enabled);
    }
}
