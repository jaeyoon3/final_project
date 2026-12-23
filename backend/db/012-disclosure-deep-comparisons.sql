-- Only public report evidence is eligible for a shared deep comparison.
-- A completed review with no material change is stored as []. No row means no review.
CREATE TABLE company_disclosure_deep_comparisons (
    company_id BIGINT NOT NULL,
    previous_rcept_no CHAR(14) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    current_rcept_no CHAR(14) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    model VARCHAR(128) NOT NULL,
    prompt_version VARCHAR(64) NOT NULL,
    evidence_hash CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    result_json JSON NOT NULL,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (company_id, previous_rcept_no, current_rcept_no, model, prompt_version, evidence_hash),
    CONSTRAINT fk_deep_comparison_company FOREIGN KEY (company_id) REFERENCES companies (company_id),
    CONSTRAINT ck_deep_comparison_receipts CHECK (
        REGEXP_LIKE(previous_rcept_no, '^[0-9]{14}$', 'c')
        AND REGEXP_LIKE(current_rcept_no, '^[0-9]{14}$', 'c')
        AND previous_rcept_no <> current_rcept_no
    ),
    CONSTRAINT ck_deep_comparison_model CHECK (
        CHAR_LENGTH(TRIM(model)) > 0 AND CHAR_LENGTH(TRIM(prompt_version)) > 0
    ),
    CONSTRAINT ck_deep_comparison_hash CHECK (REGEXP_LIKE(evidence_hash, '^[0-9a-f]{64}$', 'c')),
    CONSTRAINT ck_deep_comparison_result CHECK (
        JSON_TYPE(result_json) = 'ARRAY' AND JSON_LENGTH(result_json) BETWEEN 0 AND 3
    )
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_bin;
