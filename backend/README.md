# JOB초투성이 백엔드

## 정기 공시 수집

Spring Batch 6.1의 [실행 이력](db/014-disclosure-batch.sql)과 [기업별 대기열](db/015-disclosure-company-queue.sql)을 설치하고 수집 담당 서버에서만 `disclosure.batch.enabled=true`를 사용한다. 기본은 비활성이다. 초기 적재와 동시 실행할 수 없다. [운영 절차](../docs/70-disclosure-batch.md) · [ERD](docs/company-data/erd-disclosure-batch.svg)

## 개인 지원 가이드

별도 Vue 클라이언트의 지원 준비는 [지원 건 API](docs/application-api.md)와 연동한다. [실행 안내](../docs/quickstart.md)에 따라 `team-dev,guide-api`와 `GMS_MODEL=gpt-6.1-sol`을 설정한다. 저장한 지원에서 PDF를 한 개 고르고 분석을 요청한다. 공고는 본문을 받는다. 가이드에 포함한 추천 문장은 해당 경험의 인용과 연결한다. 서버는 응답 후 해당 쪽을 PDFBox로 읽어 인용을 대조한다. 확인용 문서를 별도로 저장하지 않는다. 웹에서 원문과 제안을 검토한 뒤 본인 경험에 맞게 고친다.

## A·B·C·D 통합 실행

