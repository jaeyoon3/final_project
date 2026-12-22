-- Shared, public filing excerpts only. No account, role, application or PDF data.
-- DART calendar receipts can exist without a corresponding company_sources row.
CREATE TABLE company_disclosure_interpretations (
    company_id BIGINT NOT NULL,
    previous_rcept_no CHAR(14) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    current_rcept_no CHAR(14) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    model VARCHAR(128) NOT NULL,
    prompt_version VARCHAR(64) NOT NULL,
    evidence_hash CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    result_json JSON NOT NULL,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (company_id, previous_rcept_no, current_rcept_no, model, prompt_version, evidence_hash),
    FOREIGN KEY (company_id) REFERENCES companies(company_id),
    CHECK (previous_rcept_no <> current_rcept_no),
    CHECK (JSON_TYPE(result_json) = 'ARRAY' AND JSON_LENGTH(result_json) BETWEEN 1 AND 3)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_bin;
