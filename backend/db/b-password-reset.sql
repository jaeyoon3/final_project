-- 기존 회원 테이블이 있는 DB에 한 번만 적용한다. 기존 로그인은 버전 0으로 유지한다.
ALTER TABLE users
    ADD COLUMN token_version BIGINT NOT NULL DEFAULT 0 COMMENT '비밀번호 재설정 시 증가하는 인증 버전';

CREATE TABLE password_reset (
    token_hash BINARY(32) NOT NULL PRIMARY KEY COMMENT '일회용 토큰의 SHA-256 해시',
    user_id BIGINT NOT NULL COMMENT '재설정 대상 회원',
    expires_at DATETIME NOT NULL COMMENT '링크 만료 시각 (UTC)',
    used_at DATETIME NULL COMMENT '링크 사용 또는 무효화 시각 (UTC)',
    CONSTRAINT fk_password_reset_user FOREIGN KEY (user_id) REFERENCES users (user_id) ON DELETE CASCADE,
    INDEX idx_password_reset_user_expires (user_id, expires_at)
);
