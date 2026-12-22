# 백엔드 검증과 재현 방법

## 확인한 범위

**2026년 12월 21일, 통합 백엔드 36개 테스트 클래스에서 241건 모두 통과했다.** 실패·오류·건너뜀은 모두 0건이다. [백엔드 fedfcca](https://github.com/jaeyoon3/final_project/commit/fedfcca72763474046858ccf10fe603fd8eccb1e)에서 JDK 21과 별도 MySQL 8.0.37 인스턴스의 빈 스키마 두 개를 사용해 `test compileTeamDevJava`를 한 번에 실행했다. Gradle의 테스트 시간은 51.776초였다. [클래스별 결과](test-results.md)에서 각 테스트의 건수와 시간을 확인할 수 있다.

초기 통합 검증에서는 MySQL 설정 없이 202건이 통과했고, 건너뛴 12건은 격리 MySQL에서 별도로 통과했다. 공시 AI 해석 추가 직전에는 227건이 통과했다. 아래 표에는 마지막 실행만 집계했다.

| 구분 | 일반 테스트 | MySQL 전용 | 검증한 내용 |
| --- | ---: | ---: | --- |
| A 기업·공시 | 85 | 0 | 기업명과 8자리 DART 고유번호 검색, 커서 경계, 공시 날짜별 집계·페이지 이동, 지분공시 중복 제외, XML 원문 비교, AI 해석과 공통 결과 재사용 |
| B 인증·문서 | 12 | 0 | Google 로그인 검증과 계정 연결 조건, 비밀번호 재설정 링크의 만료·동시 사용, PDF 업로드와 소유자 제한 |
| C 지원 건·이력 | 4 | 0 | 지원 건 생성·수정·삭제, 공고와 문서의 변경 사유 분리, 저장 직전 입력 버전 재확인 |
| D 가이드 | 127 | 12 | PDF 유효성, 근거 페이지와 참조 ID, 결과 JSON, 생성·저장·조회 오류 처리 |
| 애플리케이션 기동 | 1 | 0 | 테스트 프로필에서 Spring 컨텍스트 로딩 |
| **합계** | **229** | **12** | **241건** |

일반 테스트에는 단위 테스트 150건과 통합 테스트 79건이 포함된다. MySQL 설정이 필요한 통합 테스트 12건은 별도 열에 표시했다. [Gradle 설정](../backend/build.gradle)에서 `test`는 두 그룹을 모두 실행한다. `unitTest`와 `integrationTest`를 따로 실행하더라도 같은 사례를 중복 집계하지 않는다.

- [보고서 업데이트](../backend/src/test/java/com/ssafy/enterprise/company/DisclosureUpdateTests.java)는 같은 절의 추가·누락 문구를 양쪽 인용과 대조한다. 조직 수 변화는 주요 변화 개수에서 제외한다. 최신 변화가 3건 미만일 때 직전 비교로 부족분을 채우고, 이전 원문 조회가 실패해도 최신 결과를 보존하는지 확인했다.
- [공시 AI 해석 11건](../backend/src/test/java/com/ssafy/enterprise/company/DisclosureInterpretationTests.java)은 로그인과 접수번호 검사, 서버 원문 인용, 전전 보고서 비교, 잘못된 근거 ID 거부, 동시 요청 처리와 사용자별 호출 제한을 확인한다. 조회만 하거나 저장소 읽기에 실패하면 GMS를 호출하지 않는지 검사한다.
- [공시 해석 저장 3건](../backend/src/test/java/com/ssafy/enterprise/company/DisclosureInterpretationStoreTests.java)은 H2와 MyBatis로 최초 성공 결과 보존, 기업·접수번호·모델·프롬프트 버전·근거별 재사용 조건, 손상된 저장 행 거부를 검증한다. 실제 MySQL 저장과 재시작은 아래 별도 점검에서 확인했다.
- [지원 건 API](../backend/src/test/java/com/ssafy/enterprise/application/ApplicationApiTest.java)는 H2와 MockMvc로 본인·타인 접근, 수정 충돌, 변경 사유를 검사한다. [저장 입력 기반 가이드](../backend/src/test/java/com/ssafy/enterprise/application/ApplicationGuideControllerTest.java)는 생성 중 입력이 바뀌면 결과 저장을 막는지 확인한다.
- [MySQL 저장 7건](../backend/src/test/java/com/ssafy/enterprise/guide/persistence/GuidePersistenceMySqlTests.java)은 실제 JSON 컬럼, 완료 시각, 고유 ID, 생성 도중 지원 건 삭제 등을 확인한다. [가이드 HTTP 5건](../backend/src/test/java/com/ssafy/enterprise/guide/api/GuideApiIntegrationTests.java)은 임의 포트에서 Spring 서버를 띄우고 로컬 모의 AI 응답을 사용한다. 201 응답 후 저장 행을 대조하며, 잘못된 결과에는 502를 반환하고 저장하지 않는지 검사한다.

## LG CNS 공시 해석과 화면 별도 점검

이 절의 실제 GMS 호출과 Vue 검증은 백엔드 자동 테스트 241건에서 제외했다. LG CNS의 [반기보고서](https://dart.fss.or.kr/dsaf001/main.do?rcpNo=20260814002448)와 [분기보고서](https://dart.fss.or.kr/dsaf001/main.do?rcpNo=20261116001319)를 선택하고 같은 기업·연도·접수번호 쌍으로 `/api/v1/companies/{companyId}/disclosures/changes/interpret`를 확인했다.

| 확인한 동작 | 관찰한 결과 |
| --- | --- |
| 저장된 해석이 없을 때 GET | 204. 모델을 호출하지 않았다. |
| 로그인 없이 POST | 401. 해석을 생성하지 않았다. |
| 현재 비교와 다른 접수번호 쌍으로 요청 | 409. 화면의 비교 대상을 갱신해야 한다. |
| 로그인한 사용자가 해석을 요청 | GMS `gpt-6-luna`를 1회 호출해 해석과 질문 3쌍을 받았다. |
| 다른 회원으로 같은 결과 확인 | 200. 저장된 공통 해석을 재사용했다. |
| 같은 MySQL을 유지하고 Spring 서버를 다시 시작한 뒤 재조회 | 200. 공통 해석을 다시 읽었고 저장 행은 재시작 전후 모두 1개였다. |

이 사례에서는 조회와 재사용으로 추가 생성이 발생하지 않았다. 실제 차감 크레딧이나 해석의 정확도는 측정하지 않았다.

별도 Vue 개발본에서 `npm test` 106건이 모두 통과했다. 실패·건너뜀은 0건이며 실행 시간은 약 0.982초였다. 주제별 열림 유지 및 선택 해제, 인증한 세션의 접수번호 전송, 오류 구분, 계정 전환 후 이전 응답 무시를 검사했다. `npm run build`는 6.77초, `npm run build:pages`는 6.77초에 성공했다. Pages 빌드 결과는 정적 시연용이다.

## 자동 테스트 재현

JDK 21을 준비하고 저장소 루트에서 `backend`로 이동한다. 아래 명령은 PowerShell 기준이다. macOS와 Linux에서는 `.\gradlew.bat` 대신 `./gradlew`를 사용한다.

### 1. MySQL 설정 없이 확인

`GUIDE_MYSQL_TEST_URL`과 `GUIDE_API_MYSQL_TEST_URL`이 설정되지 않은 새 터미널에서 실행한다. 첫 Gradle 실행에는 의존성 다운로드가 필요할 수 있다.

```powershell
Set-Location backend
.\gradlew.bat --console=plain --rerun-tasks test compileTeamDevJava
```

성공 기준은 **229건 통과, 12건 건너뜀**이다. `compileTeamDevJava`는 팀 실행용 소스의 컴파일만 확인한다. 서버와 샘플 데이터 검사는 아래 `teamStart` 절차에서 진행한다.

### 2. MySQL 전용 12건까지 확인

**데이터가 없는 일회용 MySQL 8 인스턴스에서만 실행한다.** 테스트는 각 스키마 이름을 검사한 뒤 테이블을 생성하고 기존 행을 삭제한다. 개발·운영 DB와 분리하고, 두 스키마에만 권한을 가진 테스트 전용 접속 정보를 사용한다.

```sql
CREATE DATABASE career_guide_test CHARACTER SET utf8mb4;
CREATE DATABASE career_guide_api_test CHARACTER SET utf8mb4;
```

새 PowerShell 창에서 `backend`로 이동해 아래 명령을 실행한다. 입력한 접속 정보와 임의의 서명 키는 이 창에서만 사용하고 검증 후 창을 닫는다. 비밀번호나 토큰은 로그와 저장소에 남기지 않는다.

```powershell
[int]$port = Read-Host '격리한 MySQL 포트'
$credential = Get-Credential -Message '두 테스트 스키마의 전용 접속 정보'
$env:GUIDE_MYSQL_TEST_USERNAME = $credential.UserName
$env:GUIDE_MYSQL_TEST_PASSWORD = $credential.GetNetworkCredential().Password
$options = 'connectionTimeZone=UTC&forceConnectionTimeZoneToSession=true'
$env:GUIDE_MYSQL_TEST_URL = "jdbc:mysql://127.0.0.1:$port/career_guide_test?$options"
$env:GUIDE_API_MYSQL_TEST_URL = "jdbc:mysql://127.0.0.1:$port/career_guide_api_test?$options"
$env:DB_URL = $env:GUIDE_MYSQL_TEST_URL
$env:DB_USER = $credential.UserName
$env:DB_USERNAME = $credential.UserName
$env:DB_PASSWORD = $env:GUIDE_MYSQL_TEST_PASSWORD
$key = New-Object byte[] 32
[System.Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($key)
$env:JWT_SECRET_BASE64 = [Convert]::ToBase64String($key)
.\gradlew.bat --no-daemon --no-build-cache --rerun-tasks --console=plain test compileTeamDevJava
```

전체 실행은 `build/reports/tests/test/index.html`과 `build/test-results/test/TEST-*.xml`에서 **241건, 실패·오류·건너뜀 각 0건**을 확인한다. `BUILD SUCCESSFUL`만으로는 MySQL 검사 실행 여부를 알 수 없다. 두 클래스만 재검사할 때는 같은 환경에서 다음 명령을 실행하고 `integrationTest` 결과에서 7건과 5건을 확인한다.

```powershell
.\gradlew.bat integrationTest --rerun-tasks --tests '*GuidePersistenceMySqlTests' --tests '*GuideApiIntegrationTests'
```

## 통합 당시 별도 실행한 시나리오

다음 두 점검은 A·B·C·D 통합 당시에 성공했다. 이후 A의 지분공시 제외 처리 등이 변경됐다. 아래 점검은 JUnit 241건의 집계에서 제외했다.

### 팀 서버를 같은 DB에서 두 번 실행

로컬 MySQL의 팀 전용 스키마 `career_team_dev`를 준비할 권한이 필요하다. [팀 실행 설정](quickstart.md)에 따라 `TEAM_DB_PORT`, `TEAM_DB_USER`, `TEAM_DB_PASSWORD`, 필요시 `TEAM_HTTP_PORT`를 지정한다. `backend`에서 아래 명령을 실행한다.

```powershell
$env:TEAM_SMOKE_ONLY = 'true'
try {
    foreach ($run in 1..2) {
        .\gradlew.bat --console=plain teamStart
        if ($LASTEXITCODE -ne 0) { throw "teamStart $run 회차 실패" }
    }
} finally {
    Remove-Item Env:TEAM_SMOKE_ONLY -ErrorAction SilentlyContinue
}
```

첫 실행은 스키마와 샘플을 준비하고 재실행은 [이미 적용한 SQL의 체크섬](../backend/dev/team/TeamDatabase.java)을 검사한다. 두 번 모두 [팀 서버의 자체 점검](../backend/dev/team/TeamStart.java)에서 팀연습전자 검색, 기업 상세, 저장 XML과 Swagger UI를 확인하고 자동으로 종료한다.

### B 인증·PDF 업로드에서 C 지원 건 삭제까지

테스트용 서버를 일반 `teamStart`로 실행한 뒤 Swagger UI에서 두 임시 회원과 가상 PDF 두 개를 준비한다. 통합 당시에는 격리한 서버에 직접 HTTP 요청을 보냈다. 재현할 때는 [지원 건 API](../backend/docs/application-api.md)를 참고해 방금 조회한 기업 ID와 업로드 응답의 문서 ID를 사용한다.

| 순서 | HTTP로 확인할 동작 | 기대 결과 |
| --- | --- | --- |
| 1 | 인증 없이 `GET /api/v1/applications` 후 두 회원 가입·로그인 | 목록 401, 가입 201, 로그인 200 |
| 2 | 첫 회원이 `POST /api/documents`로 PDF 두 개를 각각 업로드 | 각각 201과 문서 ID 반환 |
| 3 | 두 번째 회원이 해당 문서를 연결해 지원 건 생성 시도 후 첫 회원이 같은 입력으로 생성 | 타인 404, 본인 201, `revision=1`, 문서 2개 |
| 4 | 두 번째 회원이 지원 건 상세 조회 후 첫 회원이 목록 조회 | 타인 404, 본인 목록에 새 지원 건 1개 |
| 5 | `expectedRevision=1`로 공고 삭제 후 같은 버전으로 직무 변경 시도 | 첫 수정 200과 `postingVersion=2`, 충돌 409 |
| 6 | `expectedRevision=2`로 이미 삭제한 공고에 다시 null 전달 | 200, `revision=2` 유지 |
| 7 | 지원 건 삭제 후 목록·상세와 원본 문서 목록 조회 | 삭제 204, 빈 목록, 상세 404, 업로드 문서 2개 유지 |

## 이번 결과로 판단할 수 없는 범위

- 자동화된 가이드 검사는 로컬 모의 응답을 사용한다. 외부 GMS 응답 품질, 인용문과 PDF 원문 사이의 의미 일치, 실제 외부 서비스의 로그인·메일 발송·OpenDART 가용성은 별도 확인 대상이다.
- MySQL 전용 테스트는 두 개의 최소 스키마로 실행한다. 운영 DB 업그레이드, 부하 한계, 프론트엔드 브라우저 전체 흐름은 이 결과에 포함되지 않는다.
- [2026년 12월 14일 실제 GMS 호출 및 저장 검증](../backend/docs/integration/README.md)과 [기업 검색 커서 성능 측정](../backend/docs/integration/company-scroll-performance.md)은 당시 코드·데이터를 기준으로 한 기록이다. 현 통합본의 실시간 응답이나 성능 보장을 의미하지 않는다.
