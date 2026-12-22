package com.ssafy.enterprise.experience;

import java.sql.Statement;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import com.ssafy.enterprise.document.DocumentFileService;

@Service
public class ExperienceService {
    public record Draft(String title, List<String> tags, String situation, String task, String action,
                        String result, Long sourceDocumentId, Integer sourcePage, Integer expectedVersion) {}
    public record Entry(long experienceId, int version, String title, List<String> tags, String situation,
                        String task, String action, String result, Long sourceDocumentId, Integer sourcePage,
                        String sourceStatus, List<Use> usage) {}
    public record Use(long applicationId, String companyName, String roleName) {}

    private static final String COLUMNS = "experience_id, version, title, tags, situation, task, action_text, result_text, source_document_id, source_page";
    private final JdbcTemplate jdbc;
    private final DocumentFileService files;
    public ExperienceService(JdbcTemplate jdbc, DocumentFileService files) { this.jdbc=jdbc; this.files=files; }

    public List<Entry> search(long owner, String keyword, String company) {
        String q=clean(keyword, 200), c=clean(company, 200);
        var rows=jdbc.query("SELECT "+COLUMNS+" FROM user_experiences e WHERE user_id=? "
                +"AND (?='' OR LOCATE(?,title)>0 OR LOCATE(?,tags)>0) "
                +"AND (?='' OR EXISTS(SELECT 1 FROM application_experience_uses u JOIN applications a ON a.application_id=u.application_id "
                +"JOIN companies co ON co.company_id=a.company_id WHERE u.experience_id=e.experience_id AND a.user_id=? AND LOCATE(?,co.name)>0)) "
                +"ORDER BY updated_at DESC, experience_id DESC LIMIT 100", this::row, owner,q,q,q,c,owner,c);
        return rows.stream().map(e -> enrich(e, owner)).toList();
    }

    @Transactional
    public Entry create(long owner, Draft draft) {
        var d=normalize(draft);
        checkSource(owner,d.sourceDocumentId());
        var key=new GeneratedKeyHolder();
        jdbc.update(con -> {
            var stmt=con.prepareStatement("INSERT INTO user_experiences(user_id,title,tags,situation,task,action_text,result_text,source_document_id,source_page) VALUES(?,?,?,?,?,?,?,?,?)",Statement.RETURN_GENERATED_KEYS);
            Object[] vals={owner,d.title(),String.join("\n",d.tags()),d.situation(),d.task(),d.action(),d.result(),d.sourceDocumentId(),d.sourcePage()};
            for(int i=0;i<vals.length;i++) stmt.setObject(i+1,vals[i]);
            return stmt;
        },key);
        return get(owner,Objects.requireNonNull(key.getKey()).longValue());
    }

    @Transactional
    public Entry update(long owner,long id,Draft draft) {
        var previous=raw(owner,id,true);
        var d=normalize(draft);
        if(d.expectedVersion()==null || d.expectedVersion()!=previous.version()) throw conflict();
        if(!Objects.equals(previous.sourceDocumentId(),d.sourceDocumentId())) checkSource(owner,d.sourceDocumentId());
        jdbc.update("UPDATE user_experiences SET title=?,tags=?,situation=?,task=?,action_text=?,result_text=?,source_document_id=?,source_page=?,version=version+1 WHERE experience_id=? AND user_id=?",
                d.title(),String.join("\n",d.tags()),d.situation(),d.task(),d.action(),d.result(),d.sourceDocumentId(),d.sourcePage(),id,owner);
        return get(owner,id);
    }

    @Transactional
    public void delete(long owner,long id) {
        if(jdbc.update("DELETE FROM user_experiences WHERE experience_id=? AND user_id=?",id,owner)!=1) throw missing();
    }

    public Entry get(long owner,long id) { return enrich(raw(owner,id,false),owner); }

    /** Only explicitly saved and owner-selected entries are allowed to enter a guide. */
    public List<Entry> selected(long owner,List<Long> ids) {
        if(ids==null || ids.isEmpty()) return List.of();
        if(ids.size()>5 || ids.stream().anyMatch(id -> id==null || id<=0) || new HashSet<>(ids).size()!=ids.size()) throw invalid("경험을 최대 5개 선택해 주세요.");
        return ids.stream().map(id->get(owner,id)).toList();
    }

