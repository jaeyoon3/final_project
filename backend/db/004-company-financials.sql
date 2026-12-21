CREATE TABLE company_financial_comparisons (
    snapshot_id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    company_id BIGINT NOT NULL,
    snapshot_hash CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    comparison_json JSON NOT NULL,
    checked_at DATETIME(6) NOT NULL,
    UNIQUE KEY uq_financial_snapshot (company_id, snapshot_hash),
    INDEX ix_financial_latest (company_id, checked_at, snapshot_id),
    FOREIGN KEY (company_id) REFERENCES companies(company_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
