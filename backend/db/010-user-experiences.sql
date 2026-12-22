-- 010: user-confirmed reusable experiences and application links. No existing rows are changed.
CREATE TABLE user_experiences (
    experience_id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    user_id BIGINT NOT NULL,
    title VARCHAR(200) NOT NULL,
    tags VARCHAR(500) NOT NULL DEFAULT '',
    situation TEXT, task TEXT, action_text TEXT, result_text TEXT,
    source_document_id BIGINT NULL,
    source_page INT NULL,
    version INT NOT NULL DEFAULT 1,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    FOREIGN KEY (user_id) REFERENCES users(user_id),
    INDEX ix_experience_owner (user_id, updated_at, experience_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- The document ID is intentionally historical rather than an FK: deleted documents remain identifiable.
-- Guide JSON contains immutable experience snapshots; removing a vault entry never rewrites a saved guide.
CREATE TABLE application_experience_uses (
    application_id BIGINT NOT NULL,
    experience_id BIGINT NOT NULL,
    last_used_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (application_id, experience_id),
    FOREIGN KEY (application_id) REFERENCES applications(application_id) ON DELETE CASCADE,
    FOREIGN KEY (experience_id) REFERENCES user_experiences(experience_id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
