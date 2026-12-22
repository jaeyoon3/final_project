# 취업할지도 백엔드

현재 프로젝트 소개, 실행 및 프론트 연결 방법은 [루트 README](../README.md)가 기준이다. 이 폴더에는 Spring Boot Java 21 백엔드, 데이터 마이그레이션, 외부 서비스 설정과 테스트가 있다.

## 실행

- 기존 career_dev: 로컬 .env 준비 후 미적용 009, 010, 011, 012 순서로 apply-career-dev-*.cmd 실행, start-career-dev.cmd 실행.
- 키 없는 독립 샘플: `gradlew.bat --console=plain teamStart` (Windows), `./gradlew --console=plain teamStart` (macOS/Linux).
- Swagger: http://127.0.0.1:18196/swagger-ui/index.html
- 테스트 HTML: http://127.0.0.1:18196/guide-test.html

## 상세 문서

- [PDF 삭제 및 개수 제한 API](../docs/document-management-api.md)
- [기업·공시 API](docs/company-data/README.md)
- [지원 건 API](docs/application-api.md)
- [AI 가이드 API 명세](docs/api-spec.md) · [입출력 계약](docs/guide-contract.md) · [저장 구조](docs/guide-storage.md)
- [경험 보관함 및 기존 인터뷰](../docs/experience-interview-vault-api.md)
- [가이드 기반 인터뷰 및 보완](../docs/guide-experience-interview-api.md)
- [원본 PDF 보관](docs/integration/pdf-storage.md) · [계정 복구](docs/password-reset.md)
- [통합 검증 기록](docs/integration/README.md) · [기존 개발 기록](../docs/history.md)

## 테스트

`gradlew.bat compileJava compileTeamDevJava bootJar`, `gradlew.bat unitTest`, `gradlew.bat test`로 검증한다. MySQL 전용 통합 테스트에는 별도 테스트 스키마를 사용하고 작업 DB는 지정하지 않는다. 실제 GMS 키와 각 모델 지원 여부는 서버 환경 설정에서 확인한다. 키, PDF, JWT, DB 암호는 소스에 포함하지 않는다.
