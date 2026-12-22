# 통합 전 실행·성능·회귀 검증 기록

> **이전 브랜치의 기록입니다.** 지금 서버를 실행하려면 [master 실행 안내](quickstart.md)를, 최신 수치는 [214건 결과](test-results.md)를 확인하세요. 아래의 브랜치 전환, 루트 실행기, SQL로 지원 건 준비, 테스트 150건과 154건은 당시 기준입니다. 통합 후에는 `backend`에서 `teamStart`를 실행하고 [지원 건 API](../backend/docs/application-api.md)로 문서를 연결합니다.

[팀 QuickStart 원문](https://github.com/jaeyoon3/final_project/blob/0c6389b59810b558d97813407cf02eaffb9ec786/README.md)과 [검색 이어보기 원문](https://github.com/jaeyoon3/final_project/blob/0f9124c88980700c2797625fcdc132028db8d25a/README.md)을 대조했습니다. 공통 본문과 검색 기능을 함께 담은 두 번째 문서를 보존했고, 저장소 내부 링크는 이 문서 위치에 맞췄습니다. 첫 문서의 기존 150건은 단위 69건과 통합 81건입니다.

[첫 실행](#quickstart) · [성능 실험](#기업-검색-성능-측정) · [PDF 저장](#pdf-저장-경로-통합-검증) · [GMS 생성·재조회](#서비스-전체-흐름) · [개별 테스트](#자동-테스트-150건) · [기업 회귀 검증](#기업-데이터-회귀-테스트)

---

# 취업지원 플랫폼 · 기업 검색 이어보기

지원자가 올린 포트폴리오 PDF와 지원 기업의 공시를 바탕으로 추천 경험과 면접 질문을 만든다. 이 브랜치에서는 **B의 로그인·문서 업로드 → A의 기업 검색·공시 비교 → D의 가이드 생성·저장·조회**를 한 서버에서 검증했다. C의 지원 건 생성과 문서 연결은 테스트 SQL로 준비했다.

## 이 브랜치에서 확인할 변경

기업 검색에서 첫 화면을 읽은 뒤 앞쪽에 새 법인이 들어오면, 페이지 번호로 불러온 두 번째 화면에 방금 본 법인이 다시 나타났다. 새 API `GET /api/v1/companies/scroll`은 마지막으로 보여 준 기업명과 ID에서 이어 읽는다. 같은 이름의 법인도 순서대로 볼 수 있다.

| 팀원이 확인할 것 | 검증 결과와 자료 |
| --- | --- |
| 같은 조건에서 무엇이 달라졌나 | ID 71을 본 뒤 앞에 ID 74를 추가했다. 기존 ‘다음’은 다시 71을 반환했고 이어보기는 72, 73을 차례로 반환했다. [Swagger 전후 캡처 8장과 실행법](../backend/docs/integration/company-search-cursor.md#수정-전후-swagger-비교) |
| 사용자에게 언제 빨라졌나 | 120,258개 법인에서 ‘삼성전자’ 첫 페이지의 단일 요청 p95는 181.63 → 46.52ms, 재측정은 209.39 → 46.32ms였다. ‘전’의 첫 화면은 동시 작업자 4명 재측정에서 51.98 → 66.94ms로 늘었다. [조건별 그래프·원시 표본·깊은 페이지 비용](../backend/docs/integration/company-scroll-performance.md) |
| 어떤 코드를 보고 화면에 붙이나 | 연속 스크롤에는 `hasNext`와 `nextCursor`를 사용한다. 전체 건수 표시와 페이지 번호 이동에는 기존 API를 사용한다. [담당 코드·검증 기록](../backend/docs/integration/company-search-cursor.md#코드와-검증-기록) · [OpenAPI 명세](../backend/docs/company-data/companies.openapi.yaml) |

기준은 `feat/team-quickstart`의 `a66f5df`다. 기업 검색 기능과 재현 자료는 `b685eca`에 들어 있다. [기준 커밋](https://github.com/jaeyoon3/final_project/commit/a66f5df42f3e2c838f011485dea9b8ff4235edc7) · [브랜치 변경 전체](https://github.com/jaeyoon3/final_project/compare/a66f5df42f3e2c838f011485dea9b8ff4235edc7...feat/company-search-cursor)

## QuickStart

**목표**　내 컴퓨터의 Swagger에서 연습 기업을 검색하고 저장된 공시 XML을 열어 본다. 샘플에는 OpenDART·금융위·GMS 키가 필요 없다. Git, JDK 21, 실행 중인 로컬 MySQL을 준비한다. 첫 실행 때 Gradle Wrapper가 인터넷에서 빌드 도구와 의존성을 받는다.

### 팀원용 첫 실행

처음 받는 팀원은 다음 두 줄로 검색 기능 브랜치를 받는다.

```sh
git clone --branch feat/company-search-cursor https://github.com/jaeyoon3/final_project.git
cd final_project
```

이미 다른 브랜치를 받아 둔 팀원은 기존 저장소 루트에서 다음 명령을 실행한다.

```sh
git fetch origin refs/heads/feat/company-search-cursor:refs/remotes/origin/feat/company-search-cursor
git switch feat/company-search-cursor
git pull --ff-only origin feat/company-search-cursor
```

| 터미널 | 저장소 루트에서 실행 |
| --- | --- |
| macOS 터미널 | `./dev/start` |
| Windows PowerShell | `.\dev\start.ps1` |

터미널에 로컬 MySQL 비밀번호를 입력한다. 입력한 글자는 화면에 표시되지 않는다. 기본 계정은 `root`이며, `career_team_dev`를 생성하고 테이블을 구성하고 읽고 쓸 권한이 있는 계정도 사용할 수 있다. Docker 없이 이 전용 DB에 연습 기업과 공시를 준비한다.

1. 터미널에 **검증 통과**가 뜨면 [로컬 Swagger](http://127.0.0.1:18196/swagger-ui/index.html)를 연다.
2. `GET /api/v1/companies`에서 **Try it out**을 누르고 `keyword`에 **팀연습전자**를 넣어 **Execute**한다. 응답의 `items`에서 기업명과 `companyId`를 확인한다.
3. 이 ID로 `GET /api/v1/companies/{companyId}`를 실행한다. `disclosures`에 접수번호 `TEAM-DEMO-0001`이 보이면 터미널의 **공시 원문** 링크를 연다. 브라우저에 표시된 XML에서 `팀연습전자`를 찾으면 완료다.
4. `GET /api/v1/companies/scroll`에서 같은 검색어와 `size=1`을 입력하고 `cursor`를 비워 둔다. 기본 샘플은 법인 한 곳이므로 `items`에 한 곳, `hasNext=false`, `nextCursor=null`이 보인다. 세 법인을 차례로 읽고 중복 여부를 확인하려면 [임시 DB 재현 절차](../backend/docs/integration/company-search-cursor.md#다시-실행하기)를 따른다.
5. 서버는 `Ctrl+C`로 종료한다. 다음 실행에서도 추가한 데이터와 샘플 ID가 유지된다. 기본 설정에서는 재시작 후 다시 로그인해야 한다.

<details>
<summary>실행이 막힐 때 · 연결 설정과 오류별 확인 방법</summary>

| 현상 | 확인할 곳 |
| --- | --- |
| MySQL에 연결할 수 없음 | MySQL 서버가 실행 중인지 확인한다. 기본 주소는 `127.0.0.1:3306`이다. 다른 포트라면 `TEAM_DB_PORT`를 지정한다. |
| MySQL 오류 1045 또는 1044 | 1045는 입력한 계정·비밀번호와 TCP 접속 허용 여부를, 1044는 `career_team_dev`에 대한 계정 권한을 확인한다. 계정명은 `TEAM_DB_USER`로 설정한다. |
| HTTP 포트를 열 수 없음 | `TEAM_HTTP_PORT`를 빈 포트로 바꾼 뒤 다시 실행한다. 터미널이 출력하는 Swagger 링크에는 새 포트가 반영된다. |
| 실행기는 통과했는데 Swagger가 열리지 않음 | 일반 실행 터미널이 열려 있는지, `TEAM_SMOKE_ONLY`가 설정돼 있는지 확인한다. `true`면 자체 검증 직후 서버가 종료된다. |
| 기존 DB 객체가 있어 초기화 중단 | 같은 이름의 스키마에 도구가 만들지 않은 테이블이 있는지 확인한다. 기존 자료가 필요하다면 별도 로컬 MySQL 인스턴스를 준비하고 `TEAM_DB_PORT`로 선택한다. |

설정 예시로 macOS는 `export TEAM_HTTP_PORT=18197`, PowerShell은 `$env:TEAM_HTTP_PORT='18197'`을 실행한 뒤 평소 실행 명령을 다시 사용한다. 비대화형 검증에서 비밀번호가 필요한 경우 `TEAM_DB_PASSWORD`를 비공개 실행 환경으로 전달한다.

</details>

실제 GMS와 PDF로 지원 가이드를 만들 때는 [가이드 생성·재조회](#서비스-전체-흐름)를 따른다. [가이드 사용 요약](../backend/docs/integration/guide-http-summary.md) · [요청·응답과 DB 대조](../backend/docs/integration/guide-http.md) · [기업 데이터 API 명세](../backend/docs/company-data/companies.openapi.yaml)

### 첫 실행과 재실행 검증

| 환경 | 확인한 결과 |
| --- | --- |
| macOS · MySQL 9.7.4 | 공백이 있는 새 체크아웃에서 전용 계정으로 두 번 실행했다. 공시 1건의 ID와 원문 SHA-256이 같았고 중간에 추가한 기업도 남았다. 일반 모드에서는 Swagger와 XML을 각각 두 번 열고, Ctrl+C 후 서버 종료와 포트 해제를 확인했다. |
| Windows Server 2025 · GitHub Actions | 빈 네이티브 MySQL에서 PowerShell 7로 첫 실행, 기본 Windows PowerShell 5.1로 재실행했다. 두 셸에서 검색·상세·공시 XML·Swagger 조회와 한글 성공 문구를 확인했다. 중간에 추가한 기업과 샘플 공시 ID도 유지됐다. [Windows 실행 로그](https://github.com/jaeyoon3/final_project/actions/runs/49236118276) |
| 검색 기능 브랜치 · macOS | 통합 전용 MySQL을 사용하는 Gradle 테스트 154건 통과, 실패·오류·건너뜀 0건. 위 Windows 로그는 QuickStart 실행기를 검증한 기록이다. |

아래는 macOS의 임시 포트에서 Swagger로 연습 기업 상세를 조회한 화면이다. 응답 코드 200과 저장된 공시의 `rceptNo`, `originalUrl`을 확인할 수 있다.

![연습 기업 상세 조회와 공시 원문 주소](../backend/docs/integration/test-captures/team-quickstart-swagger.png)

## 기업 검색 성능 측정

검색 화면이 **다음 결과**를 보여 줄 때는 `GET /api/v1/companies/scroll`을 사용한다. 첫 요청에는 검색 조건과 `size`를 보내고, 다음 요청에는 같은 조건과 응답의 `nextCursor`를 보낸다. `hasNext=false`이면 마지막이다. 검색 조건을 바꾸면 기존 커서를 버린다. **전체 건수**나 **페이지 번호로 바로 이동**하는 화면에서는 `GET /api/v1/companies?page=…`를 사용한다. [이어보기 사용법과 수정 전후 Swagger 캡처](../backend/docs/integration/company-search-cursor.md)

같은 법인 120,258곳에서 현재 API와 후보 API에 검색 조건 8가지를 보냈다. 두 차례 실험의 **본측정 2,560건에서 오류와 응답 차이 0건**이었다. ‘삼성전자’ 단일 요청의 p95는 179.22 → 84.92ms, 새 JVM에서 반복했을 때 181.90 → 88.88ms였다. 공시 필터를 켠 검색에서는 두 번 모두 후보의 p95가 늘어 제품 검색은 기존 매퍼를 유지한다. 별도 실험에서는 **검색 도중 앞쪽에 법인 하나가 추가되면 두 API 모두 다음 페이지에 직전 기업이 다시 나오는 문제**를 재현했다.

[8개 조건의 응답시간·검색 정확성·UX 검토](../backend/docs/integration/company-search-http-comparison.md) · [측정 재현 방법](../backend/tests/performance/README.md) · [초기 SQL 실험](../backend/docs/integration/company-search-benchmark.md)

## 통합 검증 결과

| 검증 범위 | 결과 | 아래에서 확인할 내용 |
| --- | --- | --- |
| 기본·지정 PDF 저장 경로 | 두 경로에서 새로 업로드·생성·재조회 통과 | [캡처·코드 변경·사용 방법](#pdf-저장-경로-통합-검증) |
| Spring Boot 자동 테스트 | **154/154** 통과 · 기존 150건과 이어보기 4건 | [기존 150건의 개별 목록](#자동-테스트-150건) · [추가 4건과 재검증](../backend/docs/integration/company-search-cursor.md#코드와-검증-기록) |
| 기업 데이터 회귀 테스트 | 독립 MySQL에서 시나리오 **6/6** 통과 | [공시 정정·기업 식별·재무·분석·장애 복구](#기업-데이터-회귀-테스트) |
| 서비스 전체 흐름 | 실제 GMS로 생성한 결과와 MySQL 재조회 일치 | [가이드 생성·조회 및 내부 실행 검증](#서비스-전체-흐름) |

## PDF 저장 경로 통합 검증

삼성전자 공시와 새로 업로드한 포트폴리오 PDF로 실제 GMS 가이드를 생성했다. 기본 폴더와 직접 지정한 폴더에서 각각 서버를 실행해 **업로드한 원본 → 가이드 생성 → 저장 결과 두 번 조회**를 확인했다.

| PDF 저장 폴더 (backend 기준) | 문서 ID | 가이드 ID | 업로드 → 생성 → 조회 2회 |
| --- | ---: | ---: | --- |
| 기본 `local-data/documents` | 7 | `3628257280939197` | 201 → 201 → 200 · 200 |
| 직접 지정 `.local/verification/custom-pdf-store` | 8 | `391684172554637` | 201 → 201 → 200 · 200 |

![기본 폴더의 PDF 업로드, 가이드 생성·재조회 결과](../backend/docs/integration/test-captures/pdf-storage-default.png)

![지정 폴더의 PDF 업로드, 가이드 생성·재조회 결과](../backend/docs/integration/test-captures/pdf-storage-custom.png)

**통과 결과** · 두 실행 모두 원본 PDF 해시가 가이드에 기록된 값과 일치했다. 생성·재조회 응답과 MySQL 저장값을 대조했고, 각 파일은 지정된 보관함 한 곳에서만 발견됐다. 변경 후 기존 Gradle 테스트도 150/150건 통과했다. [검증값과 해시](../backend/docs/integration/pdf-storage-evidence.json)

**코드 변경** · B의 저장 경로 변경을 병합하고, 통합 실행기에서 이전 폴더를 강제로 지정하던 코드를 제거했다. 업로드와 가이드가 같은 Spring 설정을 사용한다. [변경 전후와 통합 과정](../backend/docs/integration/pdf-storage.md#코드-변경과-통합)

![저장 경로 설정과 통합 실행기 변경 코드](../backend/docs/integration/test-captures/pdf-storage-diff.png)

**사용 방법** · 기본 실행은 `./dev/integration-run guide-api`이고, 다른 폴더를 쓸 때는 서버를 시작하기 전에 `GUIDE_STORAGE_ROOT`를 지정한다. [두 경로를 재현하는 명령](../backend/docs/integration/pdf-storage.md#팀원이-다시-실행하는-방법)

## 전체 테스트 실행

기준 환경은 JDK 21, 로컬 MySQL 서버·클라이언트, Python 3.9 이상이다. Gradle Wrapper는 저장소에 포함되어 있다. 저장소 루트에서 아래 명령을 실행하면 테스트 전용 MySQL이 준비되고 이 브랜치의 자동 테스트 154건이 실행된다. 이 과정에서 외부 모델 사용료는 발생하지 않는다.

```sh
cd backend
./dev/integration-db start
./dev/integration-db prepare-guide-test
./dev/integration-run test
```

이후 문서의 명령은 `backend` 디렉터리를 기준으로 한다. 단위 테스트는 `./gradlew unitTest`, 실제 MySQL을 포함한 통합 테스트는 `./dev/integration-run integrationTest`로 따로 실행할 수 있다. 전체 실행 결과는 `build/reports/tests/test/index.html`에서 확인한다.

## 서비스 전체 흐름

### 지원 건에서 가이드 생성

로그인한 회원이 올린 원본 PDF와 선택한 기업의 현재 공시 요약·직전 공시 대비 변경 사항을 사용한다. 아래 화면은 삼성전자 공시 두 건과 합성 포트폴리오 PDF 1쪽으로 실행한 HTTP 응답에서 발췌했다.

![가이드 생성 요청의 201 응답과 추천 경험·면접 질문 발췌](../backend/docs/integration/guide-http-create.png)

**통과** · 실제 `gpt-6-luna` 호출로 `201 Created`를 받았다. 반환된 가이드 `8990932505818914`에는 기업 이슈 1개, 추천 경험 1개, 면접 질문 3개와 공시·PDF 근거가 담겼다.

**사용 방법** · 서버 환경에 `GMS_KEY`를 설정하거나 로컬 `.env.local`에 `GMS_API_KEY`를 넣고 기동한다.

```sh
./gradlew bootJar
./dev/integration-run guide-api
```

[로컬 Swagger](http://127.0.0.1:18195/swagger-ui/index.html)에서 로그인 후 **Authorize → memberJwt**에 `accessToken`을 입력한다. **지원 가이드**의 `POST /api/v1/applications/{application_id}/guides`에 본인 지원 건·문서 ID를 넣고 실행한 뒤 `guideId`를 보관한다. [생성 요청 JSON 예시](../backend/docs/examples/guide-api-request.json)

### 생성한 가이드 다시 열기

생성한 회원이 가이드 ID로 다시 요청하면 저장 당시의 질문과 인용 근거를 읽는다.

![같은 가이드의 연속 조회 결과와 DB·회원 권한 대조](../backend/docs/integration/guide-http-read.png)

**통과** · 같은 ID로 두 번 조회해 모두 `200 OK`를 받았다. 생성 응답과 두 조회 응답의 JSON이 같았고, 지원 건에 저장된 가이드는 1행이었다. 미로그인 조회는 `401`, 다른 회원의 조회는 `404`였다.

**사용 방법** · 생성한 회원의 토큰으로 `GET /api/v1/guides/{guide_id}`를 호출한다. 처음 받은 저장소에서 전체 흐름을 따라가려면 서버를 켜 둔 채 다른 터미널의 `backend`에서 다음 명령을 실행한다. `--fixture`는 가상 공시를 준비하며, 이 HTTP 시나리오는 실제 GMS를 1회 호출한다. 로컬에 삼성전자 표본이 있으면 `--fixture`를 생략한다.

```sh
python3 tests/integration_abd_http.py --port 18195 --fixture
```

### 서버 내부에서 PDF와 공시를 가이드로 전달

HTTP API 연결에 앞서 B의 파일 보관함, A의 공시 비교, D의 생성 작업(`GuideDemoRunner`)을 잇는 경로도 검증했다.

![삼성전자 공시와 업로드 PDF로 생성한 CLI 가이드의 저장·재조회 기록](../backend/docs/integration/journey.png)

**통과** · 이 실행에서는 실제 모델이 생성한 가이드 `7304309302730791`의 PDF 해시와 DB 저장 JSON을 대조했다. PDF 1쪽, 공시 요약, 변경 요약이 근거로 연결됐고 추천 경험 1개와 질문 2개가 저장됐다. [CLI 실행 결과](../backend/docs/integration/guide-evidence.json)

**사용 방법** · `./dev/integration-run web`으로 18194 서버를 띄운 뒤 다른 터미널에서 아래 명령을 실행한다. 이 명령은 합성 회원·PDF·공시와 로컬 모의 모델을 사용하므로 외부 키 없이 실행할 수 있다.

```sh
python3 tests/integration_abd.py --fixture
```

## 자동 테스트 150건

2026년 12월 14일 `integration/abd@1b16d8c`에서 실행한 Gradle 결과다. 각 기능의 캡처 아래에서 **개별 테스트 목록**을 펼치면 매개변수가 다른 실행까지 확인할 수 있다.

### 회원 계정·비밀번호 복구·PDF 등록

재설정 메일과 링크, 회원 상태에 따른 인증 해제, 본인 PDF 업로드와 다른 회원의 조회 제한을 확인한다.

![회원 계정·비밀번호 복구·PDF 등록 Gradle 실행 결과 캡처](../backend/docs/integration/test-captures/member-document.png)

**통과 결과**　7/7개 통과 (통합 7개).

**사용·재실행 방법**　로그인 후 PDF를 `POST /api/documents`로 등록하고 본인 토큰으로 문서를 조회한다.

```sh
./gradlew integrationTest --tests '*PasswordResetApiTest' --tests '*DocumentApiTest'
```

<details>
<summary>개별 테스트 7개와 결과 보기</summary>

**[PasswordResetApiTest](../backend/src/test/java/com/ssafy/enterprise/auth/PasswordResetApiTest.java)** · 5개

| 번호 | 확인한 조건과 테스트 이름 | 결과 |
| ---: | --- | :---: |
| 001 | 계정별 비밀번호 재설정 메일 발송 횟수 제한<br><code>limitsMailPerAccount()</code> | 통과 |
| 002 | 새 비밀번호 형식 오류 후 같은 링크로 다시 제출<br><code>invalidPasswordDoesNotConsumeTheLink()</code> | 통과 |
| 003 | 잘못된 링크·만료된 링크·비활성 계정의 재설정 차단<br><code>rejectsInvalidExpiredAndDeactivatedLinksWithoutChangingPassword()</code> | 통과 |
| 004 | 비밀번호 한 번 변경 후 해당 회원의 기존 세션만 해제<br><code>changesPasswordOnceAndRevokesEverySessionForOnlyThisMember()</code> | 통과 |
| 005 | 같은 링크로 동시 제출해도 한 번만 변경<br><code>concurrentSubmissionsCanOnlyChangePasswordOnce()</code> | 통과 |

**[DocumentApiTest](../backend/src/test/java/com/ssafy/enterprise/document/DocumentApiTest.java)** · 2개

| 번호 | 확인한 조건과 테스트 이름 | 결과 |
| ---: | --- | :---: |
| 006 | 회원정보 수정·개별 로그아웃·비활성화 후 인증 해제<br><code>updatesProfileRevokesOneTokenAndBlocksAllAccessAfterDeactivation()</code> | 통과 |
| 007 | 본인의 PDF 업로드·조회 성공 및 다른 회원의 접근 제한<br><code>savesRealUploadForAuthenticatedOwnerAndHidesItFromOtherAccount()</code> | 통과 |

</details>

### OpenDART 공시 XML 처리

공시 원본 보존, 사업 근거 선별, 자료 없음 응답을 실제 네트워크 호출 없이 확인한다.

![OpenDART 공시 XML 처리 Gradle 실행 결과 캡처](../backend/docs/integration/test-captures/company-disclosure.png)

**통과 결과**　3/3개 통과 (단위 3개).

**사용·재실행 방법**　원본 XML에서 사업 문단을 재구성하는 검사는 로컬 DB·인증 키 없이 실행할 수 있다.

```sh
./gradlew unitTest --tests '*DartReportXmlTests'
```

<details>
<summary>개별 테스트 3개와 결과 보기</summary>

**[DartReportXmlTests](../backend/src/test/java/com/ssafy/enterprise/company/DartReportXmlTests.java)** · 3개

| 번호 | 확인한 조건과 테스트 이름 | 결과 |
| ---: | --- | :---: |
| 008 | 공시 원본 바이트 보존 및 저장 XML에서 사업 근거만 재추출<br><code>preservesOriginalReportAndRebuildsOnlyBusinessEvidenceFromStoredXml()</code> | 통과 |
| 009 | 감사 항목에만 본문이 있는 보고서 제외<br><code>rejectsAReportWhenOnlyTheAuditSectionHasText()</code> | 통과 |
| 010 | 조회된 공시가 없을 때 OpenDART 상태 코드 013 구분<br><code>reportsDartStatusWhenTheDocumentEndpointReturnsNoFiling()</code> | 통과 |

</details>

### Spring Boot 기동·실행 설정·GMS 연결

웹/CLI 실행 모드와 Spring AI의 Responses 요청·응답을 확인한다. 연결 테스트는 로컬 HTTP 모의 공급자를 사용한다.

![Spring Boot 기동·실행 설정·GMS 연결 Gradle 실행 결과 캡처](../backend/docs/integration/test-captures/guide-runtime.png)

**통과 결과**　5/5개 통과 (통합 5개).

**사용·재실행 방법**　가이드 HTTP 모드는 `./dev/integration-run guide-api`로 기동한다. 아래 명령은 실제 GMS 키 없이 설정과 모의 연결을 검증한다.

```sh
./gradlew integrationTest --tests '*EnterpriseApplicationTests' --tests '*GuideDemoConfigurationTests' --tests '*GmsConnectionServiceTests'
```

<details>
<summary>개별 테스트 5개와 결과 보기</summary>

**[EnterpriseApplicationTests](../backend/src/test/java/com/ssafy/enterprise/EnterpriseApplicationTests.java)** · 1개

| 번호 | 확인한 조건과 테스트 이름 | 결과 |
| ---: | --- | :---: |
| 011 | Spring 애플리케이션 컨텍스트 기동<br><code>contextLoads()</code> | 통과 |

**[GuideDemoConfigurationTests](../backend/src/test/java/com/ssafy/enterprise/guide/ai/GuideDemoConfigurationTests.java)** · 2개

| 번호 | 확인한 조건과 테스트 이름 | 결과 |
| ---: | --- | :---: |
| 012 | HTTP 프로필은 웹 서버와 DB 저장을 활성화하고 CLI 실행기는 제외<br><code>httpProfileKeepsWebServerRunningAndEnablesPersistenceWithoutCliRunner()</code> | 통과 |
| 013 | PDF 데모 프로필에서 GMS가 활성화돼도 전용 응답 대기 시간 유지<br><code>pdfDemoKeepsItsOwnTimeoutWhenGmsProfileIsIncluded()</code> | 통과 |

**[GmsConnectionServiceTests](../backend/src/test/java/com/ssafy/enterprise/guide/ai/GmsConnectionServiceTests.java)** · 2개

| 번호 | 확인한 조건과 테스트 이름 | 결과 |
| ---: | --- | :---: |
| 014 | Spring AI를 통해 Responses 요청을 보내고 텍스트 응답 수신<br><code>sendsResponsesRequestThroughSpringAiAndReadsText()</code> | 통과 |
| 015 | 연결 실패 시 공급자에 자동 재요청하지 않음<br><code>doesNotAutomaticallyRetryFailedConnectionCheck()</code> | 통과 |

</details>

### 지원 건과 PDF 연결·원본 검사

같은 회원이 지원 건에 연결한 원본을 여는지, PDF 구조와 선택한 쪽이 유효한지 검사한다.

![지원 건과 PDF 연결·원본 검사 Gradle 실행 결과 캡처](../backend/docs/integration/test-captures/guide-pdf.png)

**통과 결과**　9/9개 통과 (단위 5개 · 통합 4개).

**사용·재실행 방법**　요청의 `user_document`에는 등록한 `document_id`와 `file_ref: "F1"`을 넣는다. 특정 쪽으로 제한하려면 `page`를 추가한다.

```sh
./gradlew unitTest --tests '*LocalPdfLoaderTests'
./gradlew integrationTest --tests '*LinkedGuideDocumentTests'
```

<details>
<summary>개별 테스트 9개와 결과 보기</summary>

**[LinkedGuideDocumentTests](../backend/src/test/java/com/ssafy/enterprise/guide/ai/LinkedGuideDocumentTests.java)** · 4개

| 번호 | 확인한 조건과 테스트 이름 | 결과 |
| ---: | --- | :---: |
| 016 | 지원 건·문서 ID로 저장 바이트와 원래 표시 파일명 복구<br><code>readsStoredBytesAndOriginalDisplayNameUsingOnlyIds()</code> | 통과 |
| 017 | 문서의 지원 건 연결과 소유자 일치를 함께 검사<br><code>requiresBothApplicationLinkAndSameOwner()</code> | 통과 |
| 018 | 요청자의 오래된 경로·파일명 대신 DB에 등록된 원본 사용<br><code>ignoresStaleClientFilenameAndPath()</code> | 통과 |
| 019 | 저장 경로가 업로드 보관함 안에 있는지 검사<br><code>storedFileMustBeInsideUploadDirectory()</code> | 통과 |

**[LocalPdfLoaderTests](../backend/src/test/java/com/ssafy/enterprise/guide/ai/LocalPdfLoaderTests.java)** · 5개

| 번호 | 확인한 조건과 테스트 이름 | 결과 |
| ---: | --- | :---: |
| 020 | 형식 표식만 있고 손상된 PDF 거절<br><code>rejectsBrokenPdfEvenIfItStartsWithPdfHeader()</code> | 통과 |
| 021 | 실제 쪽 수보다 큰 선택 쪽 거절<br><code>rejectsSelectedPageBeyondActualPageCount()</code> | 통과 |
| 022 | 쪽이 없는 PDF 거절<br><code>rejectsPdfWithoutPages()</code> | 통과 |
| 023 | PDF 쪽 수 확인 및 원본 바이트 보존<br><code>countsPagesAndPreservesOriginalPdfBytes()</code> | 통과 |
| 024 | 비밀번호가 필요한 PDF 거절<br><code>rejectsPasswordProtectedPdf()</code> | 통과 |

</details>

### 직무·공시·PDF로 가이드 생성

요청 데이터를 모델에 전달하는 과정, 공시 요약 일부가 없을 때의 처리, 생성 실패 시 저장 결과 보존을 확인한다.

![직무·공시·PDF로 가이드 생성 Gradle 실행 결과 캡처](../backend/docs/integration/test-captures/guide-generation.png)

**통과 결과**　22/22개 통과 (단위 9개 · 통합 13개).

**사용·재실행 방법**　지원 직무와 공고, A의 공시 요약·변경 요약, B의 PDF ID를 생성 요청에 넣는다. 아래 두 명령으로 입력 계약과 생성 흐름을 각각 실행한다.

```sh
./gradlew unitTest --tests '*GuideGenerationInputTests' --tests '*GuideCreationServiceTests'
./gradlew integrationTest --tests '*GuideGenerationServiceTests'
```

<details>
<summary>개별 테스트 22개와 결과 보기</summary>

**[GuideGenerationInputTests](../backend/src/test/java/com/ssafy/enterprise/guide/dto/GuideGenerationInputTests.java)** · 3개

| 번호 | 확인한 조건과 테스트 이름 | 결과 |
| ---: | --- | :---: |
| 025 | 이전 camelCase 입력 계약 거절<br><code>rejectsOldCamelCaseInput()</code> | 통과 |
| 026 | 허용 범위를 벗어난 기업 메타데이터 거절<br><code>rejectsExtraCompanyMetadata()</code> | 통과 |
| 027 | snake_case 요청과 요약·변경 요약 두 기업 필드 수신<br><code>receivesSnakeCaseFieldsAndOnlyTwoCompanyReportTexts()</code> | 통과 |

**[GuideCreationServiceTests](../backend/src/test/java/com/ssafy/enterprise/guide/ai/GuideCreationServiceTests.java)** · 6개

| 번호 | 확인한 조건과 테스트 이름 | 결과 |
| ---: | --- | :---: |
| 028 | 파일 전용 실행 모드에서는 DB 없이 생성<br><code>keepsFileOnlyModeWithoutDatabase()</code> | 통과 |
| 029 | 지원 건이 존재하지 않으면 생성 중단<br><code>doesNotGenerateIfApplicationDoesNotExist()</code> | 통과 |
| 030 | 저장 모드의 DB 설정 누락 시 모델 호출 전 실패<br><code>failsBeforeAiWhenDatabaseModeIsNotConfigured()</code> | 통과 |
| 031 | 지원 건 확인 → 모델 생성 → 저장 순서 보장<br><code>checksApplicationThenGeneratesAndSaves()</code> | 통과 |
| 032 | 트랜잭션 실패를 서비스 오류로 전달하고 내부 상세 보호<br><code>hidesTransactionFailureDetails()</code> | 통과 |
| 033 | 모델 결과 검증 실패 시 저장 생략<br><code>doesNotSaveIfGenerationFailsValidation()</code> | 통과 |

**[GuideGenerationServiceTests](../backend/src/test/java/com/ssafy/enterprise/guide/ai/GuideGenerationServiceTests.java)** · 13개

| 번호 | 확인한 조건과 테스트 이름 | 결과 |
| ---: | --- | :---: |
| 034 | 입력에 없는 변경 요약의 인용 거절<br><code>rejectsCitationToAnUnavailableChangeSummary()</code> | 통과 |
| 035 | 일반 요약이 비어도 변경 요약 사용<br><code>usesChangeSummaryWhenSummaryIsBlank()</code> | 통과 |
| 036 | 변경 요약이 없을 때 일반 요약 사용<br><code>usesSummaryWhenChangeSummaryIsMissing()</code> | 통과 |
| 037 | 모델이 반환한 쪽 번호가 실제 PDF에 없으면 거절<br><code>rejectsNonexistentPageReturnedByAi()</code> | 통과 |
| 038 | 등록된 자료에 없는 인용 ID 거절<br><code>rejectsInventedCitationReference()</code> | 통과 |
| 039 | PDF 원본·요청 맥락·구조화된 출력 형식을 Spring AI로 전달<br><code>sendsPdfBytesAndRequestedContextWithStructuredOutputThroughSpringAi()</code> | 통과 |
| 040 | 선택 쪽 범위를 모델 호출 전에 검사<br><code>rejectsSelectedPageBeforeCallingAi()</code> | 통과 |
| 041 | 공시 요약과 변경 요약이 모두 없으면 기업 자료 없음으로 처리<br><code>treatsMissingOrEmptyReportTextsAsNoCompanyData()</code> | 통과 |
| 042 | 지정 보관함 밖의 PDF는 모델 호출 전 거절<br><code>refusesPdfOutsideStorageBeforeCallingAi()</code> | 통과 |
| 043 | 공급자 장애 시 재호출 없이 오류를 처리하고 응답 본문 보호<br><code>reportsProviderFailureWithoutRetryOrLeakingItsBody()</code> | 통과 |
| 044 | JSON이 유효해 보여도 모델 응답 상태가 미완료면 거절<br><code>rejectsIncompleteResponseEvenIfItsJsonLooksValid()</code> | 통과 |
| 045 | 생성 실패 시 새 결과 파일을 만들지 않음<br><code>existing output = false</code> | 통과 |
| 046 | 생성 실패 시 이미 있는 결과 파일 보존<br><code>existing output = true</code> | 통과 |

</details>

### 모델 결과 JSON과 인용 근거 검증

모델 출력이 계약을 지키는지, 문서 쪽·추천 경험·면접 질문의 근거가 실제 입력과 연결되는지 검사한다.

![모델 결과 JSON과 인용 근거 검증 Gradle 실행 결과 캡처](../backend/docs/integration/test-captures/guide-validation.png)

**통과 결과**　36/36개 통과 (단위 36개).

**사용·재실행 방법**　결과가 거절되면 문서의 쪽, 인용 ID, 기업·문서·공고 근거 유형을 확인한다. 아래 명령은 모델을 다시 호출하지 않고 검증 규칙을 실행한다.

```sh
./gradlew unitTest --tests '*GuideAiResultParserTests' --tests '*GuideResultValidatorTests'
```

<details>
<summary>개별 테스트 36개와 결과 보기</summary>

**[GuideAiResultParserTests](../backend/src/test/java/com/ssafy/enterprise/guide/ai/GuideAiResultParserTests.java)** · 17개

| 번호 | 확인한 조건과 테스트 이름 | 결과 |
| ---: | --- | :---: |
| 047 | 유효한 전체 가이드 응답을 정해진 타입으로 읽기<br><code>parsesCompleteTypedGuide()</code> | 통과 |
| 048 | 응답 값 자체가 없으면 거절<br><code>"null response"</code> | 통과 |
| 049 | 공백만 담긴 응답 거절<br><code>"blank response"</code> | 통과 |
| 050 | JSON 리터럴 null 거절<br><code>"null JSON"</code> | 통과 |
| 051 | 문법이 깨진 JSON 거절<br><code>"broken JSON"</code> | 통과 |
| 052 | 전송 도중 잘린 JSON 거절<br><code>"truncated JSON"</code> | 통과 |
| 053 | 완성된 JSON 뒤에 붙은 추가 JSON 거절<br><code>"trailing JSON"</code> | 통과 |
| 054 | 마크다운 코드 블록으로 감싼 JSON 거절<br><code>"markdown wrapper"</code> | 통과 |
| 055 | 중복 속성 거절<br><code>"duplicate JSON property"</code> | 통과 |
| 056 | 필수 필드 누락 거절<br><code>"missing field"</code> | 통과 |
| 057 | 필드 값 null 거절<br><code>"null field"</code> | 통과 |
| 058 | 정의되지 않은 필드 거절<br><code>"unknown field"</code> | 통과 |
| 059 | 배열이 필요한 필드의 다른 자료형 거절<br><code>"non-array field"</code> | 통과 |
| 060 | 문자열로 표현한 쪽 번호 거절<br><code>"string page number"</code> | 통과 |
| 061 | 소수로 표현한 쪽 번호 거절<br><code>"fractional page number"</code> | 통과 |
| 062 | 문자열이 필요한 필드의 숫자 거절<br><code>"number instead of text"</code> | 통과 |
| 063 | 쪽 번호 null 거절<br><code>"null page"</code> | 통과 |

**[GuideResultValidatorTests](../backend/src/test/java/com/ssafy/enterprise/guide/ai/GuideResultValidatorTests.java)** · 19개

| 번호 | 확인한 조건과 테스트 이름 | 결과 |
| ---: | --- | :---: |
| 064 | 실제 PDF 쪽이어도 요청한 쪽을 벗어난 인용은 거절<br><code>rejectsCitationOutsideSelectedPageEvenIfItExistsInPdf()</code> | 통과 |
| 065 | PDF의 실제 마지막 쪽 인용 허용<br><code>acceptsLastActualPage()</code> | 통과 |
| 066 | 실제 쪽 수를 넘는 인용 거절<br><code>"nonexistent page"</code> | 통과 |
| 067 | 쪽 번호 0 거절<br><code>"zero page"</code> | 통과 |
| 068 | 음수 쪽 번호 거절<br><code>"negative page"</code> | 통과 |
| 069 | 잘못된 첨부 파일 참조 거절<br><code>"wrong file"</code> | 통과 |
| 070 | 빈 인용문 거절<br><code>"blank quote"</code> | 통과 |
| 071 | 중복 결과 ID 거절<br><code>"duplicate result ID"</code> | 통과 |
| 072 | 같은 근거 ID를 반복 인용하면 거절<br><code>"duplicate citation"</code> | 통과 |
| 073 | 알 수 없는 문서 근거 참조 거절<br><code>"unknown document citation"</code> | 통과 |
| 074 | 존재하지 않는 기업 이슈 참조 거절<br><code>"unknown company issue"</code> | 통과 |
| 075 | 존재하지 않는 기업 자료 참조 거절<br><code>"unknown company source"</code> | 통과 |
| 076 | 필요한 공고 근거 누락 거절<br><code>"missing posting citation"</code> | 통과 |
| 077 | 면접 질문이 존재하지 않는 추천 경험을 가리키면 거절<br><code>"unknown question experience"</code> | 통과 |
| 078 | 답변 근거가 허용된 유형이 아니면 거절<br><code>"wrong answer source type"</code> | 통과 |
| 079 | 면접 질문이 비어 있으면 거절<br><code>"missing questions"</code> | 통과 |
| 080 | 지원하지 않는 결과 스키마 버전 거절<br><code>"wrong schema version"</code> | 통과 |
| 081 | 추천 경험 수가 허용량을 넘으면 거절<br><code>"too many experiences"</code> | 통과 |
| 082 | 다른 경험의 답변 근거를 연결한 질문 거절<br><code>"another experience's answer evidence"</code> | 통과 |

</details>

### 가이드 생성·조회 HTTP API

POST의 입력 검증과 상태 코드, 저장된 가이드 GET, 로그인 회원별 접근 범위를 확인한다. 실제 HTTP·MySQL 테스트에서는 외부 모델만 모의 응답으로 대체한다.

![가이드 생성·조회 HTTP API Gradle 실행 결과 캡처](../backend/docs/integration/test-captures/guide-http.png)

**통과 결과**　45/45개 통과 (통합 45개).

**사용·재실행 방법**　Swagger에서 본인 토큰을 넣고 POST의 `guideId`로 GET한다. 자동 검증은 전용 DB를 준비한 뒤 아래 통합 테스트 전체 명령으로 실행한다.

```sh
./dev/integration-run integrationTest
```

<details>
<summary>개별 테스트 45개와 결과 보기</summary>

**[GuideControllerTests](../backend/src/test/java/com/ssafy/enterprise/guide/api/GuideControllerTests.java)** · 33개

| 번호 | 확인한 조건과 테스트 이름 | 결과 |
| ---: | --- | :---: |
| 083 | POST 메서드와 JSON 요청·응답 미디어 타입 확인<br><code>requiresJsonAndPostAndJsonAccept()</code> | 통과 |
| 084 | 잘못된 입력 오류를 HTTP 400으로 변환<br><code>[1] code = "ERR_INVALID_INPUT", expectedStatus = "400"</code> | 통과 |
| 085 | 공고 본문 필요 오류를 HTTP 400으로 변환<br><code>[2] code = "ERR_POSTING_TEXT_REQUIRED", expectedStatus = "400"</code> | 통과 |
| 086 | 찾을 수 없는 지원 건 오류를 HTTP 404로 변환<br><code>[3] code = "ERR_NOT_FOUND", expectedStatus = "404"</code> | 통과 |
| 087 | 이용할 수 없는 문서 오류를 HTTP 422로 변환<br><code>[4] code = "ERR_DOCUMENT_UNREADABLE", expectedStatus = "422"</code> | 통과 |
| 088 | 모델 출력 검증 오류를 HTTP 502로 변환<br><code>[5] code = "ERR_AI_INVALID_RESULT", expectedStatus = "502"</code> | 통과 |
| 089 | 모델 연결 장애를 HTTP 503으로 변환<br><code>[6] code = "ERR_AI_UNAVAILABLE", expectedStatus = "503"</code> | 통과 |
| 090 | DB 연결 장애를 HTTP 503으로 변환<br><code>[7] code = "ERR_DB_UNAVAILABLE", expectedStatus = "503"</code> | 통과 |
| 091 | DB 저장이 비활성화되면 서비스 호출 전 요청 중단<br><code>rejectsDisabledPersistenceBeforeService()</code> | 통과 |
| 092 | 경로와 본문의 지원 건 ID 불일치 거절<br><code>rejectsDifferentPathAndBodyIds()</code> | 통과 |
| 093 | 저장되지 않은 가이드에 생성 성공 상태를 반환하지 않음<br><code>doesNotReturnCreatedForAnUnsavedGuide()</code> | 통과 |
| 094 | 요청 본문 누락 거절<br><code>rejectsMissingBody()</code> | 통과 |
| 095 | 경로 ID가 0인 경우 거절<br><code>[1] id = "0"</code> | 통과 |
| 096 | 경로 ID가 음수인 경우 거절<br><code>[2] id = "-1"</code> | 통과 |
| 097 | 경로 ID가 숫자가 아닌 경우 거절<br><code>[3] id = "not-a-number"</code> | 통과 |
| 098 | 경로 ID가 정수 범위를 넘으면 거절<br><code>[4] id = "99999999999999999999999999"</code> | 통과 |
| 099 | 본문이 JSON null이면 거절<br><code>"null JSON"</code> | 통과 |
| 100 | 문법이 깨진 JSON 본문 거절<br><code>"broken JSON"</code> | 통과 |
| 101 | 요청 본문의 중복 필드 거절<br><code>"duplicate field"</code> | 통과 |
| 102 | 요청 JSON 뒤의 추가 데이터 거절<br><code>"trailing JSON"</code> | 통과 |
| 103 | 지원 건 ID 누락 거절<br><code>"missing application_id"</code> | 통과 |
| 104 | 이전 camelCase 요청 필드 거절<br><code>"old camelCase"</code> | 통과 |
| 105 | 허용되지 않은 기업 자료 필드 거절<br><code>"extra company field"</code> | 통과 |
| 106 | ID를 문자열로 보낸 요청 거절<br><code>"string ID"</code> | 통과 |
| 107 | 지원 직무가 공백이면 거절<br><code>"blank role"</code> | 통과 |
| 108 | PDF 문서 입력이 없으면 거절<br><code>"missing PDF"</code> | 통과 |
| 109 | 문서 ID가 유효하지 않으면 거절<br><code>"invalid document ID"</code> | 통과 |
| 110 | PDF 파일 참조가 유효하지 않으면 거절<br><code>"invalid file reference"</code> | 통과 |
| 111 | 선택 쪽이 0이면 거절<br><code>"zero page"</code> | 통과 |
| 112 | 선택 쪽이 소수이면 거절<br><code>"fractional page"</code> | 통과 |
| 113 | 공고 URL만 있으면 서비스 호출 전에 본문 요청<br><code>rejectsPostingUrlBeforeService()</code> | 통과 |
| 114 | 예기치 않은 예외의 내부 정보 보호<br><code>hidesUnexpectedExceptionDetails()</code> | 통과 |
| 115 | 정상 snake_case 요청으로 가이드를 저장한 뒤 201 반환<br><code>receivesSnakeCaseRequestAndReturnsStoredGuideWith201()</code> | 통과 |

**[GuideQueryControllerTests](../backend/src/test/java/com/ssafy/enterprise/guide/api/GuideQueryControllerTests.java)** · 7개

| 번호 | 확인한 조건과 테스트 이름 | 결과 |
| ---: | --- | :---: |
| 116 | 잘못된 조회 입력을 HTTP 400으로 변환<br><code>[1] code = "ERR_INVALID_INPUT", status = "400"</code> | 통과 |
| 117 | 조회 대상 없음 오류를 HTTP 404로 변환<br><code>[2] code = "ERR_NOT_FOUND", status = "404"</code> | 통과 |
| 118 | DB 연결 장애를 HTTP 503으로 변환<br><code>[3] code = "ERR_DB_UNAVAILABLE", status = "503"</code> | 통과 |
| 119 | 저장 결과의 내부 오류를 HTTP 500으로 변환<br><code>[4] code = "ERR_INTERNAL_ERROR", status = "500"</code> | 통과 |
| 120 | 숫자가 아닌 경로 ID는 서비스 호출 전 거절<br><code>[1] id = "not-a-number"</code> | 통과 |
| 121 | 정수 범위를 넘는 경로 ID는 서비스 호출 전 거절<br><code>[2] id = "99999999999999999999999999"</code> | 통과 |
| 122 | 프론트에서 바로 읽을 수 있는 JSON 객체 반환<br><code>returnsGuideAsJsonObjectForFrontend()</code> | 통과 |

**[GuideApiIntegrationTests](../backend/src/test/java/com/ssafy/enterprise/guide/api/GuideApiIntegrationTests.java)** · 5개

| 번호 | 확인한 조건과 테스트 이름 | 결과 |
| ---: | --- | :---: |
| 123 | 유효하지 않은 가이드 ID 조회 시 모델 호출 없이 400<br><code>invalidGuideIdReturns400WithoutCallingAi()</code> | 통과 |
| 124 | 없는 가이드 조회 시 모델 호출 없이 404<br><code>missingGuideReturns404WithoutCallingAi()</code> | 통과 |
| 125 | 모델 응답 검증 실패 시 502 및 MySQL 미저장<br><code>invalidAiResultReturns502AndCreatesNoDatabaseRow()</code> | 통과 |
| 126 | 생성 201·MySQL 저장·본인 조회 200 일치·타인 접근 제한<br><code>http201MeansActualGuideWasSavedWithApplicationAndCompletionTime()</code> | 통과 |
| 127 | 경로와 본문의 지원 건 ID 불일치 시 400 및 모델 호출·저장 생략<br><code>pathMismatchReturns400WithoutAiOrDatabaseInsert()</code> | 통과 |

</details>

### MySQL 가이드 저장·재조회

지원 건과 생성 시각을 보존하는지, ID 충돌을 처리하는지, 저장한 JSON을 소유자 기준으로 조회하는지 확인한다.

![MySQL 가이드 저장·재조회 Gradle 실행 결과 캡처](../backend/docs/integration/test-captures/guide-storage.png)

**통과 결과**　23/23개 통과 (단위 16개 · 통합 7개).

**사용·재실행 방법**　가이드 ID로 `guides` 행을 조회해 `application_id`, `created_at`, `result_json`을 비교한다. 전용 DB를 준비한 뒤 전체 명령으로 단위·MySQL 테스트를 함께 실행한다.

```sh
./dev/integration-run test
```

<details>
<summary>개별 테스트 23개와 결과 보기</summary>

**[GuidePersistenceMySqlTests](../backend/src/test/java/com/ssafy/enterprise/guide/persistence/GuidePersistenceMySqlTests.java)** · 7개

| 번호 | 확인한 조건과 테스트 이름 | 결과 |
| ---: | --- | :---: |
| 128 | 생성 도중 삭제된 지원 건을 저장 직전에 다시 확인<br><code>rechecksApplicationDeletedDuringGeneration()</code> | 통과 |
| 129 | 유효하지 않은 생성 시각 거절<br><code>rejectsInvalidGenerationTime()</code> | 통과 |
| 130 | 없는 지원 건에 대한 가이드 저장 거절<br><code>rejectsMissingApplicationWithoutCreatingGuide()</code> | 통과 |
| 131 | 요청 지원 건 ID와 결과 지원 건 ID가 다르면 거절<br><code>rejectsDifferentApplicationId()</code> | 통과 |
| 132 | 가이드 네 컬럼을 저장한 뒤 JSON과 완료 시각을 원래 값으로 조회<br><code>insertsFourColumnsAndReadsBackExactGuideAndGenerationTime()</code> | 통과 |
| 133 | AUTO_INCREMENT 없이 서로 다른 가이드 ID 발급<br><code>assignsDistinctIdsWithoutAutoIncrement()</code> | 통과 |
| 134 | JSON 컬럼에 올바르지 않은 JSON 저장 시 DB 거절<br><code>mysqlJsonColumnRejectsInvalidJson()</code> | 통과 |

**[GuidePersistenceServiceTests](../backend/src/test/java/com/ssafy/enterprise/guide/persistence/GuidePersistenceServiceTests.java)** · 2개

| 번호 | 확인한 조건과 테스트 이름 | 결과 |
| ---: | --- | :---: |
| 135 | 재발급한 ID가 모두 충돌하면 안전하게 실패<br><code>failsSafelyIfAllGeneratedIdsCollide()</code> | 통과 |
| 136 | ID 충돌 후 재시도에서도 생성 시각과 입력값 유지<br><code>retriesIdCollisionWithoutChangingGenerationTimeOrInput()</code> | 통과 |

**[GuideQueryServiceTests](../backend/src/test/java/com/ssafy/enterprise/guide/persistence/GuideQueryServiceTests.java)** · 14개

| 번호 | 확인한 조건과 테스트 이름 | 결과 |
| ---: | --- | :---: |
| 137 | 소유자 조건에 맞는 가이드가 없을 때 조회 실패 처리<br><code>missingGuideReturnsNotFound()</code> | 통과 |
| 138 | 조회 ID null은 DB 접근 전 거절<br><code>[1] id = null</code> | 통과 |
| 139 | 조회 ID 0은 DB 접근 전 거절<br><code>[2] id = 0</code> | 통과 |
| 140 | 음수 조회 ID는 DB 접근 전 거절<br><code>[3] id = -1</code> | 통과 |
| 141 | 저장 JSON 필드 값이 없으면 오류 처리<br><code>[1] text = null</code> | 통과 |
| 142 | 저장 JSON 필드가 빈 문자열이면 오류 처리<br><code>[2] text = ""</code> | 통과 |
| 143 | 저장 문자열이 JSON 문법에 맞지 않으면 오류 처리<br><code>[3] text = "private malformed text"</code> | 통과 |
| 144 | 저장 데이터가 JSON null이면 오류 처리<br><code>[4] text = "null"</code> | 통과 |
| 145 | 저장 데이터가 배열이면 오류 처리<br><code>[5] text = "[]"</code> | 통과 |
| 146 | 저장 데이터가 JSON 문자열이면 오류 처리<br><code>[6] text = "\"private JSON string\""</code> | 통과 |
| 147 | 저장 데이터에 복수의 최상위 객체가 있으면 오류 처리<br><code>[7] text = "{} {}"</code> | 통과 |
| 148 | 저장 데이터에 중복 속성이 있으면 오류 처리<br><code>[8] text = "{\"x\":1,\"x\":2}"</code> | 통과 |
| 149 | DB 조회 실패 시 내부 오류 정보 보호<br><code>hidesDatabaseErrorDetails()</code> | 통과 |
| 150 | 저장 JSON을 읽고 행의 ID·시각으로 복원하며 DB 쓰기 생략<br><code>parsesStoredTextAndRestoresAuthoritativeRowMetadataWithoutWriting()</code> | 통과 |

</details>

## 기업 데이터 회귀 테스트

이 6개 시나리오는 실행할 때마다 별도 MySQL 데이터 폴더와 임의의 HTTP 포트를 만든다. OpenDART·금융위·GMS 응답은 로컬에서 재현한다. 모든 시나리오는 먼저 공시 XML에서 사업 문단을 추출하고 원문 바이트가 유지되는지 검사한다. 아래 캡처는 가이드 HTTP API가 포함된 JAR로 6개 스크립트를 재실행한 통과 로그다. [이전 실행의 격리 DB·원문 해시 검증 기록](../backend/docs/integration/a-regression.json)

**공통 준비** JDK 21(`java`, `javac`), Python 3.9 이상, 같은 MySQL 설치본의 `mysqld`와 `mysql`을 준비한다. 저장소 루트에서 아래 명령으로 실행 JAR를 한 번 생성한다. `JWT_SECRET_BASE64`는 통합 서버 시작에 필요한 임시 서명 키이며 테스트 터미널에서 생성한다. 별도의 외부 API 키는 필요하지 않다.

```sh
cd backend
./gradlew bootJar
export JWT_SECRET_BASE64="$(python3 -c 'import base64, secrets; print(base64.b64encode(secrets.token_bytes(48)).decode())')"
```

macOS에서 JDK가 여러 개면 빌드 전에 `export JAVA_HOME="$(/usr/libexec/java_home -v 21)"`을 실행한다. 각 스크립트는 `build/libs/enterprise-0.0.1-SNAPSHOT.jar`를 읽는다. 여섯 시나리오는 어느 순서로든 실행할 수 있다.

### 기업 검색·원문 조회·공시 갱신

고유번호 목록을 가져와 기업을 검색하고 공시 XML을 연다. 외부 접수 목록 조회가 지연되거나 실패해도 마지막 성공본을 다시 조회할 수 있는지 확인한다.

![기업 검색·원문 조회·공시 갱신 회귀 테스트의 실제 통과 로그](../backend/docs/integration/test-captures/a-smoke-company.png)

**통과** · 검사 묶음 8개. 갱신 실패 전후의 공시 XML 해시는 일치했다.

<details>
<summary>통과 항목 8개 보기</summary>

- 비표준 공시 XML의 사업 문단 추출과 원문 바이트 보존
- 동명 법인·앞자리 0 보존, 재수집과 이름 변경 후 내부 ID 유지
- 501번째 행 오류 시 앞선 500행 롤백, 인증 오류 형식의 모의 XML 판별
- HTTP 검색·부분일치·동명 정렬·페이지·빈 결과·지역/자료 필터·잘못된 입력 400
- 기업 상세·공시 정렬·본문 발췌, 소속별 원문 조회·UTF-8 바이트 일치, 입력 400·미등록/원문 없음 404
- 삼성전자 성공·캐시·동시 실패 1회, 성공 시각·분석·출처·원문 보존
- 즉시 재시도·기존 접수번호 재사용·새 접수번호 보존·013 정상 빈 결과·014/020 실패·400/404
- 지연된 본문 수신 중단 및 마지막 성공본 보존 (30.04초)

</details>

**사용 방법** · 검색·상세·원문, 공시 갱신과 장애 복구를 한 번에 재현한다. `refresh_company.py`의 공시 갱신 검사도 이 명령에서 실행된다.

```sh
python3 tests/smoke_company.py
```

### OpenDART·금융위 기업 개황

DART의 법인 식별 정보와 금융위 기업기본정보를 대조해 같은 기업의 최신 개황과 출처를 저장한다.

![OpenDART·금융위 기업 개황 회귀 테스트의 실제 통과 로그](../backend/docs/integration/test-captures/a-smoke-profile.png)

**통과** · 검사 묶음 4개.

<details>
<summary>통과 항목 4개 보기</summary>

- 비표준 공시 XML의 사업 문단 추출과 원문 바이트 보존
- DART 식별·금융위 다중 페이지 법인등록번호 일치·최신 개방 자료 선택·출처 저장 및 중복 방지
- 동명 타법인·동일 날짜 충돌·과거본·오류·미래 날짜를 구분하고 마지막 성공본 보존
- 별도 금융위 키 미설정 시 DART 저장·이전 금융위 성공본 유지

</details>

**사용 방법** · 동명 기업, 날짜 충돌, 금융위 응답 오류와 키 누락을 검증한다.

```sh
python3 tests/smoke_profile.py
```

### 이전 공시와 변경 사항 비교

같은 법인의 현재·직전 공시를 비교해 요약과 이슈별 근거를 저장한다. 같은 자료의 재검색, 정정 보고서, 모의 공급자 오류를 차례대로 적용해 이력을 확인한다.

![이전 공시와 변경 사항 비교 회귀 테스트의 실제 통과 로그](../backend/docs/integration/test-captures/a-disclosure-flow.png)

**통과** · 검사 묶음 4개.

<details>
<summary>통과 항목 4개 보기</summary>

- 비표준 공시 XML의 사업 문단 추출과 원문 바이트 보존
- 동명 검색 → 선택 → 최초 기준본 → 재검색 → [기재정정] 1건으로 최신 공시와 이전 저장 공시 비교
- 철회 제외·양측 근거 원문 일치·이력 고정·동일 접수번호 원문 및 분석 재사용·020 장애 보존
- D 가이드 요약·변경 요약: 기준본·복수 이슈 순서·동일 문단·실패 보존·재시도·기존 데이터 보완

</details>

**사용 방법** · 동명 검색부터 가이드용 요약·변경 요약 저장까지 확인한다.

```sh
python3 tests/disclosure_flow.py
```

### 기존 공시 XML의 기준본 복구

요약 필드가 비어 있는 과거 공시 XML을 기준본으로 삼는다. 중간 보고서의 비교가 실패한 뒤 새 보고서가 들어오면 마지막 성공 기준본과 비교하는지 확인한다.

![기존 공시 XML의 기준본 복구 회귀 테스트의 실제 통과 로그](../backend/docs/integration/test-captures/a-disclosure-bootstrap.png)

**통과** · 검사 묶음 2개.

<details>
<summary>통과 항목 2개 보기</summary>

- 비표준 공시 XML의 사업 문단 추출과 원문 바이트 보존
- 기존 저장 XML 기준 요약 생성·최초 GMS 실패·다음 접수에서도 중간 실패본 제외·한글 수량 근거

</details>

**사용 방법** · 기존 XML, 실패 자료, 새 공시 순서로 데이터를 만들어 비교 기준과 한글 수량 근거를 확인한다.

```sh
python3 tests/disclosure_bootstrap.py
```

### 두 사업연도 재무 비교

같은 기준의 공시 재무 항목을 두 연도에 걸쳐 비교한다. 금액 정밀도, 정정 공시, 연결·별도 기준, 비교할 수 없는 기간·통화 조합을 확인한다.

![두 사업연도 재무 비교 회귀 테스트의 실제 통과 로그](../backend/docs/integration/test-captures/a-financial-company.png)

**통과** · 검사 묶음 2개.

<details>
<summary>통과 항목 2개 보기</summary>

- 비표준 공시 XML의 사업 문단 추출과 원문 바이트 보존
- 2개 연도 출처와 원 단위 정밀도 · 캐시 · 호출 실패 보존 · 정정 이력 · 연결/별도 · 회계기간과 통화

</details>

**사용 방법** · 모의 OpenDART 자료로 연도별 출처 및 재무 지표를 확인한다.

```sh
python3 tests/financial_company.py
```

### 근거가 있는 기업 분석과 버전 관리

공시·재무 근거로 분석 버전을 만들고, 같은 자료를 다시 요청했을 때 기존 결과를 돌려주는지 검사한다. 모델 오류와 분석 중 자료 변경도 재현한다.

![근거가 있는 기업 분석과 버전 관리 회귀 테스트의 실제 통과 로그](../backend/docs/integration/test-captures/a-analysis-company.png)

**통과** · 검사 묶음 3개.

<details>
<summary>통과 항목 3개 보기</summary>

- 비표준 공시 XML의 사업 문단 추출과 원문 바이트 보존
- 분석 원문 인용·입력 멱등성·불변 버전·재무 스냅샷 출처·중복 생성 방지·변경 중 재검증
- 400/404/422 및 409/502/503 실패에서 이전 분석·상세 보존, 실패 후 재시도

</details>

**사용 방법** · 모의 GMS를 이용해 생성, 중복 요청, 실패 복구와 이전 버전 조회를 확인한다.

```sh
python3 tests/analysis_company.py
```
