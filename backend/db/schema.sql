-- 새 개발 DB의 초기 설치용이다. 기존 테이블이 없는 상태에서 실행한다.
-- 개인 PDF는 원본 파일로 보관하고, DB에는 소유자와 파일 정보만 기록한다.
CREATE DATABASE IF NOT EXISTS `career_dev` CHARACTER SET utf8mb4;
USE `career_dev`;

CREATE TABLE `companies` (
	`company_id`	BIGINT	NOT NULL	COMMENT '기업 ID',
	`corp_code`	VARCHAR(8)	NULL	COMMENT 'DART 기업 고유번호',
	`name`	VARCHAR(200)	NOT NULL	COMMENT '기업명',
	`address`	VARCHAR(500)	NULL	COMMENT '기업 주소',
	`homepage`	VARCHAR(500)	NULL	COMMENT '기업 홈페이지',
	`is_managed`	BOOLEAN	NULL	DEFAULT false	COMMENT '주기적 수집 대상 여부',
	`last_requested_at`	DATETIME	NULL	COMMENT '최근 분석 이용·요청 시각',
	`last_collected_at`	DATETIME	NULL	COMMENT '마지막 성공 수집 시각',
	`analysis_status`	VARCHAR(20)	NULL	COMMENT '분석 진행 상태',
	`analysis_json`	JSON	NULL	COMMENT 'AI 기업 종합 분석 결과',
	`analysis_requested_at`	DATETIME	NULL	COMMENT '최초 분석 요청 시각',
	`analyzed_at`	DATETIME	NULL	COMMENT '종합 분석 갱신 일시'
);

CREATE TABLE `application_documents` (
	`application_id`	BIGINT	NOT NULL	COMMENT '지원 건 ID',
	`document_id`	BIGINT	NOT NULL	COMMENT '활용 문서 ID'
);

CREATE TABLE `guides` (
	`guide_id`	BIGINT	NOT NULL	COMMENT '가이드 ID',
	`application_id`	BIGINT	NOT NULL	COMMENT '지원 건 ID',
	`result_json`	JSON	NOT NULL	COMMENT 'AI 개인 맞춤형 분석 결과',
	`created_at`	DATETIME	NOT NULL	DEFAULT CURRENT_TIMESTAMP	COMMENT '가이드 생성 일시'
);

CREATE TABLE `documents` (
	`document_id` BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY	COMMENT '문서 ID',
	`user_id`	BIGINT	NOT NULL	COMMENT '문서 소유자 ID',
	`document_type`	VARCHAR(30)	NOT NULL	COMMENT '문서 유형',
	`file_name`	VARCHAR(255)	NOT NULL	COMMENT '원본 파일명',
	`file_path`	VARCHAR(500)	NOT NULL	COMMENT '서버 저장 폴더 기준 상대 경로',

	`created_at`	DATETIME	NOT NULL	DEFAULT CURRENT_TIMESTAMP	COMMENT '문서 등록 일시'
);

CREATE TABLE `users` (
	`user_id` BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY	COMMENT '회원 ID',
	`email`	VARCHAR(255)	NOT NULL	COMMENT '이메일',
	`password_hash`	VARCHAR(255)	NOT NULL	COMMENT '암호화된 비밀번호',
	`name`	VARCHAR(50)	NOT NULL	COMMENT '회원 이름',
	`created_at`	DATETIME	NOT NULL	DEFAULT CURRENT_TIMESTAMP	COMMENT '가입 일시',
    `deactivated_at` DATETIME NULL COMMENT '회원 탈퇴 일시',
    `token_version` BIGINT NOT NULL DEFAULT 0 COMMENT '비밀번호 재설정 시 증가하는 인증 버전',
	CONSTRAINT `uq_users_email` UNIQUE (`email`)
);

