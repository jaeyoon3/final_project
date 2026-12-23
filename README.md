# 취업할지도

**기업을 이해하고, 나의 경험을 발견해, 자소서와 면접을 준비하는 AI 취업 지원 플랫폼**

지원할 회사와 직무를 선택하고 이력서·포트폴리오 PDF와 채용공고를 입력하면, OpenDART 공시의 사업 변화와 개인 경험을 연결한 가이드를 제공한다. 가이드를 받은 뒤에는 AI 후속 질문으로 경험을 구체화하고, 확인한 경험을 보관해 다음 지원에도 활용할 수 있다.

## 1. 주요 기능

| 기능 | 현재 백엔드 |
|---|---|
| 회원 | 이메일 회원가입·JWT 로그인·로그아웃·내 정보 수정·탈퇴·비밀번호 재설정, 선택적 Google 로그인/계정 연결 |
| 기업 탐색 | 이름 또는 8자리 DART 고유번호 검색, 페이지/커서 검색, 기업 상세·개황·재무 |
| 공시 | 전체 시장의 최근 공시 활동과 일별 목록, 기업별 공시 달력, 정기보고서 수집·비교·원문 조회, 공시 해석 및 저장본 재사용 |
| 내 문서 | 10MB 이하 PDF 원본 업로드·목록·상세·열람·선택 삭제, 회원당 최대 10개, JWT 소유권 검증 |
| 지원 건 | 기업·직무·채용공고·본인 PDF 1~3개 연결, 수정·삭제·revision 이력 |
| AI 가이드 | PDF 원본 + 저장된 기업 공시 요약/변경 요약 + 공고 분석; 기업 이슈, 추천 경험, 근거, 예상 면접 질문, 자소서 작성 방향 |
| AI 경험 인터뷰 | 가이드에서 발견한 PDF 경험 후보에 기반한 첫 질문, 한 번에 하나의 후속 질문, 답변·건너뛰기·중단 후 이어보기 |
| 경험 보관함 | 확인한 STAR 경험 저장·조회·검색·수정·삭제·태그·지원 기업별 사용 기록 |
| 보완 가이드 | 저장된 가이드에 확인된 STAR 사실과 추가 작성 방향·면접 질문을 결합한 새 가이드 저장; 최초 결과 보존 및 재조회 |

초기 가이드 생성에는 추가 인터뷰가 필수가 아니다. 사용자 답변에 없는 결과·수치·성과를 만들어 내지 않으며, AI PDF 인용은 모델이 보고한 근거로 표시한다. 최종 자소서를 대신 작성하는 서비스가 아니라 사용자가 근거를 확인하며 작성하도록 돕는 서비스다.

## 2. 사용자 흐름

```mermaid
flowchart TD
 A[기업 검색 및 공시 수집] --> B[PDF 업로드 및 채용공고 입력]
 B --> C[지원 건 저장]
 C --> D[AI 1차 가이드 생성]
 D --> E[기업 이슈·추천 경험·면접 질문·자소서 작성 방향]
 E --> F{경험 보완 여부}
 F -->|건너뛰기| G[기존 가이드 저장본 열람]
 F -->|인터뷰 시작| H[AI가 PDF 추천 경험을 기준으로 질문]
 H --> I[답변 또는 건너뛰기]
 I --> J[STAR 검토 및 경험 확정]
 J --> K[경험 보관함]
 K --> L[보완 가이드 새 버전 저장]
 L --> G
 K --> M[다른 지원 건에서 경험 선택]
```

## 3. 기술 스택 및 구성

- Java 21, Spring Boot 4.2.0, Gradle Wrapper
- Spring MVC, Spring Security, JWT, Spring AI 2.1.0
- MyBatis, JdbcTemplate, MySQL 8.0
- PDFBox(PDF 구조·크기 검사), 로컬 파일 저장소
- 외부 연동: OpenDART, GMS, 선택적 금융위원회 API·Google·SMTP
- 문서: SpringDoc OpenAPI/Swagger

