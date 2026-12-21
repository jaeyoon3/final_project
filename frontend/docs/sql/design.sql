-- 설계본 전용. app_user와 application을 가진 스키마에서 실행합니다.
-- 첫 결과는 제약 수, 둘째 결과는 점검 대상 행 또는 중복 그룹 수입니다.
SELECT CONSTRAINT_TYPE, COUNT(*) AS total
FROM information_schema.TABLE_CONSTRAINTS
WHERE TABLE_SCHEMA = DATABASE() GROUP BY CONSTRAINT_TYPE ORDER BY CONSTRAINT_TYPE;

SELECT 'application_missing_user' AS rule_name, COUNT(*) AS findings
FROM application a LEFT JOIN app_user u ON u.user_id = a.user_id WHERE u.user_id IS NULL
UNION ALL SELECT 'application_missing_company', COUNT(*)
FROM application a LEFT JOIN company c ON c.company_id = a.company_id WHERE c.company_id IS NULL
UNION ALL SELECT 'document_missing_user', COUNT(*)
FROM document d LEFT JOIN app_user u ON u.user_id = d.user_id WHERE u.user_id IS NULL
UNION ALL SELECT 'guide_missing_application', COUNT(*)
FROM guide g LEFT JOIN application a ON a.application_id = g.application_id WHERE a.application_id IS NULL
UNION ALL SELECT 'citation_missing_guide', COUNT(*)
FROM guide_citation c LEFT JOIN guide g ON g.guide_id = c.guide_id WHERE g.guide_id IS NULL
UNION ALL SELECT 'link_wrong_owner', COUNT(*)
FROM application_document l JOIN application a USING (application_id) JOIN document d USING (document_id)
WHERE a.user_id <> d.user_id
UNION ALL SELECT 'guide_document_wrong_owner', COUNT(*)
FROM guide_document l JOIN guide g USING (guide_id) JOIN application a USING (application_id)
JOIN document d USING (document_id) WHERE a.user_id <> d.user_id
UNION ALL SELECT 'analysis_wrong_company', COUNT(*)
FROM analysis_source x JOIN company_analysis a USING (analysis_id) JOIN company_source s USING (source_id)
WHERE a.company_id <> s.company_id
UNION ALL SELECT 'duplicate_source_groups', COUNT(*)
FROM (SELECT 1 FROM company_source GROUP BY company_id, provider, external_key HAVING COUNT(*) > 1) x
UNION ALL SELECT 'duplicate_analysis_version_groups', COUNT(*)
FROM (SELECT 1 FROM company_analysis GROUP BY company_id, version HAVING COUNT(*) > 1) x
UNION ALL SELECT 'duplicate_analysis_input_groups', COUNT(*)
FROM (SELECT 1 FROM company_analysis GROUP BY company_id, input_hash HAVING COUNT(*) > 1) x
UNION ALL SELECT 'duplicate_guide_version_groups', COUNT(*)
FROM (SELECT 1 FROM guide GROUP BY application_id, version HAVING COUNT(*) > 1) x
UNION ALL SELECT 'duplicate_guide_input_groups', COUNT(*)
FROM (SELECT 1 FROM guide GROUP BY application_id, input_hash HAVING COUNT(*) > 1) x;