CREATE TABLE google_identities (
    google_subject VARCHAR(255) CHARACTER SET ascii COLLATE ascii_bin NOT NULL PRIMARY KEY,
    user_id BIGINT NOT NULL UNIQUE,
    linked_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_google_identity_user FOREIGN KEY (user_id) REFERENCES users (user_id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE password_reset (
    token_hash BINARY(32) NOT NULL PRIMARY KEY COMMENT '일회용 토큰의 SHA-256 해시',
    user_id BIGINT NOT NULL COMMENT '재설정 대상 회원',
    expires_at DATETIME NOT NULL COMMENT '링크 만료 시각 (UTC)',
    used_at DATETIME NULL COMMENT '링크 사용 또는 무효화 시각 (UTC)',
    CONSTRAINT fk_password_reset_user FOREIGN KEY (user_id) REFERENCES users (user_id) ON DELETE CASCADE,
    INDEX idx_password_reset_user_expires (user_id, expires_at)
);

CREATE TABLE `revoked_access_tokens` (
    `token_id` VARCHAR(36) NOT NULL PRIMARY KEY COMMENT '로그아웃된 JWT의 식별자',
    `expires_at` TIMESTAMP(6) NOT NULL COMMENT 'JWT 만료 시각',
    INDEX `idx_revoked_access_tokens_expires_at` (`expires_at`)
);

CREATE TABLE `applications` (
	`application_id`	BIGINT	NOT NULL	COMMENT '지원 건 ID',
	`user_id`	BIGINT	NOT NULL	COMMENT '지원자 ID',
	`company_id`	BIGINT	NOT NULL	COMMENT '지원 기업 ID',
	`job_title`	VARCHAR(200)	NOT NULL	COMMENT '지원 직무',
	`posting_text`	MEDIUMTEXT	NULL	COMMENT '채용공고 원문',
	`status`	VARCHAR(30)	NOT NULL	DEFAULT 'DRAFT'	COMMENT '지원 상태',
	`deadline`	DATETIME	NULL	COMMENT '지원 마감 일시',
	`created_at`	DATETIME	NOT NULL	DEFAULT CURRENT_TIMESTAMP	COMMENT '생성 일시',
	`updated_at`	DATETIME	NOT NULL	DEFAULT CURRENT_TIMESTAMP	COMMENT '수정 일시'
);

CREATE TABLE `company_sources` (
	`source_id`	BIGINT	NOT NULL	COMMENT '수집 데이터 ID',
	`company_id`	BIGINT	NOT NULL	COMMENT '기업 ID',
	`previous_source_id`	BIGINT	NULL	COMMENT '비교 대상 데이터 ID',
	`source_type`	VARCHAR(30)	NOT NULL	COMMENT '데이터 유형',
	`source_subtype`	VARCHAR(50)	NULL	COMMENT '데이터 세부 유형',
	`external_key`	VARCHAR(255)	NOT NULL	COMMENT '외부 데이터 식별자',
	`title`	VARCHAR(300)	NULL	COMMENT '원본 제목',
	`source_url`	TEXT	NULL	COMMENT '원본 출처 URL',
	`raw_data`	LONGTEXT	NULL	COMMENT '수집 원본 데이터',
	`summary`	TEXT	NULL	COMMENT '핵심 내용 요약',
	`structured_data`	JSON	NULL	COMMENT '유형별 구조화 데이터',
	`change_summary`	TEXT	NULL	COMMENT '이전 자료 대비 주요 변경 사항',
	`period_start`	DATE	NULL	COMMENT '보고 대상 기간 시작일',
	`period_end`	DATE	NULL	COMMENT '보고 대상 기간 종료일',
	`published_at`	DATETIME	NULL	COMMENT '원본 발행 일시',
	`fetched_at`	DATETIME	NOT NULL	DEFAULT CURRENT_TIMESTAMP	COMMENT '수집 일시',
	`processed_at`	DATETIME	NULL	COMMENT '가공 완료 일시',
	`process_status`	VARCHAR(20)	NOT NULL	DEFAULT 'PENDING'	COMMENT '가공 상태'
);

ALTER TABLE `companies` ADD CONSTRAINT `PK_COMPANIES` PRIMARY KEY (
	`company_id`
);

ALTER TABLE `application_documents` ADD CONSTRAINT `PK_APPLICATION_DOCUMENTS` PRIMARY KEY (
	`application_id`,
	`document_id`
);

ALTER TABLE `guides` ADD CONSTRAINT `PK_GUIDES` PRIMARY KEY (
	`guide_id`
);

ALTER TABLE `applications` ADD CONSTRAINT `PK_APPLICATIONS` PRIMARY KEY (
	`application_id`
);

ALTER TABLE `company_sources` ADD CONSTRAINT `PK_COMPANY_SOURCES` PRIMARY KEY (
	`source_id`
);

ALTER TABLE `application_documents` ADD CONSTRAINT `FK_applications_TO_application_documents_1` FOREIGN KEY (
	`application_id`
)
REFERENCES `applications` (
	`application_id`
);

ALTER TABLE `application_documents` ADD CONSTRAINT `FK_documents_TO_application_documents_1` FOREIGN KEY (
	`document_id`
)
REFERENCES `documents` (
	`document_id`
);

ALTER TABLE `guides` ADD CONSTRAINT `FK_applications_TO_guides_1` FOREIGN KEY (
	`application_id`
)
REFERENCES `applications` (
	`application_id`
);

ALTER TABLE `documents` ADD CONSTRAINT `FK_users_TO_documents_1` FOREIGN KEY (
	`user_id`
)
REFERENCES `users` (
	`user_id`
);

ALTER TABLE `applications` ADD CONSTRAINT `FK_users_TO_applications_1` FOREIGN KEY (
	`user_id`
)
REFERENCES `users` (
	`user_id`
);

ALTER TABLE `applications` ADD CONSTRAINT `FK_companies_TO_applications_1` FOREIGN KEY (
	`company_id`
)
REFERENCES `companies` (
	`company_id`
);

ALTER TABLE `company_sources` ADD CONSTRAINT `FK_companies_TO_company_sources_1` FOREIGN KEY (
	`company_id`
)
REFERENCES `companies` (
	`company_id`
);

ALTER TABLE `company_sources` ADD CONSTRAINT `FK_company_sources_TO_company_sources_1` FOREIGN KEY (
	`previous_source_id`
)
REFERENCES `company_sources` (
	`source_id`
);
