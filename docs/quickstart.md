# 로컬에서 기업 검색부터 지원 건 저장까지

`master`의 백엔드를 실행해 **팀연습전자 검색 → 상세 → 공시 XML → 검색 이어보기**를 확인한다. 여기까지는 회원가입과 외부 API 키가 필요 없다. 이어서 테스트 회원으로 PDF를 올리고 지원 건을 저장할 수 있다. 실제 공시와 AI 가이드 생성은 별도 설정이 필요하다.

기존 `feat/team-quickstart`의 샘플과 `feat/company-search-cursor`의 검색 이어보기를 모두 사용할 수 있다. 이 저장소에서는 루트의 `dev/start`·`dev/start.ps1` 대신 **`backend`에서 Gradle의 `teamStart`**를 실행한다. 이전 통합 기록에서 SQL로 만들던 지원 건과 문서 연결도 이제 API로 처리한다.

## 1. 처음 받기

- Git, **JDK 21**, 실행 중인 **로컬 MySQL 8.0**을 준비한다. `java -version`과 `javac -version`에서 21을 확인한다. 첫 실행에는 Gradle Wrapper와 의존성을 받기 위한 인터넷 연결이 필요하다. 별도 Gradle 설치와 Docker는 필요 없다.
- MySQL 기본 접속은 `127.0.0.1:3306`, 기본 계정은 `root`다. 전용 계정을 쓰려면 이 주소로 TCP 접속할 수 있고 `career_team_dev` 스키마 생성, 테이블·인덱스·외래 키 구성, 조회 및 쓰기 권한이 있어야 한다. 운영 DB와 공용 DB에는 연결하지 않는다.

```sh
git clone --branch master --single-branch https://github.com/jaeyoon3/final_project.git
cd final_project/backend
```

이미 `master`에 있다면 저장소 루트에서 `git pull --ff-only origin master` 후 `cd backend`로 이동한다. 아래 명령은 모두 `backend` 기준이다.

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

실행기가 `team-dev` 프로필로 서버를 띄우고 검색·상세·XML·Swagger를 직접 호출한다. **검증 통과**가 보이면 터미널을 열어 둔다. 종료는 `Ctrl+C`다. `teamStart`는 `.env`를 자동으로 읽지 않는다. SQL을 수동으로 실행할 필요도 없다.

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
2. `POST /api/auth/login`에 같은 `email`과 `password`를 보내 `accessToken`을 받는다. `GET /api/users/me`로 인증을 확인한다. 토큰은 30분간 유효하다.
3. `POST /api/documents`에 `multipart/form-data`의 **file** 필드로 열 수 있는 10MB 이하 PDF를 전송한다. 201 응답의 `documentId`를 기록한다. `GET /api/documents`로 본인 문서 목록도 확인할 수 있다.
4. `POST /api/v1/applications`에 아래 JSON을 보낸다. **10과 21은 각각 3절의 기업 ID와 방금 받은 문서 ID로 교체한다.** 본인 문서 1~3개를 연결한다. 공고 본문은 생략 가능하며 URL만 넣으면 400이다.

```json
{
  "companyId": 10,
  "roleName": "백엔드 개발자",
  "postingText": "외부 API 연동 경험 우대",
  "documentIds": [21]
}
```

201 응답에서 `applicationId`, `revision`을 확인한다. `GET /api/v1/applications/{id}`로 다시 읽고, 첫 버전이 1이라면 같은 경로에 `PATCH`로 `{"expectedRevision":1,"postingText":null}`을 보내 공고를 지워 본다. 최신 버전과 다르면 409다. [지원 기록과 버전 관리](../backend/docs/application-api.md)

## 5. 실제 데이터와 AI가 필요한 경우

**기본 샘플은 가상 기업 1곳과 저장 XML 1건**이다. `teamStart`는 외부 법인 목록을 자동 적재하지 않는다. 외부 키만 설정해도 검색 DB에 실기업이 추가되지는 않는다. 실제 법인은 8자리 DART 고유번호로 확인하고 상세 요청에는 검색 결과의 내부 `companyId`를 사용한다.

