# 5단계 — 수신 필드와 guides 저장

## 받는 JSON

외부에서 받는 이름은 snake_case다. 예시 전체는 [guide-demo-input.json](examples/guide-demo-input.json)에 있다.

```json
{
  "application_id": 31,
  "target_role": "백엔드 개발자",
  "user_document": {
    "document_id": 17,
    "file_name": "resume.pdf",
    "local_file_path": "./local-data/documents/17/resume.pdf",
    "page": null,
    "file_ref": "F1"
  },
  "posting_text": "채용공고 본문",
  "company_report": {
    "summary": "보고서 요약 텍스트",
    "change_summary": "보고서 비교·변경 요약 텍스트"
  }
}
```

수신 DTO에 @JsonProperty를 지정해 Java 내부 applicationId·postingText·changeSummary 등과 연결한다.
추가 회사 메타데이터는 받지 않는다. 잘못된 camelCase 입력·추가 필드는 로컬 실행 모드와 HTTP 수신에서 거부한다.
AI 컨텍스트의 입력 이름도 snake_case로 맞췄다. AI 출력 스키마와 가이드 내용의 필드명은 기존 응답 계약을 유지한다.

## 저장하는 테이블

사용자가 제공한 guides 테이블의 네 컬럼만 사용한다.

| DB 컬럼 | 저장 값 |
|---|---|
| guide_id | 서버에서 발급한 양의 고유 ID |
| application_id | 입력 application_id |
| result_json | 검증된 가이드 JSON. 회사 이슈·추천 경험/근거·면접 질문·생성 메타데이터 포함 |
| created_at | 가이드 생성 완료 시각. UTC DATETIME, 초 단위 |

