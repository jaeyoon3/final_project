-- 회원·문서·지원·가이드 테이블. 기업과 출처 FK는 A 마이그레이션 001의 테이블을 참조한다.
CREATE TABLE users (
    user_id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    email VARCHAR(255) NOT NULL,
    password_hash VARCHAR(255) NOT NULL,
    name VARCHAR(50) NOT NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    deactivated_at DATETIME,
    token_version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT uq_users_email UNIQUE (email)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE password_reset (
    token_hash BINARY(32) NOT NULL PRIMARY KEY,
    user_id BIGINT NOT NULL,
    expires_at DATETIME NOT NULL,
    used_at DATETIME,
    CONSTRAINT fk_password_reset_user FOREIGN KEY (user_id) REFERENCES users (user_id) ON DELETE CASCADE,
    INDEX idx_password_reset_user_expires (user_id, expires_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE revoked_access_tokens (
    token_id VARCHAR(36) NOT NULL PRIMARY KEY,
    expires_at TIMESTAMP(6) NOT NULL,
    INDEX idx_revoked_access_tokens_expires_at (expires_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE documents (
    document_id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    user_id BIGINT NOT NULL,
    document_type VARCHAR(30) NOT NULL,
    file_name VARCHAR(255) NOT NULL,
    file_path VARCHAR(500) NOT NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT FK_users_TO_documents_1 FOREIGN KEY (user_id) REFERENCES users (user_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE applications (
    application_id BIGINT NOT NULL PRIMARY KEY,
    user_id BIGINT NOT NULL,
    company_id BIGINT NOT NULL,
    job_title VARCHAR(200) NOT NULL,
    posting_text MEDIUMTEXT,
    status VARCHAR(30) NOT NULL DEFAULT 'DRAFT',
    deadline DATETIME,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT FK_users_TO_applications_1 FOREIGN KEY (user_id) REFERENCES users (user_id),
    CONSTRAINT FK_companies_TO_applications_1 FOREIGN KEY (company_id) REFERENCES companies (company_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE application_documents (
    application_id BIGINT NOT NULL,
    document_id BIGINT NOT NULL,
    PRIMARY KEY (application_id, document_id),
    CONSTRAINT FK_applications_TO_application_documents_1 FOREIGN KEY (application_id) REFERENCES applications (application_id),
    CONSTRAINT FK_documents_TO_application_documents_1 FOREIGN KEY (document_id) REFERENCES documents (document_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE guides (
    guide_id BIGINT NOT NULL PRIMARY KEY,
    application_id BIGINT NOT NULL,
    result_json JSON NOT NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT FK_applications_TO_guides_1 FOREIGN KEY (application_id) REFERENCES applications (application_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
