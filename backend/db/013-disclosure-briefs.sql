-- Public report excerpts and verified answers. No account or application data.
-- The selected sources form the key. Only sources actually reviewed are kept in reviewed_receipts.
-- A completed review may contain no findings ([]). A missing row is an unreviewed selection.
CREATE TABLE company_disclosure_briefs (
    company_id BIGINT NOT NULL,
    calendar_year SMALLINT NOT NULL,
    focus VARCHAR(16) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    model VARCHAR(128) NOT NULL,
    prompt_version VARCHAR(64) NOT NULL,
    source_hash CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    reviewed_receipts JSON NOT NULL,
    result_json JSON NOT NULL,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (company_id, calendar_year, focus, model, prompt_version, source_hash),
    CONSTRAINT fk_disclosure_brief_company FOREIGN KEY (company_id) REFERENCES companies (company_id),
    CONSTRAINT ck_disclosure_brief_year CHECK (calendar_year BETWEEN 1000 AND 9999),
    CONSTRAINT ck_disclosure_brief_focus CHECK (
        focus IN ('BUSINESS', 'INTERVIEW') AND CHAR_LENGTH(focus) = CHAR_LENGTH(TRIM(focus))
    ),
    CONSTRAINT ck_disclosure_brief_model CHECK (
        CHAR_LENGTH(TRIM(model)) > 0 AND CHAR_LENGTH(TRIM(prompt_version)) > 0
    ),
    CONSTRAINT ck_disclosure_brief_hash CHECK (REGEXP_LIKE(source_hash, '^[0-9a-f]{64}$', 'c')),
    CONSTRAINT ck_disclosure_brief_receipts CHECK (
        JSON_TYPE(reviewed_receipts) = 'ARRAY' AND JSON_LENGTH(reviewed_receipts) BETWEEN 1 AND 4
    ),
    CONSTRAINT ck_disclosure_brief_result CHECK (
        JSON_TYPE(result_json) = 'ARRAY' AND JSON_LENGTH(result_json) BETWEEN 0 AND 3
    )
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_bin;
