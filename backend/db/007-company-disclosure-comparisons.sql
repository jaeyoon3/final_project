-- A receipt is immutable in this project. The unique key coalesces workers and keeps the first successful result.
CREATE TABLE company_disclosure_comparisons (
    comparison_id BIGINT NOT NULL PRIMARY KEY AUTO_INCREMENT,
    company_id BIGINT NOT NULL,
    current_source_id BIGINT NOT NULL,
    previous_source_id BIGINT NULL,
    owner_token CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NULL,
    claimed_at DATETIME(6) NOT NULL,
    result_json JSON NULL,
    UNIQUE KEY uq_comparison_filing (company_id, current_source_id),
    KEY ix_comparison_history (company_id, comparison_id),
    FOREIGN KEY (company_id) REFERENCES companies(company_id),
    FOREIGN KEY (current_source_id) REFERENCES company_sources(source_id),
    FOREIGN KEY (previous_source_id) REFERENCES company_sources(source_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
