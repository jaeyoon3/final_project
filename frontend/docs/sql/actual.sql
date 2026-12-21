-- 통합본 전용. users와 applications를 가진 스키마에서 실행합니다.
-- 첫 결과는 제약 수, 둘째 결과는 점검 대상 행 또는 중복 그룹 수입니다.
SELECT CONSTRAINT_TYPE, COUNT(*) AS total
FROM information_schema.TABLE_CONSTRAINTS
WHERE TABLE_SCHEMA = DATABASE() GROUP BY CONSTRAINT_TYPE ORDER BY CONSTRAINT_TYPE;

SELECT 'application_missing_user' AS rule_name, COUNT(*) AS findings
FROM applications a LEFT JOIN users u ON u.user_id = a.user_id WHERE u.user_id IS NULL
UNION ALL SELECT 'application_missing_company', COUNT(*)
FROM applications a LEFT JOIN companies c ON c.company_id = a.company_id WHERE c.company_id IS NULL
UNION ALL SELECT 'document_missing_user', COUNT(*)
FROM documents d LEFT JOIN users u ON u.user_id = d.user_id WHERE u.user_id IS NULL
UNION ALL SELECT 'guide_missing_application', COUNT(*)
FROM guides g LEFT JOIN applications a ON a.application_id = g.application_id WHERE a.application_id IS NULL
UNION ALL SELECT 'link_wrong_owner', COUNT(*)
FROM application_documents l JOIN applications a USING (application_id) JOIN documents d USING (document_id)
WHERE a.user_id <> d.user_id
UNION ALL SELECT 'broken_document_link', COUNT(*)
FROM application_documents l LEFT JOIN applications a USING (application_id) LEFT JOIN documents d USING (document_id)
WHERE a.application_id IS NULL OR d.document_id IS NULL
UNION ALL SELECT 'comparison_wrong_company', COUNT(*)
FROM company_disclosure_comparisons c JOIN company_sources s ON s.source_id = c.current_source_id
LEFT JOIN company_sources p ON p.source_id = c.previous_source_id
WHERE c.company_id <> s.company_id OR c.company_id <> p.company_id
UNION ALL SELECT 'source_previous_wrong_company', COUNT(*)
FROM company_sources s JOIN company_sources p ON p.source_id = s.previous_source_id WHERE s.company_id <> p.company_id
UNION ALL SELECT 'duplicate_source_groups', COUNT(*)
FROM (SELECT 1 FROM company_sources GROUP BY company_id, source_type, external_key HAVING COUNT(*) > 1) x
UNION ALL SELECT 'duplicate_analysis_version_groups', COUNT(*)
FROM (SELECT 1 FROM company_analysis_versions WHERE version_num IS NOT NULL GROUP BY company_id, version_num HAVING COUNT(*) > 1) x
UNION ALL SELECT 'duplicate_analysis_input_groups', COUNT(*)
FROM (SELECT 1 FROM company_analysis_versions GROUP BY company_id, input_hash HAVING COUNT(*) > 1) x;