| 사용 목적 | 필요한 준비와 확인 |
|---|---|
| 전체 시장 공시 | 서버 환경에 `OPENDART_API_KEY`를 지정하고 재시작한다. `GET /api/v1/disclosures/activity?days=7`로 최근 7일을 조회한다. `days`는 최대 28이고 `end=YYYY-MM-DD`로 최근 365일 안에서 종료일을 바꾼다. `GET /api/v1/disclosures/day?date=YYYY-MM-DD&page=1`로 하루 목록을 연다. 최근 28일의 미리보기는 `GET /api/v1/disclosures/market?excludeEquity=true`로 조회한다. 법인 목록 적재는 필요 없다. |
| 기업별 공시 | 별도 DB에 법인 목록을 적재한다. `GET /api/v1/companies/{id}/disclosures/calendar?year=YYYY&excludeEquity=true`에서 한국 기준 올해 또는 직전 두 해를 선택한다. 저장된 상세 공시와 외부 달력은 서로 다른 자료다. |
| 공시 해석 | [009 테이블](../backend/db/009-disclosure-interpretations.sql)과 백엔드 GMS 설정이 필요하다. [공개 조회와 로그인 생성](shared-interpretation.md)은 같은 접수번호·근거의 결과를 재사용한다. |
| 기업 비교·분석 | 실제 법인의 `POST /api/v1/companies/{id}/select`는 공시를 수집·비교한다. 기업 분석 모델은 `AI_MODEL`, 인증은 `GMS_API_KEY` 또는 `AI_API_KEY`를 사용한다. 금융위 개황 연동에는 `FSC_API_KEY`가 별도로 필요하다. |
| Google 로그인 | 웹 클라이언트의 `GOOGLE_CLIENT_ID`를 설정하고 허용할 프론트 출처를 등록한다. 기존 회원이 비밀번호로 본인 확인 후 Google 계정을 연결한다. 미설정 시 이메일 로그인을 사용한다. |
| 가이드 생성 | `guide-api` 프로필이 `gms`와 `mysql`을 활성화한다. 서버에 `GMS_API_KEY`, 필요 시 `GMS_MODEL`을 설정한다. PDF 원본과 입력이 외부 서비스에 전달되고 비용이 발생할 수 있다. |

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
| 기존 객체·초기화 기록·체크섬 오류 | 기존 DB나 마이그레이션 이력을 지우지 않는다. 다른 용도로 만든 DB라면 별도 로컬 MySQL 인스턴스와 `TEAM_DB_PORT`를 사용한다. 적용한 SQL이 바뀌었다면 팀과 버전을 먼저 대조한다. |
| HTTP 포트 충돌·Swagger 연결 실패 | 빈 `TEAM_HTTP_PORT`를 지정한다. 검증 직후 종료됐다면 `TEAM_SMOKE_ONLY`를 해제하고 재실행한다. |
| 로그인 401·커서 400 | 기본 팀 실행은 재시작 때 서명 키를 새로 만든다. 다시 로그인하고 검색은 커서 없이 시작한다. |
| 문서 404·PDF 원본 누락 | 회원과 문서 소유자가 같은지 확인한다. 기본 저장 경로는 `backend/local-data/documents`다. `GUIDE_STORAGE_ROOT`를 바꿨다면 업로드와 가이드 서버가 같은 원본 폴더를 사용해야 한다. |
| 기업 달력 422·503·502 | 422는 법인 고유번호 누락, 503은 키 설정, 502는 외부 조회 실패를 확인한다. 실패와 정상 응답의 빈 목록을 구분한다. |
| 가이드 생성 경로가 안 보임 | `team-dev`에서는 저장본 조회가 가능하다. 새 가이드 생성은 `guide-api`로 실행한 서버의 Swagger에서 확인한다. |

첫 실행은 [TeamDatabase](../backend/dev/team/TeamDatabase.java)가 `db/001`~`009` 순서의 SQL, `dev/integration-auth-guide.sql`, `db/b-google-identity.sql`, `db/c-application-revisions.sql`, `dev/team/sample.sql`을 적용한다. 재실행할 때 `team_dev_migrations`의 완료 기록과 체크섬을 확인하므로 기존 데이터는 유지된다. 이 DB에 `db/schema.sql`을 별도로 실행하지 않는다. 암호·키·토큰·PDF와 로컬 설정 파일은 저장소나 화면 캡처에 넣지 않는다.
