package com.ssafy.enterprise.experience;

import java.util.*;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

/** Derives writing directions from already validated AI recommendations and user-confirmed STAR facts.
 * Never invents a STAR answer; the outline contains prompts, not submitted essay text.
 */
public final class CoverLetterGuidance {
    private CoverLetterGuidance() {}
    public static void append(ObjectNode guide,String question,List<ExperienceService.Entry> selected,
                              String role,String posting,String companyText) {
        String prompt=ExperienceService.clean(question,2000);
        guide.put("essayQuestion",prompt);
        var rows=guide.putArray("coverLetterGuidance");
        for(JsonNode recommendation:guide.path("recommendedExperiences")) {
            var row=rows.addObject().put("sourceType","PDF")
                .put("title",recommendation.path("title").asString())
                .put("writingFocus",recommendation.path("reason").asString())
                .put("experienceRef",recommendation.path("id").asString());
            if(recommendation.has("evidence")) row.set("evidence",recommendation.get("evidence").deepCopy());
            outline(row,prompt);
        }
        var snapshots=guide.putArray("confirmedExperienceSnapshots");
        var recommendations=guide.putArray("confirmedExperienceRecommendations");
        var questions=guide.putArray("confirmedExperienceInterviewQuestions");
        String target=(String.valueOf(role)+" "+String.valueOf(posting)+" "+String.valueOf(companyText)).toLowerCase(Locale.ROOT);
        for(var e:selected) {
            var snap=snapshots.addObject().put("experienceId",e.experienceId()).put("version",e.version()).put("title",e.title())
                .put("situation",e.situation()).put("task",e.task()).put("action",e.action()).put("result",e.result())
                .put("sourceStatus",e.sourceStatus());
            if(e.sourceDocumentId()!=null) snap.put("sourceDocumentId",e.sourceDocumentId());
            if(e.sourcePage()!=null) snap.put("sourcePage",e.sourcePage());
            var tags=snap.putArray("tags");e.tags().forEach(tags::add);
            List<String> matches=e.tags().stream().filter(tag->target.contains(tag.toLowerCase(Locale.ROOT))).toList();
            var row=rows.addObject().put("sourceType","VAULT").put("title",e.title()).put("experienceId",e.experienceId())
                .put("writingFocus",matches.isEmpty()?"선택한 경험의 행동과 지원 직무의 연결점을 본인이 확인해 주세요."
                    :"채용·기업 자료의 일치 키워드 ("+String.join(", ",matches)+")를 본인의 실제 행동과 연결해 보세요.");
            var missing=row.putArray("missingFields");
            if(e.situation().isBlank())missing.add("situation");
            if(e.task().isBlank())missing.add("task");
            if(e.action().isBlank())missing.add("action");
            if(e.result().isBlank())missing.add("result");
            outline(row,prompt);
            var recommendation=recommendations.addObject().put("experienceId",e.experienceId()).put("title",e.title())
                .put("sourceType","USER_CONFIRMED").put("targetRole",role==null?"":role)
                .put("writingFocus",row.path("writingFocus").asString());
            recommendation.set("missingFields",missing.deepCopy());
            var facts=recommendation.putObject("confirmedFacts");
            facts.put("situation",e.situation()).put("task",e.task()).put("action",e.action()).put("result",e.result());
            row.set("confirmedFacts",facts.deepCopy());
            if(!e.action().isBlank()) questions.addObject().put("experienceId",e.experienceId())
                .put("question","이 경험에서 해당 행동이나 방법을 선택한 이유는 무엇이며 지원 직무에 어떻게 활용할 수 있나요?")
                .put("evidenceField","action").put("evidenceQuote",e.action()).put("sourceType","USER_CONFIRMED");
            if(!e.result().isBlank()) questions.addObject().put("experienceId",e.experienceId())
                .put("question","확인한 결과를 어떤 기준으로 판단했으며 본인의 기여는 무엇인가요?")
                .put("evidenceField","result").put("evidenceQuote",e.result()).put("sourceType","USER_CONFIRMED");
            else if(!e.action().isBlank()) questions.addObject().put("experienceId",e.experienceId())
                .put("question","기억나는 범위에서 행동 뒤 실제로 확인한 변화가 있었나요? 확인하지 못했다면 모른다고 답하세요.")
                .put("evidenceField","action").put("evidenceQuote",e.action()).put("sourceType","USER_CONFIRMED");
        }
    }
    private static void outline(ObjectNode row,String question){
        var outline=row.putArray("outline");
        if(!question.isBlank()) outline.add("제시된 자소서 문항에서 묻는 역량과 이 경험의 관련성을 먼저 확인한다.");
        outline.add("상황과 맡은 과제를 실제 자료 또는 기억에 근거해 설명한다.");
        outline.add("본인이 직접 선택한 행동과 그 이유를 중심으로 서술한다.");
        outline.add("확인된 결과와 배운 점만 사용한다. 모르는 수치와 결과는 미작성으로 남긴다.");
        outline.add("경험에서 얻은 역량을 지원 직무 및 기업의 확인된 요구와 연결한다.");
    }
}
