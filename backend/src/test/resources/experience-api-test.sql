CREATE TABLE user_experiences (
 experience_id BIGINT AUTO_INCREMENT PRIMARY KEY, user_id BIGINT NOT NULL REFERENCES users(user_id),
 title VARCHAR(200) NOT NULL, tags VARCHAR(500) NOT NULL, situation TEXT, task TEXT, action_text TEXT, result_text TEXT,
 source_document_id BIGINT, source_page INT, version INT DEFAULT 1 NOT NULL,
 created_at DATETIME DEFAULT CURRENT_TIMESTAMP, updated_at DATETIME DEFAULT CURRENT_TIMESTAMP
);
CREATE TABLE application_experience_uses (
 application_id BIGINT REFERENCES applications(application_id) ON DELETE CASCADE,
 experience_id BIGINT REFERENCES user_experiences(experience_id) ON DELETE CASCADE,
 last_used_at DATETIME DEFAULT CURRENT_TIMESTAMP, PRIMARY KEY(application_id, experience_id)
);
