package com.ssafy.enterprise.application;

import java.time.LocalDateTime;
import java.util.List;
import org.apache.ibatis.annotations.*;

@Mapper
interface ApplicationMapper {
    record Row(long applicationId, long companyId, String companyName, String roleName,
               String postingText, String status, LocalDateTime createdAt, LocalDateTime updatedAt) {}
    record Document(long documentId, String fileName, String sourceStatus) {}
    record Revision(int revision, int postingVersion) {}
    record Guide(long guideId, LocalDateTime createdAt, String resultJson) {}
    record CompanyInput(Long analysisId, Long sourceId, String summary, String changeSummary) {}

    String SELECT = """
            SELECT a.application_id, a.company_id, c.name AS company_name, a.job_title AS role_name,
                   a.posting_text, a.status, a.created_at, a.updated_at
            FROM applications a JOIN companies c ON c.company_id=a.company_id
            WHERE a.user_id=#{owner}
            """;

    @Select(SELECT + " AND a.application_id=#{id}")
    Row find(long id, long owner);

    @Select("SELECT application_id FROM applications WHERE application_id=#{id} AND user_id=#{owner} FOR UPDATE")
    Long lock(long id, long owner);

    @Select(SELECT + " ORDER BY a.updated_at DESC, a.application_id DESC LIMIT #{size} OFFSET #{offset}")
    List<Row> list(long owner, int size, long offset);

    @Select("SELECT COUNT(*) FROM applications WHERE user_id=#{owner}")
    long count(long owner);

    @Select("SELECT company_id FROM companies WHERE company_id=#{id} FOR UPDATE")
    Long lockCompany(long id);

    @Select("""
            SELECT d.document_id FROM documents d WHERE d.document_id=#{id} AND d.user_id=#{owner} AND d.document_type='PDF'
            AND NOT EXISTS (SELECT 1 FROM document_deletions x WHERE x.document_id=d.document_id) FOR UPDATE
            """)
    Long lockDocument(long id, long owner);

    @Insert("""
            INSERT INTO applications(application_id,user_id,company_id,job_title,posting_text)
            VALUES(#{id},#{owner},#{company},#{role},#{posting,jdbcType=LONGVARCHAR})
            """)
    int insert(long id, long owner, long company, String role, String posting);

    @Update("""
            UPDATE applications SET job_title=#{role}, posting_text=#{posting,jdbcType=LONGVARCHAR}, updated_at=CURRENT_TIMESTAMP
            WHERE application_id=#{id} AND user_id=#{owner}
            """)
    int update(long id, long owner, String role, String posting);

    @Insert("INSERT INTO application_documents(application_id,document_id) VALUES(#{id},#{document})")
    void link(long id, long document);

    @Delete("DELETE FROM application_documents WHERE application_id=#{id}")
    void unlink(long id);

    @Select("""
            SELECT d.document_id,d.file_name,
              CASE WHEN x.document_id IS NULL THEN 'AVAILABLE' ELSE 'UNAVAILABLE' END AS source_status
            FROM application_documents ad
            JOIN documents d ON d.document_id=ad.document_id
            JOIN applications a ON a.application_id=ad.application_id AND a.user_id=d.user_id
            LEFT JOIN document_deletions x ON x.document_id=d.document_id
            WHERE ad.application_id=#{id} AND a.user_id=#{owner} ORDER BY d.document_id
            """)
    List<Document> documents(long id, long owner);

    @Select("SELECT revision,posting_version FROM application_revisions WHERE application_id=#{id} ORDER BY revision DESC LIMIT 1")
    Revision latestRevision(long id);

    @Insert("""
            INSERT INTO application_revisions(application_id,revision,posting_version,job_title,posting_text,document_ids)
            VALUES(#{id},#{revision},#{postingVersion},#{role},#{posting,jdbcType=LONGVARCHAR},#{documents})
            """)
    void revision(long id, int revision, int postingVersion, String role, String posting, String documents);

    @Select("SELECT guide_id,created_at,result_json FROM guides WHERE application_id=#{id} ORDER BY created_at DESC,guide_id DESC")
    List<Guide> guides(long id);

    @Select("""
            SELECT (SELECT analysis_id FROM company_analysis_versions WHERE company_id=c.company_id
                    AND version_num IS NOT NULL ORDER BY version_num DESC LIMIT 1) AS analysis_id,
                   s.source_id, s.summary, s.change_summary
            FROM companies c LEFT JOIN company_sources s ON s.source_id=(
                SELECT source_id FROM company_sources WHERE company_id=c.company_id AND source_type='DART_REPORT'
                AND (summary IS NOT NULL OR change_summary IS NOT NULL)
                ORDER BY published_at DESC, source_id DESC LIMIT 1)
            WHERE c.company_id=#{company}
            """)
    CompanyInput companyInput(long company);

    @Select("SELECT application_id FROM guides WHERE guide_id=#{guide}")
    Long guideApplication(long guide);

    @Delete("DELETE FROM guides WHERE guide_id=#{guide} AND application_id=#{application}")
    int deleteGuide(long guide, long application);

    @Delete("DELETE FROM guides WHERE application_id=#{id}")
    void deleteGuides(long id);

    @Delete("DELETE FROM applications WHERE application_id=#{id} AND user_id=#{owner}")
    void delete(long id, long owner);
}
