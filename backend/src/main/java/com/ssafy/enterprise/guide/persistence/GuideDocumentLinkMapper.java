package com.ssafy.enterprise.guide.persistence;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface GuideDocumentLinkMapper {

    @Select("""
            SELECT a.user_id
            FROM applications a
            JOIN application_documents ad ON ad.application_id = a.application_id
            JOIN documents d ON d.document_id = ad.document_id AND d.user_id = a.user_id
            WHERE a.application_id = #{applicationId} AND d.document_id = #{documentId}
            AND NOT EXISTS (SELECT 1 FROM document_deletions x WHERE x.document_id=d.document_id)
            """)
    Long findLinkedOwner(@Param("applicationId") long applicationId, @Param("documentId") long documentId);
}
