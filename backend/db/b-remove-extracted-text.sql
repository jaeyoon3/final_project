-- 원본 PDF를 분석에 사용하기로 변경했다. 이 컬럼에 남은 추출 결과도 함께 삭제된다.
-- 기존 FINAL.sql로 생성한 career_dev의 스키마에 한 번 적용한다.
ALTER TABLE documents DROP COLUMN extracted_text;
