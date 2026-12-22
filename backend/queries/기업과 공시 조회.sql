-- 기업 목록과 실제 공시 원문이 저장된 두 기업을 확인한다.
SELECT c.name AS 기업명,
       c.corp_code AS DART고유번호,
       s.external_key AS 접수번호,
       s.title AS 보고서,
       DATE(s.published_at) AS 접수일,
       OCTET_LENGTH(s.raw_data) AS 원문바이트,
       (SELECT COUNT(*) FROM career_dev.companies) AS 전체기업수,
       s.source_url AS 공개원문
FROM career_dev.companies AS c
JOIN career_dev.company_sources AS s ON s.company_id = c.company_id
WHERE s.source_type = 'DART_REPORT'
  AND c.corp_code IN ('00266961', '00126380')
ORDER BY c.company_id, s.published_at DESC;

-- D 가이드 입력 예시. 삼성전자의 마지막 성공 비교에 연결된 공시에서 두 값만 읽는다.
SELECT JSON_OBJECT('summary', s.summary, 'change_summary', s.change_summary) AS company_report
FROM career_dev.companies AS c
JOIN career_dev.company_disclosure_comparisons AS d ON d.company_id = c.company_id
JOIN career_dev.company_sources AS s ON s.company_id = d.company_id AND s.source_id = d.current_source_id
WHERE c.corp_code = '00126380' AND d.result_json IS NOT NULL
ORDER BY d.comparison_id DESC
LIMIT 1;
