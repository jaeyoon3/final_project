-- Public rule-based comparisons only. Do not persist accounts, drafts or private documents.
-- 한 행은 정기보고서 후보와 비교 규칙이 같은 한 번의 완료 결과다.
-- 입력 해시에는 선택 연도와 실제 참조한 연도의 정기보고서 목록을 기간순으로 정규화해 넣는다.
CREATE TABLE company_disclosure_changes (
    company_id BIGINT NOT NULL,
    calendar_year SMALLINT NOT NULL,
    input_hash CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    algorithm_version VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    result_json JSON NOT NULL,
    checked_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (company_id, calendar_year, input_hash, algorithm_version),
    KEY ix_disclosure_changes_history (company_id, calendar_year, checked_at),
    CONSTRAINT fk_disclosure_changes_company FOREIGN KEY (company_id) REFERENCES companies (company_id),
    CONSTRAINT ck_changes_year CHECK (calendar_year BETWEEN 1000 AND 9999),
    CONSTRAINT ck_changes_hash CHECK (REGEXP_LIKE(input_hash, '^[0-9a-f]{64}$', 'c')),
    CONSTRAINT ck_changes_version CHECK (CHAR_LENGTH(TRIM(algorithm_version)) > 0),
    CONSTRAINT ck_changes_result CHECK (
        JSON_TYPE(result_json) = 'OBJECT'
        AND JSON_CONTAINS_PATH(result_json, 'all', '$.status', '$.previous.rceptNo', '$.current.rceptNo')
        AND JSON_UNQUOTE(result_json->'$.status') IN ('CHANGED', 'NO_MATCH')
        AND JSON_TYPE(result_json->'$.previous.rceptNo') = 'STRING'
        AND JSON_TYPE(result_json->'$.current.rceptNo') = 'STRING'
        AND REGEXP_LIKE(JSON_UNQUOTE(result_json->'$.previous.rceptNo'), '^[0-9]{14}$')
        AND REGEXP_LIKE(JSON_UNQUOTE(result_json->'$.current.rceptNo'), '^[0-9]{14}$')
        AND JSON_UNQUOTE(result_json->'$.previous.rceptNo') <> JSON_UNQUOTE(result_json->'$.current.rceptNo')
    )
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_bin;
