-- A successful version is immutable. Pending reservations expire if a generating server exits.
CREATE TABLE company_analysis_versions (
    analysis_id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    company_id BIGINT NOT NULL,
    input_hash CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    input_json JSON NOT NULL,
    model VARCHAR(100) NOT NULL,
    owner_token CHAR(36) CHARACTER SET ascii COLLATE ascii_bin,
    claimed_at DATETIME(6) NOT NULL,
    version_num INT,
    result_json JSON,
    UNIQUE KEY uq_analysis_input (company_id, input_hash),
    UNIQUE KEY uq_analysis_version (company_id, version_num),
    CONSTRAINT fk_analysis_company FOREIGN KEY (company_id)
        REFERENCES companies (company_id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
