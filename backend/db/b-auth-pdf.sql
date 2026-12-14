-- 기존 ERD의 FINAL.sql을 적용한 career_dev에서, 애플리케이션을 실행하기 전에 한 번 적용한다.
-- 이메일이 이미 중복된 경우 외래 키를 변경하기 전에 이 단계에서 오류가 발생한다.
ALTER TABLE users ADD CONSTRAINT uq_users_email UNIQUE (email);

-- MySQL은 외래 키가 참조하는 열의 속성 변경을 막는다. 기존 관계를 다시 동일하게 등록한다.
ALTER TABLE documents DROP FOREIGN KEY FK_users_TO_documents_1;
ALTER TABLE applications DROP FOREIGN KEY FK_users_TO_applications_1;
ALTER TABLE application_documents DROP FOREIGN KEY FK_documents_TO_application_documents_1;

ALTER TABLE users
    MODIFY user_id BIGINT NOT NULL AUTO_INCREMENT COMMENT '회원 ID';
ALTER TABLE documents
    MODIFY document_id BIGINT NOT NULL AUTO_INCREMENT COMMENT '문서 ID';

ALTER TABLE documents
    ADD CONSTRAINT FK_users_TO_documents_1 FOREIGN KEY (user_id) REFERENCES users (user_id);
ALTER TABLE applications
    ADD CONSTRAINT FK_users_TO_applications_1 FOREIGN KEY (user_id) REFERENCES users (user_id);
ALTER TABLE application_documents
    ADD CONSTRAINT FK_documents_TO_application_documents_1 FOREIGN KEY (document_id) REFERENCES documents (document_id);