Java 21과 로컬 MySQL 8을 준비한다. `backend`에서 Windows는 `.\gradlew.bat --console=plain teamStart`, macOS와 Linux는 `./gradlew --console=plain teamStart`를 사용한다. 이 명령은 루트의 별도 실행 스크립트 없이 동작한다. [Swagger UI](http://127.0.0.1:18196/swagger-ui/index.html)에서 팀연습전자를 검색해 본다.

- 기본 DB는 `career_team_dev`다. 환경 변수 `TEAM_DB_PORT`, `TEAM_DB_USER`, `TEAM_DB_PASSWORD`, `TEAM_HTTP_PORT`로 로컬 설정을 바꿀 수 있다. 암호와 API 키는 Git에 넣지 않는다. 팀 실행은 서버 기동 때 JWT 서명 키를 새로 만든다.
- 첫 실행에 번호가 있는 SQL, `dev/integration-auth-guide.sql`, `db/b-google-identity.sql`, `db/c-application-revisions.sql`, 팀 샘플을 순서대로 적용한다. 이미 적용한 SQL의 체크섬을 검사한다. 통합 설치에 `db/schema.sql`만 단독 실행하거나 같은 DB에 두 설정 절차를 섞지 않는다.
- [지원 건과 지원 기록 API](docs/application-api.md)는 회원 본인의 PDF를 1~3개 연결한다. 수정 시 `expectedRevision`을 넘긴다. 공고만 바뀌면 문서 변경 사유가 붙지 않는다. 저장 가이드 조회에는 AI를 호출하지 않는다. 저장한 입력으로 새 가이드를 생성하는 `/api/v1/applications/{id}/guides/from-saved`는 `guide-api` 프로필, 연동 DB와 GMS 구성이 필요하다.

### Google 로그인 설정

1. [Google 웹 클라이언트 설정](https://developers.google.com/identity/gsi/web/guides/get-google-api-clientid)의 **승인된 JavaScript 원본**에 브라우저에서 사용하는 프론트엔드 주소를 등록한다. 예를 들어 `http://localhost:5174`와 `http://127.0.0.1:5174`는 호스트가 달라 각각 등록한다. 5173 포트를 쓴다면 해당 주소도 별도 등록한다.
2. 서버 환경 변수 `GOOGLE_CLIENT_ID`에 웹 클라이언트의 공개 ID를 지정한다. 로컬 Gradle `teamStart`와 `bootRun`은 이 환경 변수가 없을 때만 [설정 예시](.env.example)에 따라 `backend/.env`의 `GOOGLE_CLIENT_ID` 한 항목을 읽는다. 빈 환경 변수를 명시하면 비활성화된다. 클라이언트 보안 비밀은 필요 없다. 실행 중 설정을 바꾸면 서버를 재시작한다.
3. 프론트엔드 주소에서 `GET /api/auth/google/config` 응답의 `clientId`를 확인한다. ID가 없으면 Google 버튼이 숨겨지며 이메일 로그인은 계속 사용할 수 있다.
4. 신규 회원은 **Google로 계속하기**에서 인증 후 표시 이름을 확인하고 **가입하고 시작하기**를 누른다. 기존 이메일과 겹치면 로그인한 뒤 **마이페이지 → Google 계정 연결**에서 JOB초투성이 비밀번호로 확인한다. 개인 Google 계정은 공용 시연 계정에 연결하지 않는다.

`POST /api/auth/google`는 연결된 계정이면 200과 서비스 JWT, 가입 확인이 필요하면 202와 일회용 가입 정보, 기존 이메일이 있으면 409를 반환한다. `POST /api/auth/google/signup`은 검증한 이메일과 Google 식별자로 회원과 연결을 함께 저장한다. Google로 처음 가입한 회원은 로컬 비밀번호 로그인이 비활성화된다. `GET /api/users/me`는 `googleLinked`와 `passwordEnabled`를 돌려준다.

`teamStart`는 [연결 테이블](db/b-google-identity.sql)을 준비한다. 인증 요청은 3분간 단일 서버 메모리에 보관하며 한 번만 사용한다.

## JOB초(草)와 보고서 변화

실공시 조회는 서버 환경 변수 `OPENDART_API_KEY`를 사용한다. 팀 기본 실행은 외부 법인 목록을 자동 수집하지 않는다. 실제 기업은 별도 DB에서 `company.import-source=dart` 또는 `file`로 적재한다. 기업명 부분 검색과 8자리 고유번호 일치 검색을 지원한다.

| 요청 | 동작 |
|---|---|
| `GET /api/v1/disclosures/activity?end=YYYY-MM-DD&days=28` | 한국 시간 최근 365일 안에서 최대 28일씩 일별 건수 조회 |
| `GET /api/v1/disclosures/day?date=YYYY-MM-DD&page=1` | 선택일 전체 시장의 공시 목록을 10건씩 조회. 원천 5,000건 초과 시 불완전한 목록 대신 502 반환 |
| `GET /api/v1/disclosures/market` | 기존 28일과 일별 최신 10건 계약 유지. 지분 제외는 `excludeEquity=true` |
| `GET /api/v1/companies/{id}/disclosures/calendar` | `year` 필수. `excludeEquity=true` 지원. 수동 확인은 같은 파라미터로 `POST .../calendar/check` |
| `GET /api/v1/companies/{id}/disclosures/changes?year=YYYY` | 기간별 최종 접수본을 대조해 문구·수치와 양쪽 인용을 반환한다. 확대 비교는 `wider`, 직전까지의 변화는 `earlier`로 구분한다. 빠진 표현은 사업 종료를 뜻하지 않는다. |

### v0.32 · 사용자가 요청하는 공시 AI

[AI 변화 감지와 공시 분석](../docs/68-ai-disclosures.md)은 공개 GET으로 저장본을 읽고, 로그인한 사용자의 POST로 새 결과를 만든다. [012 AI 감지](db/012-disclosure-deep-comparisons.sql)와 [013 공시 분석](db/013-disclosure-briefs.sql)은 검토를 마친 0건도 저장한다. 정기보고서 두 건을 대조하기 어렵다면 투자·계약·자산양도 등의 공시 원문을 선별해 분석한다. 두 경로에서 개인 PDF는 보내지 않는다. [요청 형식](docs/company-data/README.md#api-목록) · [공개 결과 ERD](docs/company-data/erd-disclosure-ai.svg)

### v0.27 · 자동 비교 저장

`teamStart`는 [010 자동 비교](db/010-disclosure-changes.sql)를 포함한 번호별 SQL을 순서대로 적용한다. [011 일별 보관](db/011-disclosure-days.sql)은 `disclosure_days`와 `disclosure_day_items`를 추가한다. 수동 설치 DB는 [010부터 013까지의 적용 순서](../docs/quickstart.md)를 확인한다. [수집 시작 옵션과 검증 기록](../docs/66-disclosure-archive.md) · [일별 ERD](docs/company-data/erd-disclosure-days.svg)

 [통합 ERD](docs/company-data/erd-team-jj.svg) · [비교 저장 구조](../docs/63-erd.md)

- 기업·접수 연도·정기보고서 후보의 입력 해시·알고리즘 버전을 키로 사용한다. 서버 메모리에 없으면 MySQL에서 결과와 근거를 검증해 읽는다. 정정본이나 규칙이 달라지면 기존 행을 보존하고 새 행을 쓴다.
- 완료한 `CHANGED`와 `NO_MATCH`만 저장한다. 자료 부족과 부분 수집은 5분만 메모리에 둔다. DB 읽기가 실패하면 원문을 비교하며, 쓰기가 실패해도 계산한 결과를 반환한다. 자동 비교 자체는 GMS를 호출하지 않는다.
- [MySQL 통합 시험](src/test/java/com/ssafy/enterprise/company/DisclosureChangesMySqlTests.java)은 빈 전용 스키마 `career_disclosure_test`를 가리키는 `DISCLOSURE_MYSQL_TEST_URL`과 시험용 `GUIDE_MYSQL_TEST_USERNAME`, `GUIDE_MYSQL_TEST_PASSWORD`를 사용한다. `backend`에서 `./gradlew integrationTest --tests '*DisclosureChangesMySqlTests'`로 실행한다. 시험이 001과 010을 적용하고 생성한 테이블을 정리한다.

시장 활동과 일별 목록은 [OpenDART 분류](https://opendart.fss.or.kr/guide/detail.do?apiGrpCd=DS001&apiId=2019001) D 및 I004의 접수번호 합집합을 제외한다. 오늘 접수 중인 시장 자료는 서버 메모리에서 최대 10분간 사용하고 한국 시간 자정을 넘겨 재사용하지 않는다. 과거 일별 자료는 011 DB를 먼저 읽고, 미보관·장애 시 메모리와 OpenDART를 이용한다. 과거 메모리 보관 시간은 24시간이다. 개별 기업 연간 공시의 일반 조회는 24시간이다. 수동 재확인은 60초다. 마감한 날짜는 MySQL 저장본을 먼저 읽는다. 정기 수집을 켜면 매일 01시에 전날 목록을 저장하고 일요일 02시에 최근 9일을 확인한다. 02시 30분부터 20분마다 6개 그룹을 순서대로 비교하고 04시 30분에는 누락 날짜와 대기 기업을 확인한다. 모든 시각은 한국 기준이다. [예약 활성화와 조회 SQL](../docs/70-disclosure-batch.md)을 확인한다. 전체 활동 최초 조회는 범위를 나눠 최신 구간을 먼저 표시한다. 제공처 오류가 나면 확인하지 못한 날짜를 0건으로 처리하지 않는다.

[팀 공유 요약본](docs/integration/guide-http-summary.md)에서 생성·조회 화면과 사용 순서를 볼 수 있다. [팀 공유 상세본](docs/integration/guide-http.md)에는 요청 JSON, 권한 검사, DB 대조 및 재현 절차가 있다.

## D 담당 AI 가이드

Java 21, Spring Boot 4.2.0, Spring AI 2.1.0을 사용한다.
API 명세: [D 담당 가이드 생성·저장·조회 API](docs/api-spec.md). POST 생성·GET 조회 Controller와 오류 응답을 구현했으며 guide-api 프로필에서 실행한다.
1단계에서 GMS Responses API 연결을 확인했고, 2단계에서 가이드 입력·출력 구조를 정리했다.

2단계 계약과 샘플: [가이드 입력·출력 계약 v4](docs/guide-contract.md).
서버가 로컬 PDF 원본을 GMS에 파일로 첨부하고 company_sources의 요약·변경 요약과 채용공고를 함께 보내 회사 이슈, 추천 경험과 근거 원문, 면접 질문을 생성하는 구조다.
B 담당의 페이지별 텍스트 추출은 사용하지 않는다. 실제 GMS PDF 첨부 호출 성공을 확인했다.
로컬 원본 파일 입력 예시는 [guide-local-input.json](docs/examples/guide-local-input.json)에 있다.
3단계에는 PDF 원본 첨부 생성 서비스와 로컬 실행 모드를 추가했고, 4단계에는 페이지 범위·엄격한 JSON·근거 참조 검증을 보완했다.
5단계에서 MyBatis·MySQL 저장을 추가했다. 가이드 생성 HTTP API도 구현했다. 통합 브랜치는 B의 JWT 인증과 소유권 검사를 사용한다. 입력 버전과 중복 생성 제어는 후속 단계다.

## 가이드 HTTP API

`guide-api` 프로필에서 B의 로그인 토큰으로 가이드를 생성하고 조회한다.

| 요청 | 성공 | 필요한 데이터 |
| --- | --- | --- |
| `POST /api/v1/applications/{application_id}/guides` | 201 및 발급한 `guideId` | 본인 지원 건, 연결된 PDF 문서 ID, 직무, 공고와 공시 요약 |
| `GET /api/v1/guides/{guide_id}` | 200 및 저장된 JSON | 같은 회원의 토큰, 생성 응답의 `guideId` |

팀 서버 실행 방법과 검증에 사용한 명령은 [HTTP 검증 기록](docs/integration/guide-http.md)에 있다. 각 필드와 오류 상태는 [API 명세](docs/api-spec.md)에서 확인한다. 아래 단계별 기록에 적힌 수치는 당시 D 브랜치에서 실행한 결과다.

## 5단계: guides 저장·snake_case 수신 (2026-12-14)

수신 JSON은 `application_id`, `target_role`, `user_document`, `posting_text`, `company_report`다.
`company_report` 안에는 `summary`, `change_summary`만 받는다. Java 내부 이름은 DTO의 `@JsonProperty`로 연결한다.

`gms-guide-save` 프로필에서는 검증 완료 후 기존 `guides` 테이블의 네 컬럼에 MyBatis로 저장한다.
`guide_id`는 서버에서 발급하며 AUTO_INCREMENT나 추가 컬럼을 요구하지 않는다.
`application_id`는 받은 값, `result_json`은 가이드 내용, `created_at`은 가이드 생성 완료 시각(UTC·초 단위)이다.
DB의 기본 CURRENT_TIMESTAMP 대신 생성 완료 시각을 명시적으로 넣으므로 실제 저장 시간이 생성 시간을 바꾸지 않는다.

DB 접속 실패·없는 지원 건은 AI 호출 전에 거부한다. AI·검증 실패는 INSERT하지 않는다.
AI 호출 후 저장 직전에 지원 건을 다시 확인하고 짧은 트랜잭션에서 저장한다.
ID 충돌은 새 ID로 재시도하며 기존 행을 덮어쓰지 않는다. 같은 입력의 재사용·중복 생성 제어는 6단계다.

실행에 필요한 `DB_URL`, `DB_USERNAME`, `DB_PASSWORD`와 명령은 [가이드 저장 안내](docs/guide-storage.md)에 있다.
MyBatis XML의 INSERT와 resultMap에서 DB 컬럼과 Java 필드를 명시적으로 매핑한다.
기존 DB의 스키마·데이터를 자동 생성/변경하지 않는다. 수신한 application_id에 해당하는 지원 건은 미리 존재해야 한다.

설치된 MySQL 8.0을 별도 포트·데이터 폴더에서 실행해 실제 JSON 컬럼·생성 시각·네 컬럼 INSERT를 검증했다.
전체 테스트 76개 통과(실제 MySQL 테스트 7개 포함, 건너뛴 테스트 0개). 기존 career_dev에는 접속하지 않았다.
5단계 후 HTTP 생성·조회와 B의 인증·소유권 검사를 연결했다. 현재 요청의 기업 자료와 공고는 호출자가 준비한다.

## 4단계: 결과 검증 (2026-12-14)

- PDFBox 3.0.8로 PDF 구조를 읽어 전체 페이지 수를 확인한다. 텍스트 추출·OCR·렌더링 없이 원본 바이트를 그대로 AI에 보낸다.
- 읽을 수 없는 PDF·암호화된 PDF·페이지 없는 PDF와 범위 밖 선택 페이지는 AI 호출 전에 거부한다.
- AI가 인용한 페이지는 실제 전체 페이지 범위와 선택 페이지 조건을 모두 만족해야 한다.
- `GuideAiResultParser`가 잘못된 JSON, 중복 JSON 키, 누락·null·추가 필드, 타입 불일치, 뒤에 붙은 JSON/문자열을 거부한다. 숫자나 문자열을 임의로 변환해 수용하지 않는다.
- 기존 검증기가 빈 문장·개수 제한·중복 ID·문서/회사/공고 근거·경험/질문 연결 관계를 검사한다.
- 완료되지 않은 AI 응답과 검증 실패는 `ERR_AI_INVALID_RESULT`, 문서 활용 근거 없음은 `ERR_DOCUMENT_UNREADABLE`로 처리한다.
- 검증 실패 시 결과 파일을 새로 생성하거나 기존 성공 파일을 덮어쓰지 않는 것을 실행 모드 테스트로 확인했다.
- `user_document.page_count`는 서버가 읽어 AI에 전달하며, 결과 `generation.pdfPageCount`에도 기록한다. 외부 입력의 company_report는 summary·change_summary 두 필드뿐이다.

인용문 자체의 원문 일치 검증은 포함하지 않는다. 문서 근거는 계속 `MODEL_REPORTED`다.
CLI는 실패 코드와 함께 종료하고, HTTP에서는 같은 오류 코드를 400·404·422·502·503 상태로 반환한다.
검증 테스트는 실제 키 없이 로컬 HTTP 서버와 3쪽짜리 빈 PDF를 사용하며, 개인 이력서나 외부 GMS를 호출하지 않는다.
Java 21에서 전체 테스트 58개가 통과했다. JSON 파싱 17개·결과 검증 19개·PDF 로더 5개·생성 흐름 13개와 기존 설정/연결 테스트 4개다.

## 기업 입력 변경 (2026-12-13, v4)

분석 입력은 사용자 PDF 원본 + 회사 정기보고서 요약/변경 요약 + 채용공고다.
`companyDisclosure`는 `company_report`로 교체했다. `summary`는 `company_sources.summary`,
`change_summary`는 `company_sources.change_summary`에 대응한다. DB에서 이미 정리한 비교 텍스트를 그대로 받는다.
`company_report`에는 `summary`와 `change_summary` 두 필드만 사용한다. 다른 회사 필드는 요구하지 않는다.
근거는 `C1_SUMMARY`와 `C1_CHANGE_SUMMARY`로 나누고 응답에 실제 원천 컬럼을 표시한다.
둘 중 하나만 있어도 사용하며, 둘 다 없으면 회사 이슈를 만들지 않는다.

기업 보고서/공고를 DB에서 조회하는 연결은 아직 추가하지 않았다. 가이드 저장은 5단계의 MyBatis 경로로 구현했다.
현재 `local-data/guide-input.json`의 회사 자료는 더미다. 이전 실제 입력은 `guide-input-v3.json`에,
기존 실제 결과는 `guide-result.json`에 그대로 보존했다. 기존 결과를 새 v4 분석 결과로 표시하지 않는다.
Java 21에서 전체 테스트 12개가 통과했다. 회사 자료의 양쪽 전달·한쪽 누락·양쪽 누락·없는 변경 요약 인용 거부를 확인했다.

## 3단계: 실제 PDF로 가이드 생성

`local-data/documents/17/` 아래에 사용할 PDF를 두고,
[더미 입력 예시](docs/examples/guide-demo-input.json)를 `local-data/guide-input.json`으로 복사한 뒤
`user_document.file_name`과 `local_file_path`를 실제 파일명에 맞춘다.
현재 예시는 더미 summary·change_summary와 MIS 공고 9개 항목을 사용한다. 실제 분석 전 company_report의 두 텍스트를 A의 저장 자료로 바꾼다.
`target_role`은 백엔드 개발자, `page=null`은 전체 PDF 분석이다.

아래 Java 21 환경변수 설정 후 키를 숨김 입력으로 받아 실행한다.

```powershell
$gmsCredential = Read-Host 'GMS key' -AsSecureString
$env:GMS_KEY = [System.Net.NetworkCredential]::new('', $gmsCredential).Password
try {
    .\gradlew.bat bootRun --args='--spring.profiles.active=gms-guide-demo'
} finally {
    Remove-Item Env:GMS_KEY -ErrorAction SilentlyContinue
    Remove-Variable gmsCredential -ErrorAction SilentlyContinue
}
```

성공 결과는 `local-data/guide-result.json`에 저장하고 종료한다. 이 파일 전용 모드에서는 DB에 저장하지 않는다. DB 저장 모드는 아래 5단계를 사용한다.
`GUIDE_INPUT`, `GUIDE_OUTPUT`, `GUIDE_STORAGE_ROOT` 환경변수로 로컬 경로를 바꿀 수 있다.
CLI 전용 실험이며 HTTP 포트를 열지 않는다. 개인 PDF·입력·결과는 모두 `local-data/`에서 Git 제외된다.

- `GuideGenerationService`: Spring AI Responses 모델에 원본 PDF와 컨텍스트를 보내고 JSON 스키마로 결과를 받는다.
- `GuideAiResult` / `GuideGenerationInput`: 2단계 계약을 Java record로 표현한다.
- `LocalPdfLoader`: 저장 루트 안의 PDF인지 확인하고 전체 페이지 수·선택 범위와 원본 SHA-256을 확인한다. 텍스트 추출은 하지 않는다.
- `prompts/guide-system.txt`: 회사 보고서 요약·변경 요약과 직무 해석 분리, PDF 인용, 문서 내 명령 무시, 원문에 없는 성과 추가 방지.
- `GuideAiResultParser` / `GuideResultValidator`: 엄격한 JSON 파싱 후 구조·개수·실제 페이지 범위·참조 관계를 검사한다. 인용문의 실제 원문 일치를 자동 검증하는 기능은 아니다.

가이드 호출은 별도 6,000 출력 토큰 예산을 사용한다. 연결 확인의 128 토큰 제한은 유지한다.
개인 지원 가이드와 PDF 실험의 모델 응답 대기 기본값은 120초다. `GUIDE_RESPONSE_TIMEOUT`으로 조정한다. 공통 GMS 설정은 20초이며 가이드의 자동 재시도는 0회다. [기업 이슈 연결과 검증](../docs/72-issue-guide.md)
문서 인용은 `MODEL_REPORTED`, 서버가 붙인 요약·변경 요약·공고 텍스트는 `INPUT_MATCHED`로 구분한다.
`generation`에 사용 모델·응답 ID·프롬프트 버전·PDF 해시·실측 소요 시간·토큰 사용량을 기록한다.
API 키나 PDF 원본·생성 결과 전체를 애플리케이션 로그에 출력하지 않는다.

### 이전 v3 실제 실행 결과 (2026-12-11, 공시 사업 개요 입력)

- Java 21에서 전체 테스트 8개 통과: 컨텍스트 1개, 연결 2개, PDF 생성 4개, 실행 프로필 설정 1개.
- 사용자가 지정한 3쪽 이력서 PDF 원본, 공시 발췌, MIS 공고 9개 항목을 사용했다.
- `gpt-6.1-sol`로 회사 이슈 1개, 추천 경험 3개, 면접 질문 5개를 생성했다.
- 성공 호출 실측 45.88초, 입력 6,592토큰·출력 2,629토큰·합계 9,221토큰이었다.
- 실제 결과는 Git 제외된 `local-data/guide-result.json`에 보존한다. 키는 파일에 저장하지 않았다.
- 첫 호출은 공통 프로필의 20초 제한으로 연결 시간이 초과됐다. PDF 실행 모드에 모델별 60초 제한을 분리해 재시도에 성공했다.
- 문서 근거 11개는 원본의 해당 페이지를 시각적으로 대조했다. 코드의 자동 검증은 구조·참조 검사이며 상태는 MODEL_REPORTED를 유지한다.
- 운영용 인증·HTTP API·MyBatis 저장·동시 생성 제어는 아직 구현하지 않았다.

## 실행

PowerShell에서 Java 21의 `JAVA_HOME`을 설정한 뒤 실행한다.
프로젝트 내부의 검증용 JDK를 받았다면 다음처럼 선택할 수 있다.

```powershell
cd C:\final_ssafy\backend
$env:JAVA_HOME = (Get-ChildItem .\.local-tools\jdk21 -Directory | Select-Object -First 1).FullName
$env:GRADLE_USER_HOME = "$PWD\.local-tools\gradle-home"
```

키는 파일이나 명령 기록에 남기지 않도록 숨김 입력으로 받는다.
`gms-smoke` 실행에는 GMS 키를 환경 변수로 전달한다. 위의 Gradle 설정은 `.env`에서 Google 웹 클라이언트 ID만 읽는다.

```powershell
$gmsCredential = Read-Host 'GMS key' -AsSecureString
$env:GMS_KEY = [System.Net.NetworkCredential]::new('', $gmsCredential).Password
try {
    .\gradlew.bat bootRun --args='--spring.profiles.active=gms-smoke'
} finally {
    Remove-Item Env:GMS_KEY -ErrorAction SilentlyContinue
    Remove-Variable gmsCredential -ErrorAction SilentlyContinue
}
```

성공하면 `GMS connection check succeeded: GMS_OK`를 출력하고 종료한다.
`gms-smoke`는 `gms` 프로필을 함께 활성화하며 HTTP 서버를 열지 않는다.
모델은 기본 `gpt-6.1-sol`이며 `GMS_MODEL` 환경변수로 변경할 수 있다.
일반 서버에서 GMS 빈만 활성화하려면 `--spring.profiles.active=gms`를 사용한다.
프로필 없이 실행하면 키가 필요하지 않고 AI 호출도 발생하지 않는다.

## 구성과 검증

- `application-gms.properties`: GMS 주소, Responses API, 모델, 20초 타임아웃, 자동 재시도 0회.
- `GmsConnectionService`: `ChatClient`를 통한 고정 연결 확인 요청.
- `GmsSmokeRunner`: 명시적으로 선택한 연결 확인 모드에서만 요청하고 종료.
- `./gradlew.bat test`: 실제 키 없이 로컬 HTTP 서버로 경로·인증 헤더·모델·응답 해석과 재시도 제한 확인.

실제 요청 주소는 `https://gms.ssafy.io/gmsapi/api.openai.com/v1/responses`다.
SDK가 `/responses`를 붙이므로 base URL에 `/v1`까지 넣는다.
현재 출력 토큰 제한 128은 짧은 연결 확인용이며, 가이드 생성 단계에서 별도 설정으로 분리한다.
키와 외부 응답 본문을 로그에 추가하지 않는다.

## 1단계 확인 결과 (2026-12-11)

- Java 21에서 `gradlew.bat test` 성공: 기본 컨텍스트 1개, GMS 로컬 HTTP 통합 테스트 2개 통과.
- `gms-smoke`로 실제 GMS의 `gpt-6.1-sol` 호출 성공: `GMS_OK` 확인 후 정상 종료.
- 실제 키는 실행 프로세스의 환경변수로만 전달했으며 소스·설정 파일에는 저장하지 않음.
- MyBatis·DB 저장·개인 가이드 생성 API는 다음 단계에서 구현.

공식 자료: [Responses API](https://docs.spring.io/spring-ai/reference/api/chat/openai-responses-chat.html),
[Spring AI 버전 호환표](https://github.com/spring-projects/spring-ai#readme).
