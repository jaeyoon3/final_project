-- 기존 career_dev의 회원 테이블에 탈퇴 상태와 로그아웃한 JWT 기록을 추가한다.
-- 새 schema.sql로 초기화한 DB에는 이 변경이 이미 포함되어 있다.
ALTER TABLE users
    ADD COLUMN deactivated_at DATETIME NULL COMMENT '회원 탈퇴 일시';

CREATE TABLE revoked_access_tokens (
    token_id VARCHAR(36) NOT NULL PRIMARY KEY COMMENT '로그아웃된 JWT의 식별자',
    expires_at TIMESTAMP(6) NOT NULL COMMENT 'JWT 만료 시각',
    INDEX idx_revoked_access_tokens_expires_at (expires_at)
);
