package com.ssafy.enterprise.experience;

import java.util.*;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;
import com.ssafy.enterprise.guide.ai.GuideGenerationException;
import static org.assertj.core.api.Assertions.*;

class ConfirmedExperienceAiServiceTest {
    private final ExperienceService.Entry entry=new ExperienceService.Entry(1,1,"BOAT",List.of("개발"),"",
        "캘린더 서비스 개발","Spring Boot 백엔드와 MongoDB 설계","측정하지 못함",null,null,"NONE",List.of());
    private final Map<String,String> context=Map.of("ROLE","백엔드 개발자","POSTING","데이터베이스 설계 경험 우대");
    private ConfirmedExperienceAdvice output(String field,String quote) {
        var q=new ConfirmedExperienceAdvice.Question("TECHNICAL","MongoDB를 선택한 이유는 무엇인가요?","DB 설계 판단 확인",
                "실제 선택 기준을 설명하고 당시 검토하지 않은 조건은 인정한다.","관계형 DB를 쓴다면 어떤 부분을 바꾸겠나요?",field,quote);
        var q2=new ConfirmedExperienceAdvice.Question("REFLECTION","성능을 측정하지 않았다면 어떻게 확인했나요?","검증 범위 확인",
                "실제 확인한 기능과 확인 못한 수치를 구분한다.","다시 만든다면 어떤 지표를 수집하겠나요?","result","측정하지 못함");
        return new ConfirmedExperienceAdvice(List.of(new ConfirmedExperienceAdvice.Advice("1","MongoDB 설계 선택을 설명",
                List.of("개발 목표","DB 선택과 구현","검증과 한계"),List.of("선택 이유 확인"),"POSTING","데이터베이스 설계",List.of(q,q2))));
    }
    @Test void usesExactEvidencePreservesFactsAndAddsSpecificQuestions(){
        var advice=output("action","MongoDB 설계");
        ConfirmedExperienceAiService.validate(advice,List.of(entry),context);
        var guide=new ObjectMapper().createObjectNode();
        CoverLetterGuidance.append(guide,"",List.of(entry),"백엔드","데이터베이스","");
        ConfirmedExperienceAiService.apply(guide,advice,List.of(entry));
        assertThat(guide.at("/confirmedExperienceInterviewQuestions/0/question").asString()).contains("MongoDB");
        assertThat(guide.at("/confirmedExperienceInterviewQuestions/0/followUpQuestion").asString()).contains("관계형 DB");
        assertThat(guide.at("/confirmedExperienceSnapshots/0/result").asString()).isEqualTo("측정하지 못함");
        assertThat(guide.at("/coverLetterGuidance/0/writingFocus").asString()).contains("MongoDB");
    }
    @Test void rejectsFabricatedOrMissingEvidence(){
        assertThatThrownBy(()->ConfirmedExperienceAiService.validate(output("action","응답시간 50% 개선"),List.of(entry),context))
                .isInstanceOf(GuideGenerationException.class);
        assertThatThrownBy(()->ConfirmedExperienceAiService.validate(output("situation","임의 상황"),List.of(entry),context))
                .isInstanceOf(GuideGenerationException.class);
        assertThatThrownBy(()->ConfirmedExperienceAiService.validate(output("action","MongoDB"),List.of(entry),Map.of("POSTING","다른 공고")))
                .isInstanceOf(GuideGenerationException.class);
    }
}
