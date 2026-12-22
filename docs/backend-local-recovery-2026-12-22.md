# 2026-12-22 백엔드 업데이트 이후 로컬 복구

기준: 프로젝트 명세 v0.6, 백엔드 fedfcca. 제출 기능 번호 F01(내 자료), F03(기업 상세), F08(삭제·소유권) 관련. Vue 소스와 프런트 연결은 변경하지 않는다.

## 복구한 내용

- `backend/.env`: 기존 로컬 career_dev 접속 설정, OpenDART 키를 복구했다. 기존 JWT 서명 키는 폴더 교체로 사라졌으므로 새 무작위 서명 키를 생성했다. 재로그인이 필요하다. 사용자 제공 GMS 키를 로컬 비공개 설정에 등록했다. 모델 기본값은 갱신된 .env.example을 따랐다. 비밀값은 문서에 기록하지 않는다.
- `backend/start-career-dev.cmd`: 로컬 서비스를 포트 18196으로 실행한다. GMS_API_KEY가 구성된 경우 guide-api 프로필도 활성화한다.
- `backend/apply-career-dev-009.cmd`: 기존 career_dev에 009-disclosure-interpretations.sql을 한 번 적용한다. 이전 001~008 설치나 DB 초기화는 다시 하지 않는다. 이미 테이블이 있으면 CREATE TABLE 오류를 반환하며 삭제하거나 덮어쓰지 않는다.
- `GET /api/documents/{documentId}/file` 복구: 기존 DocumentFileService의 소유자 및 실제 저장 경로 검사, PDF 응답, 10MiB 크기 제한, no-store, nosniff 적용. 저장된 바이트를 그대로 반환한다.
- DocumentApiTest에 소유자 원본 바이트 일치, 비소유자 및 미존재 문서 404, 미인증 401, 디스크 원본 미존재 404, 캐시 금지 검증 추가.

## 사용자 PC의 CMD

```cmd
cd /d C:\Users\SSAFY\Downloads\final_project-master\backend
apply-career-dev-009.cmd
start-career-dev.cmd
```

009 테이블 존재 여부를 확인하고 없는 경우에만 적용한다. 기존 DB와 데이터는 유지한다. 원본 PDF 저장 디렉터리가 폴더 교체 과정에서 사라졌다면 DB의 파일 메타데이터만으로 원본을 복원할 수 없으므로 백업의 local-data/documents를 확인한다.

## 검증 및 남은 일

- 중복 번호 붙은 Java 파일 0개, 메인·테스트 FQCN 중복 0개 확인.
- 작업 환경에서 127.0.0.1:3306 TCP 연결 시간 초과. 실제 009 적용 및 DB 상태 확인은 미완료.
- Gradle Wrapper는 사용자 홈 캐시 잠금 권한 오류로 실행 실패했다. 기존 Gradle 배포본과 읽기 전용 의존성 캐시, 백엔드 내부 Gradle 작업 캐시를 사용해 compileJava 및 bootJar에 성공했다. 테스트 컴파일은 오프라인 캐시에 spring-boot-starter-webmvc-test:4.2.0이 없어 실행하지 못했다.
- 생성된 enterprise-0.0.1-SNAPSHOT.jar를 local-services 프로필로 실행하여 Tomcat 포트 18196 및 Started EnterpriseApplication 로그를 확인했다. 작업 환경에서 OpenAPI·PDF HTTP 요청이 시간 초과하여 API 응답은 미검증이고, 검증용 프로세스는 종료했다.
- GMS API 키 설정 후 같은 JAR를 local-services,guide-api 프로필로 실행했다. gms·mysql 프로필이 함께 활성화되고 임시 포트에서 Started EnterpriseApplication 로그가 출력되었다. 실제 유료 AI 호출을 하지 않았고 검증 프로세스는 종료했다. 실제 GMS 응답·DB 저장 및 신규 공시 해석 UI 연결은 미완료.
