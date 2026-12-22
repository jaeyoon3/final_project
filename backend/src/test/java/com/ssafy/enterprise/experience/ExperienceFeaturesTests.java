package com.ssafy.enterprise.experience;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.beans.factory.ObjectProvider;
import tools.jackson.databind.ObjectMapper;

class ExperienceFeaturesTests {
    @Test
    void skippedResultStaysBlankAndOnlyOneMissingQuestionIsAsked() {
        @SuppressWarnings("unchecked") ObjectProvider<ChatClient.Builder> clients=mock(ObjectProvider.class);
        var interview=new ExperienceInterview(clients);
        var first=interview.next(new ExperienceInterview.Input("API 응답 형식이 달랐음","","","",List.of(),false));
        assertThat(first.field()).isEqualTo("task");
        assertThat(first.aiGenerated()).isFalse();
        var done=interview.next(new ExperienceInterview.Input("API 문제","연동","Swagger 정리","",List.of("result"),false));
        assertThat(done.completed()).isTrue();
        assertThat(done.starSummary().get("result")).isEmpty();
        assertThat(done.missingFields()).containsExactly("result");
        verifyNoInteractions(clients);
    }
    @Test
    void writingPlanKeepsSelectedSnapshotAndDoesNotInventAResult() {
        var json=new ObjectMapper();
        var guide=json.createObjectNode();
        guide.putArray("recommendedExperiences").addObject().put("id","E1").put("title","API 구현").put("reason","지원 직무 관련");
        var entry=new ExperienceService.Entry(1,2,"명세 조율",List.of("API"),"응답 불일치","연동","Swagger 정리","",null,null,"NONE",List.of());
        CoverLetterGuidance.append(guide,"협업 경험",List.of(entry),"백엔드","API 개발","");
        assertThat(guide.path("coverLetterGuidance").size()).isEqualTo(2);
        assertThat(guide.at("/coverLetterGuidance/1/missingFields/0").asString()).isEqualTo("result");
        assertThat(guide.at("/confirmedExperienceSnapshots/0/result").asString()).isEmpty();
        assertThat(guide.at("/confirmedExperienceSnapshots/0/version").asInt()).isEqualTo(2);
        assertThat(guide.at("/coverLetterGuidance/0/sourceType").asString()).isEqualTo("PDF");
        assertThat(guide.at("/coverLetterGuidance/0/writingFocus").asString()).isEqualTo("지원 직무 관련");
        assertThat(guide.at("/coverLetterGuidance/0/outline").size()).isEqualTo(4);
        assertThat(guide.at("/coverLetterGuidance/0/outline/0").asString()).contains("자소서 문항");
    }
}