| 영역 | 경로 |
|---|---|
| 백엔드 소스 | `backend/src/main/java/com/ssafy/enterprise/` |
| 인증·문서 | `auth/`, `document/` |
| 기업·공시 | `company/` |
| 지원 건 및 가이드 | `application/`, `guide/` |
| 경험·인터뷰 | `experience/` |
| AI 프롬프트 | `backend/src/main/resources/prompts/` |
| DB 변경 SQL | `backend/db/` |
| 정적 테스트 페이지 | `backend/src/main/resources/static/guide-test.html` |
| 상세 API·테스트 기록 | `backend/docs/`, `docs/` |

현재 이 작업 폴더에는 별도 Vue 프론트 소스가 없다. 과거 화면 캡처와 Vue 검증 기록은 참고용이며 현재 백엔드의 프론트 연결 완료를 의미하지 않는다. 실제 UI는 새 프론트에서 연결하고, 개발 중에는 Swagger와 독립 HTML을 사용한다.

## 4. 로컬 실행

### 4.1 실제 기업·AI 실습 (Windows)

JDK 21, 실행 중인 MySQL 8.0, 인터넷 연결(첫 Gradle 다운로드 및 외부 API)을 준비한다. 기존 로컬 DB는 `career_dev`를 사용한다. MySQL 접속 계정은 자신의 로컬 설정을 사용한다.

`backend/.env`에 다음 항목을 설정한다. 실제 비밀번호·키를 Git에 커밋하지 않는다.

```properties
DB_URL=jdbc:mysql://127.0.0.1:3306/career_dev
DB_USER=YOUR_LOCAL_DB_USER
DB_PASSWORD=YOUR_LOCAL_DB_PASSWORD
JWT_SECRET_BASE64=YOUR_BASE64_ENCODED_32_BYTE_OR_LONGER_SECRET
OPENDART_API_KEY=YOUR_DART_KEY
GMS_API_KEY=YOUR_GMS_KEY
AI_MODEL=gpt-6-luna
GMS_MODEL=gpt-6-luna
# 선택: FSC_API_KEY, GOOGLE_CLIENT_ID, MAIL_*
```

API 모델은 실제 GMS 계정에서 지원하는 모델이어야 한다. 기업 분석은 AI_MODEL 설정, PDF 가이드는 GMS_MODEL 설정을 사용한다. 설정 예시는 키가 없는 값으로만 관리한다. 서버 시작 전에 DB 스키마가 준비돼 있어야 한다(`spring.sql.init.mode=never`).

이미 설치된 career_dev에는 적용하지 않은 마이그레이션만 번호 순으로 적용한다. 기존 테이블과 데이터를 지우지 않는다.

```bat
cd backend
apply-career-dev-009.cmd
apply-career-dev-010.cmd
apply-career-dev-011.cmd
apply-career-dev-012.cmd
start-career-dev.cmd
```

009는 공시 해석, 010은 경험 보관함과 사용 기록, 011은 가이드 기반 인터뷰 세션, 012는 PDF 삭제 이력 테이블이다. 이미 완료한 마이그레이션은 다시 실행하지 않는다. SQL 스크립트는 단일 적용을 전제로 하며 오류가 나면 기존 객체와 권한을 확인한다.

