-- 011: Follow-up interviews attached to the original owned guide. No existing rows are changed.
CREATE TABLE guide_experience_interviews (
    session_id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    user_id BIGINT NOT NULL,
    guide_id BIGINT NOT NULL,
    version INT NOT NULL DEFAULT 1,
    state_json JSON NOT NULL,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    FOREIGN KEY (user_id) REFERENCES users(user_id),
    FOREIGN KEY (guide_id) REFERENCES guides(guide_id) ON DELETE CASCADE,
    INDEX ix_guide_interview_owner (user_id, guide_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
