# 로컬에서 기업 검색부터 지원 저장과 AI 분석까지

`TEAM-JJ`의 백엔드를 실행해 **팀연습전자 검색 → 상세 → 공시 XML → 검색 이어보기**를 확인한다. 여기까지는 회원가입과 외부 API 키가 필요 없다. 이어서 테스트 회원으로 PDF를 올리고 지원 건을 저장할 수 있다. 실제 공시와 AI 가이드 생성은 별도 설정이 필요하다.

기존 `feat/team-quickstart`의 샘플과 `feat/company-search-cursor`의 검색 이어보기를 모두 사용할 수 있다. 이 저장소에서는 루트의 `dev/start`·`dev/start.ps1` 대신 **`backend`에서 Gradle의 `teamStart`**를 실행한다. 이전 통합 기록에서 SQL로 만들던 지원 건과 문서 연결도 이제 API로 처리한다.

## 1. 처음 받기

- Git, **JDK 21**, 실행 중인 **로컬 MySQL 8.0**을 준비한다. `java -version`과 `javac -version`에서 21을 확인한다. 첫 실행에는 Gradle Wrapper와 의존성을 받기 위한 인터넷 연결이 필요하다. 별도 Gradle 설치와 Docker는 필요 없다.
- MySQL 기본 접속은 `127.0.0.1:3306`, 기본 계정은 `root`다. 전용 계정을 쓰려면 이 주소로 TCP 접속할 수 있고 `career_team_dev` 스키마 생성, 테이블·인덱스·외래 키 구성, 조회 및 쓰기 권한이 있어야 한다. 운영 DB와 공용 DB에는 연결하지 않는다.

```sh
git clone --branch TEAM-JJ --single-branch https://github.com/jaeyoon3/final_project.git
cd final_project/backend
```

기존 저장소에서는 작업 중인 변경을 보존하고 `git fetch origin TEAM-JJ` 후 `git switch TEAM-JJ`를 사용한다. 아래 서버 명령은 `backend` 기준이다.

프론트엔드는 별도 터미널에서 저장소 루트의 `frontend`로 이동해 `npm ci`와 `npm run dev`를 차례로 실행한다. 기본 포트는 5173이고 개발 서버가 `/api` 요청을 18196번 포트로 전달한다. [프론트엔드 실행과 환경 설정](../frontend/README.md)

## 2. 서버 실행

| 환경 | 실행 명령 |
|---|---|
| Windows PowerShell | `.\gradlew.bat --console=plain teamStart` |
| macOS·Linux | `./gradlew --console=plain teamStart` |

MySQL 암호가 필요하면 아래처럼 **실행 중에만** 환경 변수로 전달한다. 실행기는 `TEAM_DB_PASSWORD`가 없으면 빈 암호로 먼저 시도한다. 인증 오류 1045가 나고 Java 콘솔이 있을 때만 암호를 다시 묻는다. IDE나 Gradle 터미널에서 질문이 안 뜨면 아래 방식을 사용한다.

**PowerShell**

```powershell
$pw = Read-Host '로컬 MySQL 암호' -AsSecureString
try {
    $env:TEAM_DB_PASSWORD = [System.Net.NetworkCredential]::new('', $pw).Password
    .\gradlew.bat --console=plain teamStart
} finally {
    Remove-Item Env:TEAM_DB_PASSWORD -ErrorAction SilentlyContinue
    $pw.Dispose()
}
```

**Bash** · macOS 기본 셸이 zsh라면 먼저 `bash`를 실행한다.

```bash
(
  read -r -s -p '로컬 MySQL 암호 ' TEAM_DB_PASSWORD
  printf '\n'
  export TEAM_DB_PASSWORD
  ./gradlew --console=plain teamStart
)
```

기본값이 맞지 않으면 실행 **전**에 필요한 변수만 지정한다. PowerShell에서는 `$env:TEAM_HTTP_PORT='18197'`, Bash에서는 `export TEAM_HTTP_PORT=18197`처럼 설정한다.

