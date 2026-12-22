package com.ssafy.enterprise.experience;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.beans.factory.ObjectProvider;
import tools.jackson.databind.ObjectMapper;

class GuideInterviewQuestionsTest {
    @Test void firstQuestionUsesSavedCandidateWithoutPrepopulatingFacts() {
        var guide=new ObjectMapper().createObjectNode().put("targetRole","백엔드 개발자");
        var row=guide.putArray("recommendedExperiences").addObject().put("id","E1").put("title","API 명세 조율").put("reason","API 연동 요건");
        row.putArray("evidence").addObject().put("type","DOCUMENT").put("quote","Swagger로 명세를 정리").put("documentId",21).put("page",3);
        var c=GuideInterviewQuestions.candidates(guide).getFirst();
        @SuppressWarnings("unchecked") ObjectProvider<ChatClient.Builder> clients=mock(ObjectProvider.class);
        var questions=new GuideInterviewQuestions(clients);
        var first=questions.next(c,Map.of(),Set.of(),false);
        assertThat(first.field()).isEqualTo("action");
        assertThat(first.question()).contains("API 명세 조율");
        assertThat(questions.next(c,Map.of("action","Swagger로 명세 정리"),Set.of("situation","task"),false).field()).isEqualTo("result");
        assertThat(questions.next(c,Map.of("action","Swagger로 명세 정리"),Set.of("situation","task","result"),false)).isNull();
        verifyNoInteractions(clients);
    }
    @Test void candidateMustHaveDocumentEvidence() {
        var guide=new ObjectMapper().createObjectNode();
        guide.putArray("recommendedExperiences").addObject().put("title","근거 없음").put("id","E1");
        assertThat(GuideInterviewQuestions.candidates(guide)).isEmpty();
    }
    @Test void confirmedAnswersAreSeparateFromOriginalAiResultAndMissingResultRemainsBlank() {
        var guide=new ObjectMapper().createObjectNode();
        guide.putArray("recommendedExperiences").addObject().put("id","E1");
        var exp=new ExperienceService.Entry(42,1,"API",List.of("API"),"","","Swagger 작성","",null,null,"NONE",List.of());
        CoverLetterGuidance.append(guide,"협업",List.of(exp),"백엔드","API","");
        assertThat(guide.at("/recommendedExperiences/0/id").asString()).isEqualTo("E1");
        assertThat(guide.at("/confirmedExperienceRecommendations/0/confirmedFacts/result").asString()).isEmpty();
        assertThat(guide.at("/confirmedExperienceInterviewQuestions/0/evidenceQuote").asString()).isEqualTo("Swagger 작성");
    }
}