guide_id는 기존 ERD처럼 PK 또는 UNIQUE 제약이 있어야 한다. AUTO_INCREMENT는 필요하지 않다.
서버 ID는 JavaScript에서도 정밀도 손실 없이 표현되는 정수 범위에서 생성하고, PK 충돌 시 최대 3회 새 ID로 재시도한다.
result_json에는 임의 guideId를 넣지 않으며, 저장 후 반환하는 응답에 실제 guideId를 붙인다.
created_at에는 DB 저장 시점의 NOW()가 아니라 generatedAt과 같은 시각을 넣는다.
DB JSON 컬럼의 형식 검증도 적용된다. MyBatis에서는 값 바인딩(#{...})을 사용한다.

실제 INSERT:

```sql
INSERT INTO guides (guide_id, application_id, result_json, created_at)
VALUES (#{guideId}, #{applicationId}, #{resultJson}, #{createdAt})
```

## 실행

README의 Java 21 설정 후 backend에서 실행한다. 기존 DB에는 수신 application_id의 지원 건이 먼저 있어야 한다.

```powershell
$env:DB_URL = 'jdbc:mysql://localhost:3306/career_dev?connectionTimeZone=UTC&forceConnectionTimeZoneToSession=true&characterEncoding=UTF-8'
$env:DB_USERNAME = '실제_DB_사용자'
$dbCredential = Read-Host 'MySQL password' -AsSecureString
$gmsCredential = Read-Host 'GMS key' -AsSecureString
$env:DB_PASSWORD = [System.Net.NetworkCredential]::new('', $dbCredential).Password
$env:GMS_KEY = [System.Net.NetworkCredential]::new('', $gmsCredential).Password
try {
    .\gradlew.bat bootRun --args='--spring.profiles.active=gms-guide-save'
} finally {
    Remove-Item Env:DB_PASSWORD, Env:GMS_KEY -ErrorAction SilentlyContinue
    Remove-Variable dbCredential, gmsCredential -ErrorAction SilentlyContinue
}
```

gms-guide-demo는 DB 없는 파일 전용 실행, gms-guide-save는 MySQL 저장 후 파일에도 결과를 남기는 실행이다.
저장 실패를 성공으로 간주하거나 파일 전용 모드로 자동 전환하지 않는다. 이전 성공 파일은 저장 실패 시 보존된다.
스키마나 운영 데이터를 자동 변경하지 않는다. guide-api 프로필의 POST 엔드포인트는 기본 localhost에서 수신하며 인증·소유권 검사는 B와 추가로 연결해야 한다.

## HTTP 서버 실행

위 Java·DB·GMS 환경변수를 준비한 뒤 CLI의 gms-guide-save 대신 guide-api를 사용한다.

```powershell
.\gradlew.bat bootRun --args='--spring.profiles.active=guide-api'
```

서버는 기본 http://127.0.0.1:8080에서 수신하고 요청을 처리한 뒤 계속 실행된다.
POST /api/v1/applications/31/guides에 [요청 예시](examples/guide-api-request.json)를 application/json으로 보내면 된다.
요청의 application_id와 경로 ID가 같아야 한다. 실제 파일명·서버 저장 경로와 존재하는 지원 건 ID로 예시를 수정한다.
GuideController → GuideCreationService → 생성·검증 → MyBatis 저장 순서다. 저장 완료에만 HTTP 201을 반환한다.
생성 응답의 guideId로 GET /api/v1/guides/{guide_id}를 호출하면 저장된 가이드를 조회한다.
GuideQueryController → GuideQueryService → MyBatis findById 순서이며 AI 호출·PDF 읽기 없이 처리한다.
TEXT/JSON 컬럼의 result_json을 JSON 객체로 파싱해 반환하고 행의 ID·생성 시각을 붙인다. 조회 성공은 200, 없는 가이드는 404다.
오류 응답과 모든 필드는 [API 명세서](api-spec.md)에 있다.
GMS_KEY와 DB_PASSWORD를 설정한 터미널은 서버가 종료된 뒤 위 finally처럼 비밀 환경변수를 제거한다.

## 테스트

일반 test는 DB 없이 실행할 수 있고 실제 MySQL 테스트는 별도로 활성화한다.
GUIDE_MYSQL_TEST_URL은 반드시 격리된 career_guide_test DB를 가리켜야 한다. 테스트가 이 DB 이름을 확인한 뒤 시험 행을 초기화한다.
이 테스트 DB에 실제 업무·개인 데이터를 넣지 않는다.

```powershell
$env:GUIDE_MYSQL_TEST_URL = 'jdbc:mysql://127.0.0.1:33317/career_guide_test?connectionTimeZone=UTC&forceConnectionTimeZoneToSession=true&useSSL=false&allowPublicKeyRetrieval=true'
$env:GUIDE_MYSQL_TEST_USERNAME = '테스트_DB_사용자'
$env:GUIDE_MYSQL_TEST_PASSWORD = '테스트_DB_비밀번호'
.\gradlew.bat test
```

2026-12-14: 설치된 MySQL 8.0을 별도 데이터 폴더·33317 포트에서 실행해 실제 저장·재조회 7개 테스트를 수행했다.
전체 76개 테스트가 통과했다. 기존 career_dev DB의 접속 정보는 제공받지 않아 해당 DB에는 접속하지 않았다.
같은 입력의 중복 생성 방지·버전 보존은 6단계에서 추가한다.

HTTP Controller 추가 후 전체 테스트 115개를 실행해 모두 통과했다. 실제 HTTP·MySQL 통합 테스트 3개는
POST 성공과 생성 완료 시각 저장, 잘못된 AI 결과의 502/미저장, 경로 ID 불일치의 400/AI 미호출을 확인한다.

GET 조회 추가 후 Java 21에서 전체 138개 테스트가 통과했다(건너뜀 0개).
실제 HTTP·MySQL 통합 5개에는 POST 후 GET 결과 일치·AI 추가 호출 없음, 없는 가이드 404, 잘못된 ID 400 검증이 포함된다.
조회 서비스는 TEXT의 잘못된 JSON·배열·문자열·중복 키·후행 JSON과 DB 장애를 안전한 오류로 처리하는지도 검증했다.
