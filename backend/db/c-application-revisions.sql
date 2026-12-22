-- Apply after applications, application_documents and guides exist.
CREATE TABLE application_revisions (
    application_id BIGINT NOT NULL,
    revision INT NOT NULL,
    posting_version INT NOT NULL,
    job_title VARCHAR(200) NOT NULL,
    posting_text MEDIUMTEXT,
    document_ids VARCHAR(100) NOT NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (application_id, revision),
    CONSTRAINT fk_application_revisions_application FOREIGN KEY (application_id)
        REFERENCES applications(application_id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
