CREATE TABLE IF NOT EXISTS users (
    user_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    email VARCHAR(255) NOT NULL UNIQUE,
    password_hash VARCHAR(255) NOT NULL,
    token_version BIGINT NOT NULL DEFAULT 0,
    name VARCHAR(50) NOT NULL,
    deactivated_at DATETIME
);

CREATE TABLE IF NOT EXISTS google_identities (
    google_subject VARCHAR(255) NOT NULL PRIMARY KEY,
    user_id BIGINT NOT NULL UNIQUE REFERENCES users(user_id) ON DELETE CASCADE,
    linked_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS revoked_access_tokens (
    token_id VARCHAR(36) PRIMARY KEY,
    expires_at TIMESTAMP(6) NOT NULL
);

CREATE TABLE IF NOT EXISTS password_reset (
    token_hash BINARY(32) PRIMARY KEY,
    user_id BIGINT NOT NULL REFERENCES users(user_id),
    expires_at DATETIME NOT NULL,
    used_at DATETIME
);

CREATE TABLE IF NOT EXISTS documents (
    document_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    user_id BIGINT NOT NULL REFERENCES users(user_id),
    document_type VARCHAR(30) NOT NULL,
    file_name VARCHAR(255) NOT NULL,
    file_path VARCHAR(500) NOT NULL
);

CREATE TABLE IF NOT EXISTS document_deletions (
    document_id BIGINT PRIMARY KEY REFERENCES documents(document_id) ON DELETE CASCADE,
    deleted_at DATETIME DEFAULT CURRENT_TIMESTAMP
);
