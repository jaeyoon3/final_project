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
추가 회사 메타데이터는 받지 않는다. 잘못된 camelCase 입력·추가 필드는 로컬 실행 모드에서 거부한다.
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
스키마나 운영 데이터를 자동 변경하지 않는다. 현재 인증 API가 없으므로 공개 생성 엔드포인트도 추가하지 않았다.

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