- 회사 데이터가 없는 DB라면 법인 목록을 먼저 적재해야 한다. 기존 DB에는 적재 여부를 기업 검색으로 확인한다.
- 새 DB를 처음 구성할 때는 아래 팀 실행기로 career_team_dev를 자동 초기화한 후 서버를 종료하고 .env의 DB_URL을 해당 DB로 지정하여 실제 키 설정으로 실행하거나, [DB 통합 설치 안내](docs/quickstart.md#5-실제-데이터와-ai가-필요한-경우)의 별도 통합 DB 절차를 사용한다. 같은 DB에 여러 초기화 방식의 SQL을 섞지 않는다.
- 실기업 적재는 애플리케이션의 `--company.import-source=dart` 또는 `--company.import-source=file --company.import-file=...`를 사용하는 비웹 모드이다. 기존 로컬 DB에 대한 예시(백엔드 서버 종료 후, .env 설정 및 DB 초기화 완료 상태):

```bat
gradlew.bat bootJar
java -jar build/libs/enterprise-0.0.1-SNAPSHOT.jar --spring.profiles.active=local-services --spring.main.web-application-type=none --company.import-source=dart
```

OpenDART 법인 ZIP으로 가져올 경우 위 마지막 옵션을 file 모드로 변경한다. DART 키만 넣어서는 법인 목록이 자동 적재되지 않는다.

서버 로그에 `Tomcat started on port 18196`, `Started EnterpriseApplication`이 표시되면 실행 완료이며 터미널을 유지한다. GMS 키 설정 시 local-services, guide-api, gms, mysql 프로필을 확인한다.

- [Swagger UI](http://127.0.0.1:18196/swagger-ui/index.html)
- [OpenAPI JSON](http://127.0.0.1:18196/v3/api-docs)
- [삼성전자 가이드 테스트 HTML](http://127.0.0.1:18196/guide-test.html)

### 4.2 외부 키 없는 팀 샘플

`backend`에서 실행:

| Windows PowerShell | macOS / Linux |
|---|---|
| `.\gradlew.bat --console=plain teamStart` | `./gradlew --console=plain teamStart` |

기본 DB는 career_team_dev, HTTP 포트 18196이다. TEAM_DB_USER, TEAM_DB_PASSWORD, TEAM_DB_PORT를 필요에 따라 설정한다. 이 실행기는 회원/지원/경험/공시 샘플의 마이그레이션을 순서대로 적용하고 검색·상세·공시 XML을 점검한다. 외부 키 없이 새 GMS 가이드 생성은 불가능하다. 자세한 내용은 [팀 실행 안내](docs/quickstart.md).

## 5. 프론트 연동 방법

### 공통 설정

백엔드는 로컬 18196번 포트에 바인딩한다. Vite 개발 환경에서는 같은 출처 요청이 되도록 프록시를 사용한다. 프론트에서 MySQL/DART/GMS에 직접 요청하거나 API 키를 노출하지 않는다.

```js
// vite.config.js의 defineConfig 내부 예시
server: {
  proxy: {
    '/api': { target: 'http://127.0.0.1:18196', changeOrigin: true }
  }
}
```

로그인 응답의 accessToken을 인증이 필요한 요청의 Authorization: Bearer 헤더로 전달한다. PDF 업로드는 FormData의 file 항목이며 Content-Type을 직접 지정하지 않는다. 401은 재로그인, 404는 자료/소유권 확인, 409는 최신 version/revision 재조회, 422/502/503은 원문·AI·DB 오류 안내와 재시도를 적용한다. BIGINT ID는 JS safe integer 범위를 확인하고 임의로 반올림하지 않는다.

### 기존 프론트가 있다면

아래 이름은 **권장 역할·파일 예시**이며 현재 Vue 소스가 없으므로 실제 파일명과 1:1로 검증한 목록은 아니다.

| 기존 역할 (예시) | 추가·수정 내용 |
|---|---|
| router / App nav | 경험 보관함, 가이드 상세와 지원 기록 이동 |
| authApi / 로그인 | JWT 헤더 공통 처리 및 만료 시 재로그인 |
| companyApi / 기업 상세 | /select 공시 저장·비교, 달력·변화·원문·공시 해석 |
| PreparationView / applicationApi | PDF 업로드·지원 건 생성, 공고 본문·선택 자소서 문항·확정 경험 ID 전달 |
| GuideView | 기존 기업 이슈/추천 경험/면접 질문 유지, 자소서 작성 방향 및 원문 근거 표시 |
| GuideView 경험 카드 | AI 인터뷰 시작 버튼, 가이드 추천 경험 ID를 이용한 질문·답변·건너뛰기·검토 |
| ExperienceView (신규) | CRUD, 검색, 사용 기업, STAR·문서 출처 상태, 확정한 경험만 선택 |
| 지원 기록 화면 | 최초/보완 guideId 구분, 저장 가이드 재조회, 버전 충돌 대응 |
| PdfViewer | JWT 인증된 원본 GET을 Blob URL로 열고 사용 후 URL 해제 |

### 프론트를 새로 만든다면

1. 로그인/회원가입 → 공통 API 클라이언트 및 인증 상태
2. 기업 검색·상세/공시 → 기업 ID 선택·공시 데이터 상태 확인
3. 지원 준비 → PDF 등록, 지원 건 POST, 직무 및 공고 입력
4. 가이드 상세 → 기존 1차 분석을 먼저 표시
5. 추천 경험 카드 → 대화형 인터뷰 모달 또는 페이지 (STAR 네 칸을 처음부터 채우게 하지 않음)
6. 인터뷰 검토/확정 → 보관함 저장, 보완 가이드 생성 버튼
7. 경험 보관함 → 검색·수정·삭제·재활용
8. 지원 이력 → 가이드 ID 재조회 및 입력 변경 사유 표시

추가 경험 입력이나 AI 인터뷰를 초기 가이드의 필수 조건으로 만들지 않는다. 사용자에게 AI 전송 범위와 비용을 알리고 동의한 후 호출한다. 공시 수집·PDF 분석은 수십 초 이상 걸릴 수 있어 진행 상태와 요청 중 중복 클릭 방지를 적용한다.

## 6. API 연결 순서 및 명세

기본 URL: http://127.0.0.1:18196 (Vite 프록시 사용 시 상대 경로). 회원·문서·지원·가이드·경험 API에는 JWT가 필요하다.

| 메서드 | 경로 | 주요 입력/결과 |
|---|---|---|
| POST | /api/auth/signup | email, name, password |
| POST | /api/auth/login | email, password → accessToken |
| GET | /api/users/me | 내 정보 |
| GET | /api/v1/companies | keyword, page, size → items |
| POST | /api/v1/companies/{companyId}/select | 공시 수집, 비교 |
| GET | /api/v1/companies/{companyId} | 상세, 저장 공시 |
| POST | /api/documents | multipart file → documentId |
| GET | /api/documents | 내 문서 목록 |
| GET | /api/documents/quota | 내 문서 사용량·최대 개수·남은 개수 |
| DELETE | /api/documents/{documentId} | 본인 PDF 원본 삭제 (204) |
| GET | /api/documents/{documentId}/file | PDF 원본 |
| POST | /api/v1/applications | companyId, roleName, postingText, documentIds |
| PATCH | /api/v1/applications/{id} | expectedRevision, 변경 필드 |
| GET | /api/v1/applications | 지원 건 목록 |
| GET | /api/v1/applications/{id} | 지원 건 상세 |
| POST | /api/v1/applications/{id}/guides/from-saved | expectedRevision, documentId, 선택 experienceIds·essayQuestion, 경험 사용 시 experienceAiConsent:true |
| GET | /api/v1/guides/{guideId} | 저장 결과 (AI 재호출 없음) |
| GET | /api/v1/experiences/guide-interviews/candidates?guideId=... | 가이드 기반 경험 후보 |
| POST | /api/v1/experiences/guide-interviews | guideId, experienceRef(선택), aiConsent |
| GET | /api/v1/experiences/guide-interviews?guideId=... | 해당 가이드 세션 목록 |
| GET | /api/v1/experiences/guide-interviews/{id} | 질문·답변·현재 버전 |
| POST | /api/v1/experiences/guide-interviews/{id}/answer | expectedVersion, answer/skip/finish, aiConsent |
| POST | /api/v1/experiences/guide-interviews/{id}/confirm | expectedVersion, 선택 title·tags |
| POST | /api/v1/experiences/guide-interviews/{id}/refine | expectedVersion, aiConsent:true → 보완 guideId |
| DELETE | /api/v1/experiences/guide-interviews/{id} | 인터뷰 세션 삭제 |
| GET/POST | /api/v1/experiences | 경험 검색·확정 저장 |
| GET/PUT/DELETE | /api/v1/experiences/{experienceId} | 상세·수정(expectedVersion)·삭제 |

가이드 생성 예시:

```json
{
  "expectedRevision": 1,
  "documentId": 21,
  "experienceIds": [],
  "essayQuestion": "협업 과정에서 문제를 해결한 경험을 설명해 주세요."
}
```

최초 가이드 응답의 guideId와 recommendedExperiences 각 id(예: E1)를 사용해 인터뷰를 시작한다.

```json
{ "guideId": 310, "experienceRef": "E1", "aiConsent": true }
```

응답의 sessionId, version, state.question.question을 화면에 표시하고, 답변할 때 STAR 필드명을 사용자에게 묻지 말고 아래처럼 보낸다.

```json
{ "expectedVersion": 1, "answer": "Swagger로 응답 명세를 통일했어요.", "aiConsent": true }
```

모르면 answer 대신 skip:true, 그만 마치려면 finish:true를 보낸다. completed=true이면 state.starSummary와 missingFields, suggestedTitle, suggestedTags를 검토한다. confirm 호출 뒤 state.confirmedExperienceId가 생기면 보관함에 저장된 것이고, 최신 version으로 refine 호출하면 새 가이드가 저장된다. 후속 보완은 기존 검증된 가이드와 확정된 사용자 답변, 공고·기업 요약·직무를 gpt-6-luna에 전달해 맞춤 질문과 꼬리 질문, 자소서 작성 방향을 분석한다. refine 요청에는 aiConsent:true가 필요하며 PDF 원본은 다시 보내지 않는다. 최초 가이드에서 저장 경험을 선택했다면 from-saved에 experienceAiConsent:true를 함께 보내 추가 AI 분석을 수행한다. 선택 경험이 없다면 기존 PDF 가이드 생성만 수행한다. 실패 시 확정 경험 및 기존 가이드 유지.

**상세 API 문서**

- [기업명 영문 약칭 및 공백 검색](docs/company-search-normalization.md)

- [AI 가이드 가독성 개선 · 기존 응답 형식과 프론트 표시 방법](docs/guide-readability-v1.md)

- [PDF 삭제 및 개수 제한 API](docs/document-management-api.md)
- [기업·공시 API](backend/docs/company-data/README.md)
- [회원 비밀번호 재설정](backend/docs/password-reset.md) · [PDF 저장 및 원본](backend/docs/integration/pdf-storage.md)
- [지원 건 API](backend/docs/application-api.md) · [AI 가이드 계약](backend/docs/api-spec.md)
- [경험 보관함 및 기존 STAR API](docs/experience-interview-vault-api.md)
- [가이드 기반 경험 인터뷰 및 보완 API](docs/guide-experience-interview-api.md)
- [공시 해석 API](docs/shared-interpretation.md) · [테스트 HTML 사용 방법](docs/guide-test-html.md)

## 7. 데이터 및 개인정보

인증·문서·지원 건·가이드·기업 자료는 MySQL, PDF 원본은 기본 `backend/local-data/documents`에 저장된다. 변경 경로는 GUIDE_STORAGE_ROOT/DOCUMENT_STORAGE_DIR 설정을 사용한다. guide 결과는 JSON 스냅샷으로 저장되며 보관함 원본의 이후 수정·삭제가 이미 저장된 가이드 내용을 바꾸지 않는다. 새 인터뷰는 guide_experience_interviews에 대화와 버전을 저장하고 원본 가이드 삭제 시 세션도 삭제된다. 초안은 보관함에 자동 저장하지 않는다.

AI 호출 시 외부 GMS에 PDF 원본과 공고·기업 요약이 전달된다. 후속 질문의 aiConsent=true 요청은 추천 경험 인용과 답변을 전송한다. 동의하지 않거나 모델 질문에 실패하면 기본 맞춤 질문을 반환한다. 보완/확정 경험 분석은 별도 동의가 필수이며 실패 시 새 가이드 저장을 하지 않는다. AI_MODEL/GMS_MODEL의 기본값과 현재 로컬 설정은 gpt-6-luna다. 키·JWT·개인 PDF·DB 덤프는 공개 저장소나 로그에 넣지 않는다.

## 8. 검증 및 제한

```powershell
cd backend
.\gradlew.bat compileJava compileTeamDevJava bootJar
.\gradlew.bat unitTest
.\gradlew.bat test
```

이전 2026-12-21 통합본의 241건 테스트 기록은 [과거 검증 결과](docs/test-results.md)에 보관한다. 신규 코드는 Java 컴파일·bootJar, HTML JS 문법과 직접 스모크(가이드 후보, 질문 순서, 건너뛰기, 확인 답변, 세션 JSON)를 통과했다. JUnit은 오프라인 테스트 의존성 미캐시로 실행하지 못했다. 실제 MySQL·GMS·새 프론트 통합 검증은 별도로 진행해야 한다. 외부 서비스 호출에는 비용과 시간 지연이 발생한다. OCR, 자동 지원, 합격 확률 예측, 최종 자기소개서 대필 및 근거 없는 수치 생성은 제공하지 않는다.

[프로젝트 명세](PROJECT_SPEC.md) · [검증 재현](docs/verification.md) · [최적화 기록](docs/optimization.md) · [이전 개발 기록](docs/history.md) · [백엔드 문서](backend/README.md)

