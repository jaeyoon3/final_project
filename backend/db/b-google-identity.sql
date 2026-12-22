-- 기존 회원 DB 또는 dev/integration-auth-guide.sql 적용 직후 한 번 실행한다.
-- Google 발급자만 허용한다. 이메일과 Google 토큰은 저장하지 않는다.
CREATE TABLE google_identities (
    google_subject VARCHAR(255) CHARACTER SET ascii COLLATE ascii_bin NOT NULL PRIMARY KEY,
    user_id BIGINT NOT NULL UNIQUE,
    linked_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_google_identity_user FOREIGN KEY (user_id) REFERENCES users (user_id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