| 변수 | 기본값과 용도 |
|---|---|
| `TEAM_DB_USER`, `TEAM_DB_PORT` | `root`, `3306`. 로컬 MySQL 계정과 포트 |
| `TEAM_HTTP_PORT` | `18196`. 서버는 `127.0.0.1`에만 바인딩 |
| `TEAM_SMOKE_ONLY` | 기본 미설정. `true`면 자동 확인 후 종료하므로 직접 체험할 때는 해제 |

실행기가 `team-dev` 프로필로 서버를 띄우고 검색·상세·XML·Swagger를 직접 호출한다. **검증 통과**가 보이면 터미널을 열어 둔다. 종료는 `Ctrl+C`다. `teamStart`는 프로세스 환경 변수에 Google ID가 없을 때 `backend/.env`의 `GOOGLE_CLIENT_ID`만 별도로 읽는다. SQL을 수동으로 실행할 필요도 없다.

## 3. Swagger에서 기업과 공시 확인

[Swagger UI 열기](http://127.0.0.1:18196/swagger-ui/index.html) · 포트를 변경했다면 터미널에 출력된 링크를 사용한다. 각 요청에서 **Try it out → 값 입력 → Execute**를 누른다.

| 순서 | 요청 | 확인할 값 |
|---|---|---|
| 1 | `GET /api/v1/companies`에 `keyword=팀연습전자` | `items`에서 `corpCode`가 null인 샘플의 `companyId`를 복사한다. 페이지 번호는 0부터 시작하고 전체 건수는 `totalElements`다. |
| 2 | `GET /api/v1/companies/{companyId}` | `disclosures`에서 `rceptNo`가 `TEAM-DEMO-0001`인 행의 `sourceId`와 `originalUrl`을 확인한다. |
| 3 | 터미널의 **공시 원문** 링크 | `originalUrl`에 `?download=false`를 붙인 주소다. 저장된 XML에 `팀연습전자`가 보인다. |
| 4 | `GET /api/v1/companies/scroll`에 같은 검색어와 `size=1` | 첫 요청에는 `cursor`를 보내지 않는다. 새 DB의 기본 샘플은 1곳이므로 `hasNext=false`, `nextCursor=null`이 정상이다. |

검색 결과가 더 있으면 `nextCursor`를 다음 요청의 `cursor`에 그대로 넣는다. `keyword`, `region`, `infoType`, `size` 중 하나라도 바꾸면 처음부터 다시 조회한다. 페이지 이동과 전체 건수 표시에는 일반 검색을, 기업명과 ID 순서로 이어 읽을 때는 `/scroll`을 쓴다. [여러 기업으로 중복 여부 재현하기](../backend/docs/integration/company-search-cursor.md#다시-실행하기) · [검색 성능 측정 조건](../backend/docs/integration/company-scroll-performance.md)

## 4. 회원·PDF·지원 건 체험

테스트용 계정과 개인정보가 없는 PDF를 쓴다. 로그인 이후에는 HTTP 클라이언트에 `Authorization: Bearer <accessToken>`을 넣는다. Swagger에서 자물쇠가 있는 API는 **Authorize → memberJwt**에 토큰 값만 입력한다. 인증 헤더 입력란이 없는 문서 API는 별도 HTTP 클라이언트에서 호출한다.

1. `POST /api/auth/signup`에 JSON으로 `email`, `name`, `password`를 보낸다. 비밀번호는 8자 이상, UTF-8 기준 72바이트 이하다. 가입 성공은 201이다.
2. `POST /api/auth/login`에 같은 `email`과 `password`를 보내 `accessToken`을 받는다. JWT 기본 유효기간은 **1시간**이다. `GET /api/users/me`로 본인 정보와 만료 시각(`expiresAt`)을 확인한다. 조회만으로는 만료 시각이 늘어나지 않는다.
3. `POST /api/documents`에 `multipart/form-data`의 **file** 필드로 10MB 이하 PDF를 보낸다. 201 응답의 `documentId`를 기록한다. 이미 올렸다면 `GET /api/documents`에서 본인 문서를 선택한다.
4. `GET /api/documents/{documentId}`로 상세 정보를 읽고 `GET /api/documents/{documentId}/content`로 원본을 확인한다. 다른 회원의 문서에 접근하면 404다.
5. `POST /api/v1/applications`에 아래 JSON을 보낸다. **10과 21은 각각 3절의 기업 ID와 3단계의 본인 문서 ID로 교체한다.** 문서는 1~3개를 연결한다. 공고 본문은 생략 가능하며 URL만 넣으면 400이다. 샘플 XML의 `TEAM-DEMO-0001`은 DART의 14자리 접수번호 형식에 맞지 않아 공시 배열을 비운다.

```json
{
  "companyId": 10,
  "roleName": "IT 백엔드",
  "postingText": "외부 API 연동 경험 우대",
  "documentIds": [21],
  "disclosures": [],
  "keywords": ["API 설계", "재시도"],
  "recentIssues": []
}
```

**다시 열기**　201 응답의 `applicationId`와 `revision`을 기록한다. 다시 로그인해 `GET /api/v1/applications`에서 해당 지원 건을 찾고 `GET /api/v1/applications/{id}`에서 세 배열과 `documents`를 확인한다. 각 문서 ID로 4단계의 원본을 받아 다시 읽는다. 이미 올린 파일은 다른 지원 건에도 같은 ID로 연결할 수 있다.

**수정하기**　현재 버전이 1이라면 같은 경로에 `PATCH`로 `{"expectedRevision":1,"postingText":null}`을 보내 공고만 지워 본다. 생략한 배열은 유지되며 `[]`로 비울 수 있다. 최신 버전과 다르면 409다. [지원 기록과 버전 관리](../backend/docs/application-api.md)

### Vue 화면에서 로그인과 지원 기록 확인하기

1. 서버 연결 화면은 로그인 전 **내 지원 가이드**를 숨긴다. 기업 상세에서 **지원 준비**를 누르면 로그인 창이 열린다. 인증을 마치면 같은 기업에서 작성을 이어간다.
2. 직무를 입력한다. 팀연습전자는 참고 공시 없이 진행한다. 실제 공시가 있는 기업은 **참고 공시**에서 기본 **3개**를 유지하거나 **5개** 또는 **10개**를 누른다. 목록과 키워드·최근 이슈는 **자세히 보기**에서 확인한다.
3. **새 PDF 추가**로 10MB·20쪽 이하 텍스트 PDF를 한 번에 한 개씩 올린다. 이미 등록한 파일은 **보관함에서 선택**을 누르고 선택 창의 **PDF 이름 검색**으로 찾는다. 문서를 체크하고 **선택 완료**를 누르면 지원 준비 화면에는 선택한 문서만 표시된다. **지원 저장** 후 **내 지원 불러오기**로 문서와 공시가 복원되는지 확인한다. [지원 준비 화면 안내](56-preparation.md)
4. 같은 탭에서 새로고침한다. 브라우저는 `sessionStorage`에 보관한 접근 토큰과 만료 시각을 확인한 뒤 서버에서 본인 정보를 다시 읽는다. 로그인한 회원의 이름을 누르면 **마이페이지**에서 내 정보와 지원 이력, [내 문서](55-my-documents.md)를 볼 수 있다.
5. 만료 전 **마이페이지 → 로그인 연장**을 누른다. 남은 시간이 5분 이내면 화면의 **시간 연장**으로도 요청할 수 있다. Swagger에서는 본문 없이 `POST /api/auth/extend`를 호출하고 **Authorize**의 토큰을 새 값으로 바꾼다. 연장 시점부터 기본 1시간이 적용되고 직전 토큰은 폐기된다.

[마이페이지와 로그인 연장](46-account.md) · [인증 API 및 설정](../backend/docs/session-and-profile.md)

## 5. 실제 데이터와 AI가 필요한 경우

**기본 샘플은 가상 기업 1곳과 저장 XML 1건**이다. `teamStart`는 외부 법인 목록을 자동 적재하지 않는다. 외부 키만 설정해도 검색 DB에 실기업이 추가되지는 않는다. 실제 법인은 8자리 DART 고유번호로 확인하고 상세 요청에는 검색 결과의 내부 `companyId`를 사용한다.

| 사용 목적 | 필요한 준비와 확인 |
|---|---|
| 전체 시장 공시 | 서버 환경에 `OPENDART_API_KEY`를 지정하고 재시작한다. `GET /api/v1/disclosures/activity?days=7`로 최근 7일을 조회한다. `days`는 최대 28이고 `end=YYYY-MM-DD`로 최근 365일 안에서 종료일을 바꾼다. `GET /api/v1/disclosures/day?date=YYYY-MM-DD&page=1`로 하루 목록을 연다. 최근 28일의 미리보기는 `GET /api/v1/disclosures/market?excludeEquity=true`로 조회한다. 법인 목록 적재는 필요 없다. |
| 기업별 공시 | 별도 DB에 법인 목록을 적재한다. `GET /api/v1/companies/{id}/disclosures/calendar?year=YYYY&excludeEquity=true`에서 한국 기준 올해 또는 직전 두 해를 선택한다. 저장된 상세 공시와 외부 달력은 서로 다른 자료다. |
| 공시 해석 | [009 테이블](../backend/db/009-disclosure-interpretations.sql)과 백엔드 GMS 설정이 필요하다. [공개 조회와 로그인 생성](shared-interpretation.md)은 같은 접수번호·근거의 결과를 재사용한다. |
| AI 변화 감지 | [012 테이블](../backend/db/012-disclosure-deep-comparisons.sql)과 두 정기보고서의 원문이 필요하다. `GET /api/v1/companies/{id}/disclosures/changes/deep`에 `year`와 기본 비교의 `previousRceptNo`·`currentRceptNo`를 보낸다. |
| AI 공시 분석 | [013 테이블](../backend/db/013-disclosure-briefs.sql)이 필요하다. `GET /api/v1/companies/{id}/disclosures/brief?year=YYYY&focus=BUSINESS`로 사업 내용을 조회한다. 면접 준비는 `INTERVIEW`를 사용한다. 정기보고서가 없어도 주요 공시가 있으면 확인할 수 있다. |
| 기업 비교·분석 | 실제 법인의 `POST /api/v1/companies/{id}/select`는 공시를 수집·비교한다. 기업 분석 모델은 `AI_MODEL`, 인증은 `GMS_API_KEY` 또는 `AI_API_KEY`를 사용한다. 금융위 개황 연동에는 `FSC_API_KEY`가 별도로 필요하다. |
| Google 로그인 | 서버에 `GOOGLE_CLIENT_ID`를 설정하고 Google 웹 클라이언트에 프론트 출처를 등록한다. 기존 회원은 마이페이지의 **Google 계정 연결**에서 본인을 확인한다. 신규 회원은 [Google 인증 후 가입 확인](53-google.md)을 선택한다. |
| 개인 가이드 | 팀 DB에서는 `team-dev,guide-api`를 함께 사용한다. `guide-api`가 `gms`와 `mysql`을 활성화한다. 분석 요청 시 선택한 PDF 원본과 지원 정보가 외부 서비스에 전달되고 비용이 발생할 수 있다. |

### 공개 공시 분석 확인하기

1. 실기업의 연간 공시 조회를 먼저 확인한다. 서버에서 `OPENDART_API_KEY`와 `GMS_API_KEY`를 설정하고 `AI_MODEL`을 확인한다. 키와 개인 PDF를 공시 분석 요청에 넣지 않는다.
2. [AI 감지와 공시 분석](68-ai-disclosures.md)의 GET은 누구나 조회할 수 있다. 저장 결과가 없으면 204다. 공시 분석 대상이 없으면 `NO_SOURCE`를 반환한다. 이 과정에서 GMS를 사용하지 않는다.
3. 새 결과가 필요할 때만 로그인해 **AI로 변화 감지**를 누르거나 **AI로 공시 분석**에서 주제를 선택해 **분석 실행**을 누른다. 같은 경로의 POST가 원문과 기존 결과를 확인하며 새로 분석할 때 비용이 발생한다. 검토 결과가 0건이어도 완료한 결과는 다음 조회에서 재사용한다.

### 실기업의 참고 공시를 여러 건 저장하기

법인 목록을 적재했다면 [LG씨엔에스 비교 사례](lg-cns.md)의 고유번호 `00139834`를 확인하고 검색 결과에서 **내부 companyId**를 복사한다. 해당 기업의 2026년 공시 달력에서 두 접수번호를 대조한다. 4절의 지원 건 생성 예시에서 기업 ID를 바꾸고 아래 세 필드를 교체한다. 문서도 같은 DB와 계정의 ID를 사용한다.

```json
{
  "disclosures": [
    {"rceptNo": "20261116001319", "title": "분기보고서 (2026.09)", "publishedOn": "2026-11-16"},
    {"rceptNo": "20260814002448", "title": "반기보고서 (2026.06)", "publishedOn": "2026-08-14"}
  ],
  "keywords": ["GPUaaS", "AI 가속기"],
  "recentIssues": ["분기보고서에 GPU·NPU·DPU를 한 플랫폼에서 통합 제공한다는 설명이 추가됐다."]
}
```

Vue는 지원 준비를 시작한 공시와 비교 대상 정기보고서를 우선해 담는다. 선택한 수보다 공시가 적으면 가능한 만큼만 담는다. **자세히 보기**를 열면 공시명·접수일·접수번호로 목록을 검색하고 최대 20건까지 개별 선택할 수 있다. 여기서 키워드와 최근 이슈도 편집한다. **접기**를 눌러도 선택과 입력 내용은 유지된다.

서버는 공시 한 건당 14자리 접수번호, 300자 이내 제목과 날짜를 받는다. 키워드는 각 50자 이내 12개, 최근 이슈는 각 450자 이내 6건까지 입력한다. 공시 자동 선택은 Vue가 수행하므로 Swagger에서는 배열을 직접 보낸다.

### 팀 DB에서 SOL 가이드 실행하기

1. 2절의 `teamStart`로 DB 초기화를 마치고 `Ctrl+C`로 서버를 종료한다. 이 실행기는 `team-dev`만 지정하므로 개인 가이드 생성에는 아래 `bootRun`을 사용한다.
2. 서버 실행 환경에 `DB_USER`, `DB_PASSWORD`, `JWT_SECRET_BASE64`(32바이트 이상 무작위 키의 Base64), `GMS_API_KEY`를 지정한다. 실기업의 공시를 확인하려면 `OPENDART_API_KEY`도 설정한다. 원본 저장 위치를 변경했다면 업로드 때와 같은 `GUIDE_STORAGE_ROOT`를 쓴다. 셸 또는 IDE의 환경 변수로 전달하고 비밀값을 명령 기록이나 저장소에 남기지 않는다.
3. `backend`에서 아래 명령을 실행한다. 기본 팀 DB 포트가 다르면 URL도 바꾼다. macOS·Linux에서는 같은 변수들을 `export`하고 `./gradlew --console=plain bootRun`을 실행한다.

```powershell
$env:DB_URL = 'jdbc:mysql://127.0.0.1:3306/career_team_dev?connectionTimeZone=UTC&forceConnectionTimeZoneToSession=true&characterEncoding=UTF-8'
$env:SPRING_PROFILES_ACTIVE = 'team-dev,guide-api'
$env:SERVER_PORT = '18196'
$env:GMS_MODEL = 'gpt-6.1-sol'
$env:AI_MODEL = 'gpt-6.1-sol'
.\gradlew.bat --console=plain bootRun
```

4. 다시 로그인한다. 저장한 지원 건의 최신 `revision`과 **연결한 PDF 중 한 개**의 ID를 사용한다. `POST /api/v1/applications/{id}/guides/from-saved`의 본문은 `{"expectedRevision":1,"documentId":21}`에서 실제 값으로 교체한다. 연결 문서가 하나일 때만 ID를 생략할 수 있다.
5. 응답에서 `verifiedDisclosures`와 `unverifiedDisclosureCount`를 확인한다. 서버는 선택한 접수번호를 해당 기업의 OpenDART 달력과 대조해 확인된 자료만 기업 근거로 사용한다. 입력한 키워드와 최근 이슈는 지원자의 관심사로 다룬다.
6. 생성 요청은 신규·재사용 모두 201이다. 같은 입력의 성공본을 재사용하면 `generation.reused=true`다. `GET /api/v1/guides/{guideId}`로 직접 읽으면 추가 모델 호출이 없다.

### 저장본 조회와 같은 자료로 다시 분석하기

| 하려는 일 | Vue 화면 | API에서 확인할 내용 |
| --- | --- | --- |
| 처음 분석 | **AI가 분석할 PDF**를 고른 뒤 **AI 분석**을 누른다. [분석 중 화면](screens/177-guide-skeleton.jpg)에서 경과 시간과 입력 자료를 확인한다. | 위 4단계의 생성 요청을 사용한다. 새 결과에는 `guideId`가 부여된다. |
| 이력 보기 | 상단 **내 지원 가이드**에서 지원 건과 회차를 선택하고 **저장된 분석 보기**를 누른다. [분석 이력](screens/180-guide-history.jpg)에서 다른 회차로도 이동할 수 있다. | `GET /api/v1/applications/{id}`의 `guides`에서 원하는 ID를 골라 `GET /api/v1/guides/{guideId}`로 읽는다. `applicationInput.postingText`는 그 회차의 공고 본문이다. |
| 지원 내용 변경 | **지원 수정**으로 현재 저장된 직무·공고 본문·공시·문서를 복원한다. 입력을 바꾸고 **수정 저장**을 누른다. | 변경한 지원 버전과 이전 가이드의 `applicationRevision`을 비교한다. 이전 회차를 열어 공고가 원래 본문으로 표시되는지 확인한다. |
| 같은 조건으로 재분석 | 현재 입력과 일치하는 분석에서 **다시 분석 → 크레딧 사용 후 다시 분석**을 누른다. 선택한 PDF와 지원 정보가 GMS로 다시 전달된다. | 생성 본문에 `"forceRegenerate": true`를 추가한다. 성공하면 같은 지원 버전에 새 가이드가 생기며 기존 ID도 조회할 수 있다. |

**문장과 근거 확인**　`writingSuggestions`가 있으면 **자기소개서·이력서 문장 다듬기**에서 추천 문장과 수정 이유를 읽는다. 인용한 쪽의 PDF 원문을 대조하고, **원문 확인됨**이 표시될 때만 제공되는 **문장 복사**를 사용한다. 제안이 없는 기존 저장본도 그대로 조회할 수 있다. [가이드와 인용 확인](44-sol-guide.md)

**동시 실행 주의**　중복 생성 요청은 같은 서버 안에서 합쳐진다. 여러 서버 사이에는 DB를 통한 요청 선점 처리가 없어 동시에 같은 요청을 보내면 크레딧이 중복 사용될 수 있다.

### 선택 실습 · 별도 통합 DB로 실행

macOS·Linux에서 JDK 21, Python 3.9 이상, `mysql`과 `mysqld`가 PATH에 있으면 아래 실행기를 사용할 수 있다. Python의 `fcntl`을 사용하므로 Windows 기본 PowerShell에서는 2절의 팀 실행을 쓴다. `dev/db`를 이미 사용한 작업 폴더와 섞지 않는다. 통합 실행기는 `127.0.0.1:33318/career_integration`에 독립 DB를 준비한다. 팀 실행의 샘플·회원·문서 ID는 이 DB에 복사되지 않는다.

```bash
./gradlew bootJar
./dev/integration-db start
# OpenDART 키를 준비한 경우에만 법인 목록을 한 번 적재한다.
./dev/integration-run java -jar build/libs/enterprise-0.0.1-SNAPSHOT.jar \
  --spring.main.web-application-type=none --company.import-source=dart
./dev/integration-run web
```

이미 받은 법인 목록 ZIP이 있다면 위 적재 옵션을 `--company.import-source=file --company.import-file="/경로/법인목록.zip"`으로 바꾼다. ZIP 안에는 `CORPCODE.xml` 하나가 필요하다. 일반 서버는 18194번 포트다. `Ctrl+C`로 종료한 뒤 GMS 설정을 마쳤다면 `./dev/integration-run guide-api`로 18195번 포트에서 실행한다. 필요한 회원·PDF·지원 건은 같은 통합 DB에서 4절 순서로 준비한다.

저장한 지원 건에 `POST /api/v1/applications/{id}/guides/from-saved`를 호출한다. 본문은 `{"expectedRevision":1,"documentId":21}`에서 실제 최신 버전과 연결된 문서 ID를 넣는다. 문서가 하나면 `documentId`를 생략할 수 있다. 201 응답의 `guideId`로 `GET /api/v1/guides/{guideId}`를 호출하면 AI 재호출 없이 저장본을 읽는다. 실습 후 서버를 종료하고 `./dev/integration-db stop`으로 통합 DB를 정지한다.

기본 단위 테스트는 `.\gradlew.bat unitTest` 또는 `./gradlew unitTest`로 실행한다. MySQL 연동 테스트까지 필요하면 위 통합 DB가 켜진 상태에서 `./dev/integration-db prepare-guide-test`로 전용 테스트 스키마를 준비하고 `./dev/integration-run test`를 실행한다. 테스트에 작업용 DB를 지정하지 않는다.

[기업 데이터 API](../backend/docs/company-data/README.md) · [가이드 요청·응답](../backend/docs/api-spec.md) · [PDF 저장 경로](../backend/docs/integration/pdf-storage.md)

## 6. 막힐 때 확인할 곳

| 증상 | 조치 |
|---|---|
| Gradle 실행 실패 | 현재 폴더가 `backend`인지, `JAVA_HOME`이 JDK 21인지 확인한다. macOS·Linux에서 실행 권한 오류가 나면 `sh ./gradlew --console=plain teamStart`로 실행한다. |
| DB 연결 오류·1045·1044 | MySQL 서비스와 `TEAM_DB_PORT`를 확인한다. 1045는 계정·암호·TCP 허용 여부, 1044는 `career_team_dev` 권한을 점검한다. |
| Workbench에서 서비스의 스키마가 보이지 않음 | `SELECT @@port, DATABASE();`로 접속 포트와 선택한 스키마를 확인한다. `teamStart` 기본값은 3306과 `career_team_dev`다. 별도 시연 환경은 동적으로 정한 포트와 `application_preview`를 사용한다. 실행 중인 백엔드의 접속 대상과 일치하도록 새 연결을 열고 Schemas를 새로 고친다. |
| 기존 객체·초기화 기록·체크섬 오류 | 기존 DB나 마이그레이션 이력을 지우지 않는다. 다른 용도로 만든 DB라면 별도 로컬 MySQL 인스턴스와 `TEAM_DB_PORT`를 사용한다. 적용한 SQL이 바뀌었다면 팀과 버전을 먼저 대조한다. |
| HTTP 포트 충돌·Swagger 연결 실패 | 빈 `TEAM_HTTP_PORT`를 지정한다. 검증 직후 종료됐다면 `TEAM_SMOKE_ONLY`를 해제하고 재실행한다. |
| 로그인 401·연장 실패 | 만료되거나 폐기된 토큰은 다시 로그인해야 한다. `teamStart`는 고정 서명 키를 설정하지 않으면 재시작 시 임시 키가 바뀐다. 비밀번호 변경 후에는 모든 기기에서 다시 로그인한다. |
| 새로고침 후 로그인 해제 | 같은 탭에서 브라우저 저장 허용 여부와 본인 조회 응답을 확인한다. 이전 30분 설정에서 이미 발급된 토큰은 원래 만료 시각을 따른다. |
| 검색 커서 400 | 기존 커서를 지우고 같은 검색 조건으로 처음부터 조회한다. |
| 문서 404·PDF 원본 누락 | 회원과 문서 소유자가 같은지 확인한다. 기본 저장 경로는 `backend/local-data/documents`다. `GUIDE_STORAGE_ROOT`를 바꿨다면 업로드와 가이드 서버가 같은 원본 폴더를 사용해야 한다. |
| 지원 건 수정 또는 분석 409 | 상세를 다시 읽고 변경 내용을 확인한 뒤 최신 `revision`으로 요청한다. |
| 예전 결과에 공고가 보이지 않음 | 해당 분석의 지원 버전과 공고 입력 여부를 확인한다. 공고를 비운 직무 기준 분석에는 본문이 없다. |
| 문장 제안에 원문 대조 필요 표시 | 분석 당시의 PDF와 인용 쪽을 확인한다. 원본을 읽지 못했거나 인용과 해당 쪽의 텍스트가 다르면 복사 버튼이 숨겨진다. |
| `application_preparation_context` 테이블 누락 | 팀 DB라면 최신 `teamStart`로 마이그레이션한다. 직접 관리하는 DB라면 아래 SQL의 적용 순서를 확인한다. |
| 기업 달력 422·503·502 | 422는 법인 고유번호 누락, 503은 키 설정, 502는 외부 조회 실패를 확인한다. 실패와 정상 응답의 빈 목록을 구분한다. |
| 가이드 생성 경로가 안 보임 | 기본 `teamStart`에서는 저장본을 조회할 수 있다. 5절처럼 `team-dev,guide-api`로 실행한 서버의 Swagger에서 생성 경로를 확인한다. |

첫 실행은 [TeamDatabase](../backend/dev/team/TeamDatabase.java)가 `db/001`~`015` 순서의 SQL, `dev/integration-auth-guide.sql`, `db/b-google-identity.sql`, `db/c-application-revisions.sql`, [db/c-application-context.sql](../backend/db/c-application-context.sql), `dev/team/sample.sql`을 적용한다. 재실행할 때 `team_dev_migrations`의 완료 기록과 체크섬을 확인하므로 기존 데이터는 유지된다. 이 DB에 `db/schema.sql`을 별도로 실행하지 않는다.

직접 관리하는 공시 DB에서는 이미 적용한 번호를 확인한 뒤 누락된 SQL만 번호순으로 실행한다. [010 자동 비교](../backend/db/010-disclosure-changes.sql) → [011 일별 목록](../backend/db/011-disclosure-days.sql) → [012 AI 감지](../backend/db/012-disclosure-deep-comparisons.sql) → [013 공시 분석](../backend/db/013-disclosure-briefs.sql) → [014 실행 이력](../backend/db/014-disclosure-batch.sql) → [015 기업 대기열](../backend/db/015-disclosure-company-queue.sql) 순서다. [현재 ERD](63-erd.md)에서 관리표 제외 테이블 34개와 외래 키 33개를 확인할 수 있다.

정기 수집은 기본 비활성이다. 기존 환경 변수와 서버 프로필을 유지한 채 수집 담당 백엔드에만 `--disclosure.batch.enabled=true`를 전달한다. [예약 시각과 중단 후 복구 확인](70-disclosure-batch.md)을 참고한다.

팀 실행기와 별도로 관리하는 기존 DB는 `c-application-revisions.sql` 적용을 확인한 뒤 `application_preparation_context`가 없으면 `c-application-context.sql`을 한 번 적용한다. 이전 지원 건에 참고 자료 행이 없으면 빈 목록으로 복원한다. 암호·키·토큰·PDF와 로컬 설정 파일은 저장소나 화면 캡처에 넣지 않는다.
