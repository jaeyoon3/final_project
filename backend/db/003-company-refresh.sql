-- A row records the last completed public check and any in-flight attempt for one company.
CREATE TABLE company_refresh_state (
    company_id BIGINT NOT NULL PRIMARY KEY,
    last_status VARCHAR(20) NOT NULL DEFAULT 'NOT_CHECKED',
    last_error_code VARCHAR(40),
    last_checked_at DATETIME(6),
    last_successful_at DATETIME(6),
    active_token CHAR(36) CHARACTER SET ascii COLLATE ascii_bin,
    claimed_at DATETIME(6),
    CONSTRAINT fk_refresh_company FOREIGN KEY (company_id)
        REFERENCES companies (company_id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
