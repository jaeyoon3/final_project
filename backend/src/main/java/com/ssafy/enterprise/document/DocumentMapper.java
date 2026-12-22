package com.ssafy.enterprise.document;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

/** PDF 원본과 연결되는 문서 정보를 저장하고, 회원별 목록·상세 조회를 수행하는 MyBatis 매퍼다. */
@Mapper
interface DocumentMapper {

    @Insert("""
            INSERT INTO documents (user_id, document_type, file_name, file_path)
            VALUES (#{userId}, 'PDF', #{fileName}, #{filePath})
            """)
    // MySQL이 발급한 AUTO_INCREMENT 값을 입력 Map의 documentId에 돌려준다.
    @Options(useGeneratedKeys = true, keyProperty = "documentId", keyColumn = "document_id")
    void insert(Map<String, Object> document);

    @Select("""
            SELECT document_id, file_name, created_at FROM documents
            WHERE user_id = #{userId} AND document_type = 'PDF' ORDER BY document_id DESC
            """)
    List<DocumentRow> findAllByOwner(long userId);

    // 이전 지원 버전도 PDF 원본을 참조한다. 버전 도입 전 저장한 지원 건은 현재 연결로 집계한다.
    @Select("""
            SELECT ad.application_id, CONCAT('[', ad.document_id, ']') AS document_ids
            FROM applications a JOIN application_documents ad ON ad.application_id = a.application_id
            WHERE a.user_id = #{userId}
            UNION
            SELECT r.application_id, r.document_ids
            FROM applications a JOIN application_revisions r ON r.application_id = a.application_id
            WHERE a.user_id = #{userId}
            """)
    List<Usage> findUsageByOwner(long userId);

    @Select("""
            SELECT file_name, file_path FROM documents
            WHERE document_id = #{id} AND user_id = #{owner} AND document_type = 'PDF' FOR UPDATE
            """)
    StoredPdf lockOwnedPdf(long id, long owner);

    @Update("""
            UPDATE documents SET file_name = #{name}
            WHERE document_id = #{id} AND user_id = #{owner} AND document_type = 'PDF'
            """)
    int rename(long id, long owner, String name);

    @Delete("DELETE FROM documents WHERE document_id = #{id} AND user_id = #{owner} AND document_type = 'PDF'")
    int delete(long id, long owner);

    @Select("SELECT COUNT(*) FROM documents WHERE file_path = #{filePath}")
    long countByPath(String filePath);

    // 문서 ID와 소유자 ID를 함께 조회해 다른 회원의 문서가 API 응답에 섞이지 않게 한다.
    @Select("""
            SELECT document_id, file_name FROM documents
            WHERE document_id = #{documentId} AND user_id = #{userId}
            """)
    DocumentSummary findByIdAndOwner(@Param("documentId") long documentId, @Param("userId") long userId);

    // 파일 경로는 원본을 여는 서버 내부 코드에만 제공한다. 문서 상세 응답에는 포함하지 않는다.
    @Select("""
            SELECT file_name, file_path FROM documents
            WHERE document_id = #{documentId} AND user_id = #{userId} AND document_type = 'PDF'
            """)
    StoredPdf findPdfByIdAndOwner(@Param("documentId") long documentId, @Param("userId") long userId);

    /** 화면에 공개하는 문서 정보다. 서버 저장 경로는 포함하지 않는다. */
    record DocumentSummary(long documentId, String fileName) {
    }

    record StoredPdf(String fileName, String filePath) {
    }

    record DocumentRow(long documentId, String fileName, LocalDateTime createdAt) {}

    record Usage(long applicationId, String documentIds) {}
}
