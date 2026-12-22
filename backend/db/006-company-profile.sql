-- Immutable provider snapshots are stored in company_sources. The current pair belongs to a single legal entity.
CREATE TABLE company_profile_state (
    company_id BIGINT NOT NULL PRIMARY KEY,
    dart_source_id BIGINT,
    fsc_source_id BIGINT,
    last_attempt_at DATETIME(6) NOT NULL,
    dart_status VARCHAR(40) NOT NULL,
    fsc_status VARCHAR(40) NOT NULL,
    CONSTRAINT fk_profile_company FOREIGN KEY (company_id) REFERENCES companies(company_id),
    CONSTRAINT fk_profile_dart_source FOREIGN KEY (dart_source_id) REFERENCES company_sources(source_id),
    CONSTRAINT fk_profile_fsc_source FOREIGN KEY (fsc_source_id) REFERENCES company_sources(source_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
