-- Apply after c-application-revisions.sql. Missing rows represent an empty selection.
CREATE TABLE application_preparation_context (
    application_id BIGINT NOT NULL,
    revision INT NOT NULL,
    selection_json JSON NOT NULL,
    PRIMARY KEY (application_id, revision),
    CONSTRAINT fk_preparation_context_revision FOREIGN KEY (application_id, revision)
        REFERENCES application_revisions(application_id, revision) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
