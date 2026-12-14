-- A saved comparison, separate from all OpenDART data. Keep the rows for guide inspection.
START TRANSACTION;
SET @name = CONCAT('통합테스트 가상기업 ', HEX(RANDOM_BYTES(12)));
INSERT INTO companies (name) VALUES (@name);
SET @company = LAST_INSERT_ID();

SET @prior_text = '가상기업은 테스트 주문 서버 2대를 운영한다.';
SET @current_text = '가상기업은 테스트 주문 서버 3대를 운영한다.';
SET @change = '테스트 주문 서버가 2대에서 3대로 늘었다.';
INSERT INTO company_sources (company_id, source_type, external_key, title, published_at,
                             source_url, raw_data, summary)
VALUES (@company, 'DART_REPORT', 'prior', '가상 공시 1', '2026-03-01',
        'https://fixture.invalid/prior', CONCAT('<REPORT><P>', @prior_text, '</P></REPORT>'), @prior_text);
SET @prior = LAST_INSERT_ID();
INSERT INTO company_sources (company_id, source_type, external_key, title, published_at,
                             source_url, raw_data, summary, change_summary, previous_source_id)
VALUES (@company, 'DART_REPORT', 'current', '가상 공시 2', '2026-06-01',
        'https://fixture.invalid/current', CONCAT('<REPORT><P>', @current_text, '</P></REPORT>'),
        @current_text, @change, @prior);
SET @current = LAST_INSERT_ID();

SELECT JSON_OBJECTAGG(external_key, JSON_OBJECT(
    'sourceId', source_id, 'rceptNo', external_key, 'title', title, 'publishedOn', DATE(published_at),
    'sourceUrl', source_url, 'summary', summary, 'evidence', JSON_ARRAY(JSON_OBJECT(
        'sourceId', source_id, 'sourceUrl', source_url, 'locator', '테스트 문단 1', 'quote', summary))))
INTO @filings FROM company_sources WHERE company_id = @company;

INSERT INTO company_disclosure_comparisons (company_id, current_source_id, previous_source_id, claimed_at)
VALUES (@company, @current, @prior, NOW());
SET @comparison = LAST_INSERT_ID();
UPDATE company_disclosure_comparisons SET result_json = JSON_OBJECT(
    'comparisonId', CAST(@comparison AS UNSIGNED), 'basis', 'PREVIOUS_SAVED_FILING',
    'previous', JSON_EXTRACT(@filings, '$.prior'), 'current', JSON_EXTRACT(@filings, '$.current'),
    'issues', JSON_ARRAY(JSON_OBJECT('topic', '주문 서버', 'description', @change,
        'previousEvidence', JSON_EXTRACT(@filings, '$.prior.evidence[0]'),
        'currentEvidence', JSON_EXTRACT(@filings, '$.current.evidence[0]'))),
    'assessment', 'CHANGES_REPORTED', 'scopeNote', '통합 테스트용 합성 데이터')
WHERE comparison_id = @comparison AND company_id = @company;
COMMIT;
SELECT @name;
