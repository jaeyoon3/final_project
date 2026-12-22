package com.ssafy.enterprise.experience;

import java.sql.Statement;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.ObjectMapper;
import com.ssafy.enterprise.guide.persistence.GuideQueryService;

@Service
public class GuideInterviewService {
    public record Start(Long guideId,String experienceRef,Boolean aiConsent) {}
    public record Answer(Integer expectedVersion,String answer,Boolean skip,Boolean finish,Boolean aiConsent) {}
    public record Confirm(Integer expectedVersion,String title,List<String> tags) {}
    public record Turn(String field,String question,String answer,boolean skipped,boolean aiGenerated) {}
    public record State(GuideInterviewQuestions.Candidate candidate,List<Turn> history,Map<String,String> starSummary,
                        Set<String> skipped,GuideInterviewQuestions.Question question,Long confirmedExperienceId) {}
    public record Session(long sessionId,long guideId,int version,State state,List<String> missingFields,
                          String suggestedTitle,List<String> suggestedTags,boolean completed) {}
    private record Row(long id,long guideId,int version,State state) {}
    private final JdbcTemplate jdbc;
    private final ObjectMapper json;
    private final GuideQueryService guides;
    private final ExperienceService experiences;
    private final GuideInterviewQuestions questions;

    public GuideInterviewService(JdbcTemplate jdbc,ObjectMapper json,GuideQueryService guides,ExperienceService experiences,GuideInterviewQuestions questions){
        this.jdbc=jdbc;this.json=json;this.guides=guides;this.experiences=experiences;this.questions=questions;
    }
    public List<GuideInterviewQuestions.Candidate> candidates(long owner,long guideId){
        return GuideInterviewQuestions.candidates(guides.findById(guideId,owner));
    }
    public Session start(long owner,Start body){
        if(body==null||body.guideId()==null||body.guideId()<=0)throw invalid();
        var candidates=candidates(owner,body.guideId());
        var candidate=candidates.stream().filter(c->body.experienceRef()==null||body.experienceRef().equals(c.experienceRef())).findFirst().orElseThrow(GuideInterviewService::missing);
        var next=questions.next(candidate,Map.of(),Set.of(),Boolean.TRUE.equals(body.aiConsent()));
        var state=new State(candidate,List.of(),Map.of(),Set.of(),next,null);
        var key=new GeneratedKeyHolder();
        jdbc.update(con->{
            var stmt=con.prepareStatement("INSERT INTO guide_experience_interviews(user_id,guide_id,state_json) VALUES(?,?,?)",Statement.RETURN_GENERATED_KEYS);
            stmt.setLong(1,owner);stmt.setLong(2,body.guideId());stmt.setString(3,json.writeValueAsString(state));return stmt;
        },key);
        return view(new Row(Objects.requireNonNull(key.getKey()).longValue(),body.guideId(),1,state));
    }
    public Session get(long owner,long id){return view(read(owner,id,false));}
    public List<Session> list(long owner,long guideId){
        guides.findById(guideId,owner);
        return jdbc.query("SELECT session_id,guide_id,version,state_json FROM guide_experience_interviews WHERE user_id=? AND guide_id=? ORDER BY updated_at DESC,session_id DESC LIMIT 30",
            (rs,n)->view(new Row(rs.getLong(1),rs.getLong(2),rs.getInt(3),json.readValue(rs.getString(4),State.class))),owner,guideId);
    }
    public Session answer(long owner,long id,Answer body){
        var row=read(owner,id,false);
        if(body==null)throw invalid();
        version(row,body.expectedVersion());
        var old=row.state();
        if(old.question()==null||old.confirmedExperienceId()!=null)throw conflict();
        boolean skip=Boolean.TRUE.equals(body.skip()),finish=Boolean.TRUE.equals(body.finish());
        String answer=ExperienceService.clean(body.answer(),4000);
        if((skip||finish)&&!answer.isBlank()||(!skip&&!finish&&answer.isBlank())||skip&&finish)throw invalid();
        var history=new ArrayList<>(old.history());
        var answers=new LinkedHashMap<>(old.starSummary());
        var skipped=new LinkedHashSet<>(old.skipped());
        var q=old.question();
        history.add(new Turn(q.field(),q.question(),answer,skip||finish,q.aiGenerated()));
        if(skip||finish)skipped.add(q.field());else answers.put(q.field(),answer);
        if(finish)for(String f:GuideInterviewQuestions.ORDER)if(!answers.containsKey(f))skipped.add(f);
        var next=questions.next(old.candidate(),answers,skipped,Boolean.TRUE.equals(body.aiConsent()));
        var state=new State(old.candidate(),List.copyOf(history),Map.copyOf(answers),Set.copyOf(skipped),next,null);
        update(owner,row,state);
        return view(new Row(id,row.guideId(),row.version()+1,state));
    }
    @Transactional
    public Session confirm(long owner,long id,Confirm body){
        var row=read(owner,id,true);
        if(body==null)throw invalid();
        version(row,body.expectedVersion());
        var old=row.state();
        if(old.question()!=null||old.confirmedExperienceId()!=null||old.starSummary().isEmpty())throw conflict();
        var c=old.candidate();
        String title=body.title()==null?c.title():body.title();
        List<String> tags=body.tags()==null?tags(old):body.tags();
        var source=c.evidence().stream().filter(e->"DOCUMENT".equals(e.type())&&e.documentId()!=null&&e.documentId()>0).findFirst();
        // An unavailable PDF may still leave confirmed user answers, but must not be saved as a readable source.
        Long doc=source.map(GuideInterviewQuestions.Evidence::documentId).orElse(null);
        Integer page=source.map(GuideInterviewQuestions.Evidence::page).orElse(null);
        if(doc!=null&&!"AVAILABLE".equals(experiences.sourceStatus(owner,doc))){doc=null;page=null;}
        if(page!=null&&page<=0)page=null;
        var a=old.starSummary();
        var saved=experiences.create(owner,new ExperienceService.Draft(title,tags,a.get("situation"),a.get("task"),a.get("action"),a.get("result"),doc,page,null));
        var state=new State(c,old.history(),a,old.skipped(),null,saved.experienceId());
        update(owner,row,state);
        return view(new Row(id,row.guideId(),row.version()+1,state));
    }
    public void delete(long owner,long id){
        if(jdbc.update("DELETE FROM guide_experience_interviews WHERE user_id=? AND session_id=?",owner,id)!=1)throw missing();
    }
    private Row read(long owner,long id,boolean lock){
        if(id<=0)throw invalid();
        var rows=jdbc.query("SELECT session_id,guide_id,version,state_json FROM guide_experience_interviews WHERE user_id=? AND session_id=?"+(lock?" FOR UPDATE":""),
            (rs,n)->new Row(rs.getLong(1),rs.getLong(2),rs.getInt(3),json.readValue(rs.getString(4),State.class)),owner,id);
        if(rows.isEmpty())throw missing();
        return rows.getFirst();
    }
    private void update(long owner,Row row,State state){
        if(jdbc.update("UPDATE guide_experience_interviews SET state_json=?,version=version+1 WHERE user_id=? AND session_id=? AND version=?",
            json.writeValueAsString(state),owner,row.id(),row.version())!=1)throw conflict();
    }
    private static Session view(Row row){
        var s=row.state();var missing=GuideInterviewQuestions.ORDER.stream().filter(f->!s.starSummary().containsKey(f)).toList();
        return new Session(row.id(),row.guideId(),row.version(),s,missing,s.candidate().title(),tags(s),s.question()==null);
    }
    private static List<String> tags(State s){return ExperienceInterview.tags(String.join(" ",s.starSummary().values()));}
    private static void version(Row row,Integer expected){if(expected==null||expected!=row.version())throw conflict();}
    private static ResponseStatusException invalid(){return new ResponseStatusException(HttpStatus.BAD_REQUEST,"인터뷰 입력을 확인해 주세요.");}
    private static ResponseStatusException missing(){return new ResponseStatusException(HttpStatus.NOT_FOUND,"가이드 경험 또는 인터뷰를 찾을 수 없습니다.");}
    private static ResponseStatusException conflict(){return new ResponseStatusException(HttpStatus.CONFLICT,"인터뷰 상태가 변경되었거나 저장 가능한 상태가 아닙니다.");}
}