    /** Run within the guide save transaction. A changed/deleted experience cannot be silently used. */
    public void linkCurrent(long owner,long applicationId,List<Entry> snapshots) {
        for(var e:snapshots.stream().sorted(Comparator.comparingLong(Entry::experienceId)).toList()) {
            Entry latest;
            try { latest=raw(owner,e.experienceId(),true); }
            catch(ResponseStatusException ex) { if(ex.getStatusCode()==HttpStatus.NOT_FOUND) throw conflict(); throw ex; }
            if(latest.version()!=e.version()) throw conflict();
            jdbc.update("INSERT INTO application_experience_uses(application_id,experience_id) VALUES(?,?) ON DUPLICATE KEY UPDATE last_used_at=CURRENT_TIMESTAMP(6)",applicationId,e.experienceId());
        }
    }

    private Entry row(java.sql.ResultSet rs,int n) throws java.sql.SQLException {
        return new Entry(rs.getLong("experience_id"),rs.getInt("version"),rs.getString("title"),
            rs.getString("tags").isBlank()?List.of():List.of(rs.getString("tags").split("\n")),
            rs.getString("situation"),rs.getString("task"),rs.getString("action_text"),rs.getString("result_text"),
            rs.getObject("source_document_id",Long.class),rs.getObject("source_page",Integer.class),"NONE",List.of());
    }
    private Entry raw(long owner,long id,boolean lock) {
        var rows=jdbc.query("SELECT "+COLUMNS+" FROM user_experiences WHERE user_id=? AND experience_id=?"+(lock?" FOR UPDATE":""),this::row,owner,id);
        if(rows.isEmpty()) throw missing();
        return rows.getFirst();
    }
    private Entry enrich(Entry e,long owner) {
        String status=sourceStatus(owner,e.sourceDocumentId());
        var uses=jdbc.query("SELECT a.application_id, c.name, a.job_title FROM application_experience_uses u JOIN applications a ON a.application_id=u.application_id JOIN companies c ON c.company_id=a.company_id WHERE u.experience_id=? AND a.user_id=? ORDER BY u.last_used_at DESC",
                (rs,n)->new Use(rs.getLong(1),rs.getString(2),rs.getString(3)),e.experienceId(),owner);
        return new Entry(e.experienceId(),e.version(),e.title(),e.tags(),e.situation(),e.task(),e.action(),e.result(),e.sourceDocumentId(),e.sourcePage(),status,uses);
    }
    public String sourceStatus(long owner,Long docId) {
        if(docId==null) return "NONE";
        try(var pdf=files.openOwnedPdf(docId,owner)) { return "AVAILABLE"; }
        catch(java.io.IOException | ResponseStatusException ex) { return "UNAVAILABLE"; }
    }
    private void checkSource(long owner,Long id) { if(id!=null && !"AVAILABLE".equals(sourceStatus(owner,id))) throw missing(); }
    static String clean(String value,int max) {
        String s=value==null?"":value.strip();
        if(s.length()>max) throw invalid("입력 길이 제한을 확인해 주세요.");
        return s;
    }
    static Draft normalize(Draft d) {
        if(d==null) throw invalid("경험 입력이 필요합니다.");
        String title=clean(d.title(),200);
        if(title.isEmpty()) throw invalid("경험 제목을 입력해 주세요.");
        var tags=new LinkedHashSet<String>();
        if(d.tags()!=null) {
            if(d.tags().size()>10) throw invalid("태그는 최대 10개입니다.");
            for(String t:d.tags()){String v=clean(t,40);if(!v.isBlank() && !v.contains("\n")&&!v.contains("\r"))tags.add(v);}
        }
        if(d.sourceDocumentId()!=null && d.sourceDocumentId()<=0 || d.sourcePage()!=null && (d.sourcePage()<=0 || d.sourceDocumentId()==null)) throw invalid("출처 문서와 페이지를 확인해 주세요.");
        String s=clean(d.situation(),4000),t=clean(d.task(),4000),a=clean(d.action(),4000),r=clean(d.result(),4000);
        if(s.isEmpty()&&t.isEmpty()&&a.isEmpty()&&r.isEmpty()) throw invalid("경험 내용을 한 가지 이상 입력해 주세요.");
        return new Draft(title,List.copyOf(tags),s,t,a,r,d.sourceDocumentId(),d.sourcePage(),d.expectedVersion());
    }
    private static ResponseStatusException invalid(String msg){return new ResponseStatusException(HttpStatus.BAD_REQUEST,msg);}
    private static ResponseStatusException missing(){return new ResponseStatusException(HttpStatus.NOT_FOUND,"경험 또는 자료를 찾을 수 없습니다.");}
    private static ResponseStatusException conflict(){return new ResponseStatusException(HttpStatus.CONFLICT,"경험이 변경되었습니다. 다시 확인해 주세요.");}
}
