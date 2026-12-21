CREATE TABLE companies (company_id BIGINT PRIMARY KEY, name VARCHAR(200) NOT NULL);
CREATE TABLE company_analysis_versions (analysis_id BIGINT PRIMARY KEY, company_id BIGINT, version_num INT);
CREATE TABLE company_sources (source_id BIGINT PRIMARY KEY, company_id BIGINT, source_type VARCHAR(30), summary TEXT, change_summary TEXT, published_at DATETIME);
CREATE TABLE applications (
    application_id BIGINT PRIMARY KEY, user_id BIGINT NOT NULL REFERENCES users(user_id),
    company_id BIGINT NOT NULL REFERENCES companies(company_id), job_title VARCHAR(200) NOT NULL,
    posting_text TEXT, status VARCHAR(30) DEFAULT 'DRAFT',
    created_at DATETIME DEFAULT CURRENT_TIMESTAMP, updated_at DATETIME DEFAULT CURRENT_TIMESTAMP
);
CREATE TABLE application_documents (
    application_id BIGINT REFERENCES applications(application_id), document_id BIGINT REFERENCES documents(document_id),
    PRIMARY KEY(application_id, document_id)
);
CREATE TABLE guides (guide_id BIGINT PRIMARY KEY, application_id BIGINT REFERENCES applications(application_id),
    result_json TEXT, created_at DATETIME DEFAULT CURRENT_TIMESTAMP);
CREATE TABLE application_revisions (
    application_id BIGINT REFERENCES applications(application_id) ON DELETE CASCADE,
    revision INT NOT NULL, posting_version INT NOT NULL, job_title VARCHAR(200), posting_text TEXT,
    document_ids VARCHAR(100), PRIMARY KEY(application_id, revision)
);
CREATE TABLE application_preparation_context (
    application_id BIGINT NOT NULL, revision INT NOT NULL, selection_json TEXT NOT NULL,
    PRIMARY KEY(application_id, revision),
    FOREIGN KEY(application_id, revision) REFERENCES application_revisions(application_id, revision) ON DELETE CASCADE
);
