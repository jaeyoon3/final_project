package com.ssafy.enterprise.document;

import java.util.List;
import java.util.Map;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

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

    @Select("SELECT user_id FROM users WHERE user_id=#{userId} FOR UPDATE")
    Long lockOwner(long userId);

    @Select("""
            SELECT COUNT(*) FROM documents d WHERE user_id=#{userId} AND document_type='PDF'
            AND NOT EXISTS (SELECT 1 FROM document_deletions x WHERE x.document_id=d.document_id)
            """)
    int countActive(long userId);

    @Select("""
            SELECT d.document_id, d.file_name FROM documents d
            WHERE user_id = #{userId} AND document_type='PDF'
            AND NOT EXISTS (SELECT 1 FROM document_deletions x WHERE x.document_id=d.document_id)
            ORDER BY d.document_id DESC
            """)
    List<DocumentSummary> findAllByOwner(long userId);

    // 문서 ID와 소유자 ID를 함께 조회해 다른 회원의 문서가 API 응답에 섞이지 않게 한다.
    @Select("""
            SELECT d.document_id, d.file_name FROM documents d
            WHERE d.document_id = #{documentId} AND user_id = #{userId} AND document_type='PDF'
            AND NOT EXISTS (SELECT 1 FROM document_deletions x WHERE x.document_id=d.document_id)
            """)
    DocumentSummary findByIdAndOwner(@Param("documentId") long documentId, @Param("userId") long userId);

    // 파일 경로는 원본을 여는 서버 내부 코드에만 제공한다. 문서 상세 응답에는 포함하지 않는다.
    @Select("""
            SELECT d.file_name, d.file_path FROM documents d
            WHERE d.document_id = #{documentId} AND user_id = #{userId} AND document_type = 'PDF'
            AND NOT EXISTS (SELECT 1 FROM document_deletions x WHERE x.document_id=d.document_id)
            """)
    StoredPdf findPdfByIdAndOwner(@Param("documentId") long documentId, @Param("userId") long userId);

    @Select("""
            SELECT d.file_name, d.file_path FROM documents d
            WHERE d.document_id=#{documentId} AND d.user_id=#{userId} AND d.document_type='PDF'
            FOR UPDATE
            """)
    StoredPdf lockPdf(@Param("documentId") long documentId,@Param("userId") long userId);

    @Select("SELECT COUNT(*) FROM document_deletions WHERE document_id=#{documentId}")
    int isDeleted(long documentId);

    @Insert("INSERT INTO document_deletions(document_id) VALUES(#{documentId})")
    void markDeleted(long documentId);

    /** 화면에 공개하는 문서 정보다. 서버 저장 경로는 포함하지 않는다. */
    record DocumentSummary(long documentId, String fileName) {
    }

    record StoredPdf(String fileName, String filePath) {
    }
}
