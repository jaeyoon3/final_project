-- This local fixture has no DART corporation code or external source URL.
-- The journal commits the fixture and its applied marker in one transaction.
INSERT INTO companies(name) VALUES ('팀연습전자');
SET @team_company = LAST_INSERT_ID();
SET @team_excerpt = '팀연습전자는 개발 환경에서 공시 조회를 확인하기 위한 가상 기업입니다.';
SET @team_xml = CONCAT('<?xml version="1.0" encoding="UTF-8"?>',
    '<DOCUMENT><SECTION-1><TITLE>1. 사업의 개요</TITLE><P>',
    @team_excerpt, '</P></SECTION-1></DOCUMENT>');
INSERT INTO company_sources(company_id, source_type, source_subtype, external_key, title,
    raw_data, summary, structured_data, published_at, process_status)
VALUES (@team_company, 'DART_REPORT', 'DEMO', 'TEAM-DEMO-0001', '팀연습전자 사업보고서 (로컬 예시)',
    @team_xml, @team_excerpt,
    JSON_OBJECT('businessHeading', '1. 사업의 개요', 'businessExcerpt', @team_excerpt,
                'sourceSha256', SHA2(@team_xml, 256)),
    '2026-01-01 00:00:00', 'PROCESSED');
