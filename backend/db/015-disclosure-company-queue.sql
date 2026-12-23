-- One trigger per public receipt. The daily snapshot may be replaced, so this
-- queue must not cascade when disclosure_day_items is rewritten.
CREATE TABLE disclosure_company_queue (
    rcept_no CHAR(14) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    company_id BIGINT NOT NULL,
    receipt_date DATE NOT NULL,
    state VARCHAR(16) NOT NULL DEFAULT 'PENDING',
    attempts INT UNSIGNED NOT NULL DEFAULT 0,
    claim_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin,
    claim_until DATETIME(6),
    updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (rcept_no),
    KEY ix_company_work_date (state, receipt_date, company_id),
    KEY ix_company_work_claim (company_id, receipt_date, state),
    KEY ix_company_work_owner (claim_id),
    CONSTRAINT fk_company_work_company FOREIGN KEY (company_id) REFERENCES companies (company_id),
    CONSTRAINT ck_company_work_state CHECK (state IN (
        'PENDING', 'RUNNING', 'RETRY', 'CHANGED', 'NO_MATCH', 'INSUFFICIENT'
    )),
    CONSTRAINT ck_company_work_owner CHECK (
        (state = 'RUNNING' AND claim_id IS NOT NULL AND claim_until IS NOT NULL)
        OR (state <> 'RUNNING' AND claim_id IS NULL AND claim_until IS NULL)
    )
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_bin;
