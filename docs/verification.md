# 백엔드 검증과 재현 방법

## 확인한 범위

**2026년 12월 23일 · v0.35**　[기업 이슈별 가이드](72-issue-guide.md). 백엔드 434건과 Vue 325건 모두 통과했다. 아래 v0.34와 동일하게 격리한 세 스키마에서 MySQL 전용 35건을 포함했다. 새 결과의 기업 인용, 경험 연결, PDF 검사, 구형 회차 및 직무 중심 연습을 확인했다. 자동 테스트와 실제 GMS 사용 기록은 구분한다.

**2026년 12월 23일 · v0.34**　[JOB초투성이 검증 기록](daily/2026-12-23.md). 백엔드 415건을 모두 실행하려면 격리 MySQL에 아래 두 가이드 스키마 외에 빈 `career_disclosure_test`를 준비한다. 세 스키마 전용 테스트 계정을 사용하고 세 번째 JDBC URL을 `DISCLOSURE_MYSQL_TEST_URL`로 전달한다. 개발 데이터는 사용하지 않는다. Gradle의 `test compileTeamDevJava bootJar`와 Vue 318건, 일반 빌드 및 Pages 빌드를 확인했다. 아래의 과거 버전별 테스트 수와 구분한다.

**2026년 12월 22일 · v0.32**　[기업별 화면과 DB 검증](68-ai-disclosures.md)에 AI 감지·공시 분석·예스24 오류 복구 결과를 정리했다. 백엔드 401건과 프론트엔드 317건, 일반·Pages 빌드가 통과했다.

### 12월 21일 계정·마이페이지 기록

**2026년 12월 21일, 통합 백엔드 41개 테스트 클래스에서 276건 모두 통과했다.** 실패·오류·건너뜀은 모두 0건이다. TEAM-JJ 계정·마이페이지 작업본에서 JDK 21과 별도 MySQL 8.0.37 인스턴스의 빈 스키마 두 개를 사용해 `test compileTeamDevJava`를 한 번에 실행했다. Gradle의 테스트 시간은 54.168초였다. [클래스별 결과](test-results.md)에서 각 테스트의 건수와 시간을 확인할 수 있다.

기존 지원 가이드 검사에 로그인 만료·연장과 비밀번호 변경 검사 5건을 추가했다. 표에는 이번 백엔드 실행만 집계했다. 프론트엔드 144건과 공시 수집 도구 18건은 별도로 확인했다.

| 구분 | 일반 테스트 | MySQL 전용 | 검증한 내용 |
| --- | ---: | ---: | --- |
| A 기업·공시 | 90 | 0 | 기업 검색과 커서, 날짜별 집계와 페이지 이동, 지분공시 제외, 원문 비교, 공통 해석 재사용, 선택한 접수번호와 근거 대조 |
| B 인증·문서 | 19 | 0 | 만료 시각과 연장, 비밀번호 변경·재설정, Google 로그인·연결 조건, PDF 업로드와 소유권·저장 경로 검사 |
| C 지원 건·이력 | 12 | 0 | 지원 건 생성·수정·삭제, 공시·키워드·이슈 버전 관리, 동일 PDF 재사용, 분석 이력과 재분석, 입력 버전 대조 |
| D 가이드 | 142 | 12 | PDF 원문 인용과 문장 제안 검증, 공시 근거와 개인 메모 구분, 입력별 재사용 기준, 모델 설정, 생성·저장·조회 오류 처리 |
| 애플리케이션 기동 | 1 | 0 | 테스트 프로필에서 Spring 컨텍스트 로딩 |
| **합계** | **264** | **12** | **276건** |

일반 테스트 264건은 단위 177건과 통합 87건이다. MySQL 전용 통합 12건을 더하면 통합 테스트는 총 99건이다. [Gradle 설정](../backend/build.gradle)에서 `test`는 두 그룹을 모두 실행한다. `unitTest`와 `integrationTest`의 결과를 다시 더하지 않는다.

### 이번에 추가한 계정 검사

[세션 API 통합 테스트 3건](../backend/src/test/java/com/ssafy/enterprise/auth/MemberSessionApiTest.java)은 MockMvc로 아래 동작을 확인했다.

| 동작 | 검증한 결과 |
| --- | --- |
| 로그인과 연장 | 기본 수명은 3,600초다. `GET /api/users/me`를 반복해도 만료 시각이 바뀌지 않는다. `POST /api/auth/extend` 후 직전 토큰으로 조회·연장하면 401이며 같은 회원의 다른 세션은 유지된다. 로그아웃한 토큰도 연장할 수 없다. |
| 만료 직후 연장 | 만료 시각이 막 지난 토큰으로 연장을 요청하면 401이다. |
| 비밀번호 변경 | `PATCH /api/users/me/password`에서 현재 비밀번호 오류는 403, 짧거나 동일한 새 비밀번호와 UTF-8 72바이트 초과는 400이다. 성공하면 204를 반환하고 본인의 기존 토큰과 재설정 링크를 무효화한다. 다른 회원의 세션은 유지된다. |

[세션 단위 테스트 2건](../backend/src/test/java/com/ssafy/enterprise/auth/MemberSessionsTest.java)은 설정한 만료 시간이 토큰과 응답에 일치하는지, 비밀번호 해시가 토큰에 포함되지 않는지 검사했다. 사용자 행 잠금을 기다리는 동안 인증이 무효화된 상황에서는 연장과 비밀번호 변경을 모두 거부했다. [계정 API와 설정](../backend/docs/session-and-profile.md)에서 요청 형식을 확인할 수 있다.

### 함께 실행한 기존 검사

- [보고서 업데이트](../backend/src/test/java/com/ssafy/enterprise/company/DisclosureUpdateTests.java)는 같은 절의 추가·누락 문구를 양쪽 인용과 대조한다. 조직 수 변화는 주요 변화 개수에서 제외한다. 최신 변화가 3건 미만일 때 직전 비교로 부족분을 채우고, 이전 원문 조회가 실패해도 최신 결과를 보존하는지 확인했다.
- [공시 AI 해석 12건](../backend/src/test/java/com/ssafy/enterprise/company/DisclosureInterpretationTests.java)은 로그인과 접수번호 검사, 서버 원문 인용, 전전 보고서 비교, 잘못된 근거 ID 거부, 동시 요청 처리와 사용자별 호출 제한을 확인한다. 기본 모델과 별도로 지정한 모델이 각자의 결과만 읽는지도 확인했다. 조회만 하거나 저장소 읽기에 실패하면 GMS를 호출하지 않는지 검사한다.
- [공시 해석 저장 3건](../backend/src/test/java/com/ssafy/enterprise/company/DisclosureInterpretationStoreTests.java)은 H2와 MyBatis로 최초 성공 결과 보존, 기업·접수번호·모델·프롬프트 버전·근거별 재사용 조건, 손상된 저장 행 거부를 검증한다. 실제 MySQL 저장과 재시작은 아래 별도 점검에서 확인했다.
- [선택한 공시의 근거 4건](../backend/src/test/java/com/ssafy/enterprise/company/GuideDisclosureEvidenceTest.java)은 서버가 확인한 공시 순서와 제목을 보존하고, 선택하지 않은 보고서의 인용을 섞지 않는지 검사한다. 비교가 실패하면 확인된 제목만 유지한다.
- [PDF API](../backend/src/test/java/com/ssafy/enterprise/document/DocumentApiTest.java)는 `GET /api/documents/{id}/content`에서 비로그인 401, 다른 회원·없는 문서 404, 본인 재로그인 후 원본 바이트와 `Cache-Control: no-store`를 검사한다. [파일 검증 2건](../backend/src/test/java/com/ssafy/enterprise/document/DocumentFileServiceTests.java)은 저장소 밖 경로와 손상·용량 초과 파일을 거부하는지 확인한다.
- [지원 건 API 4건](../backend/src/test/java/com/ssafy/enterprise/application/ApplicationApiTest.java)은 H2와 MockMvc에서 복수 공시·키워드·최근 이슈를 버전별로 저장하고 같은 PDF를 다시 연결하는 과정을 검사한다. 다른 회원의 문서 사용, 동시 수정 충돌, 변경 사유도 확인한다.
- [저장 입력 기반 가이드 8건](../backend/src/test/java/com/ssafy/enterprise/application/ApplicationGuideControllerTest.java)은 다른 회원의 지원 건으로 외부 조회를 시도하지 않는지, 입력이 바뀌면 저장을 막는지, 본인의 동일 결과를 모델 호출 없이 다시 읽는지 확인한다. `forceRegenerate`를 생략하거나 `false`로 보내면 같은 결과를 재사용하고, `true`이면 기존 가이드를 유지하면서 새 가이드를 추가한다. [생성 서비스](../backend/src/test/java/com/ssafy/enterprise/guide/ai/GuideGenerationServiceTests.java)는 공시 근거와 지원자의 메모를 분리해서 전달하고 생성 입력을 바꾸면 재사용 기준도 달라지는지 검사한다.
- [응답 해석](../backend/src/test/java/com/ssafy/enterprise/guide/ai/GuideAiResultParserTests.java)과 [참조 검증](../backend/src/test/java/com/ssafy/enterprise/guide/ai/GuideResultValidatorTests.java)은 알 수 없는 문장 종류, 수정 이유 누락, 잘못된 경험 ID와 다른 경험의 PDF 인용을 거부한다. [문장 검증 3건](../backend/src/test/java/com/ssafy/enterprise/guide/ai/WritingSuggestionVerifierTest.java)은 인용한 쪽의 실제 문구, 출처가 없는 수치와 단위, 첫 쪽의 모의 자료 표시가 다음 쪽에도 적용되는지 확인한다.
- [MySQL 저장 7건](../backend/src/test/java/com/ssafy/enterprise/guide/persistence/GuidePersistenceMySqlTests.java)은 실제 JSON 컬럼, 완료 시각, 고유 ID, 생성 도중 지원 건 삭제 등을 확인한다. [가이드 HTTP 5건](../backend/src/test/java/com/ssafy/enterprise/guide/api/GuideApiIntegrationTests.java)은 임의 포트에서 Spring 서버를 띄우고 로컬 모의 AI 응답을 사용한다. 201 응답 후 저장 행을 대조하며, 잘못된 결과에는 502를 반환하고 저장하지 않는지 검사한다.

### 이전 검증 기록 · 모의 자료의 1인칭 문장

모의 포트폴리오에 근거한 “저는 응답 시간을 개선했습니다.”가 실제 지원자의 경험처럼 제안되는 사례에서 테스트가 실패했다. 한글 ‘저는’ 뒤의 단어 경계를 정규식이 인식하지 못했다. [문장 검사 코드](../backend/src/main/java/com/ssafy/enterprise/guide/ai/WritingSuggestionVerifier.java)에서 유니코드 단어 경계(`(?U)`)를 적용했다. 같은 테스트에서 모의 자료의 1인칭 주장과 수치가 담긴 문장을 제외하고 허용한 제안에는 `[가상 사례]`를 붙이는지 확인했다. 수정 후 [TEAM-JJ 백엔드 커밋](https://github.com/jaeyoon3/final_project/commit/3e5b887a1214683885f0293040d2a7c4211caada)에서 당시 전체 271건을 다시 실행해 모두 통과했다. 이 사례는 이번 276건에도 포함된다.

## 이전 별도 검증 · LG CNS 지원 가이드 실제 생성

LG CNS 공시를 사용한 두 지원 건에서 **GMS `gpt-6.1-sol`을 총 3회 호출했다.** 채용 공고와 2쪽짜리 포트폴리오는 실습용이다. 두 지원 건에 같은 PDF를 연결했다. 실제 요청과 아래의 Vue 점검은 백엔드 자동 테스트 건수에서 제외했다.

| 직무와 요청 | 지원 건의 참고 공시 | 확인한 결과 |
| --- | ---: | --- |
| IT 백엔드 · 최초 분석 | 5건 | 기업 이슈 1건, 추천 경험 1건, 면접 질문 4개를 받았다. PDF 인용 6개 모두 1쪽에서 확인했다. |
| IT 백엔드 · 같은 자료로 다시 분석 | 5건 | 기존 가이드를 유지하고 같은 지원 버전에 새 분석을 추가했다. |
| 클라우드 백엔드 · 문장 추천 | 3건 | 클라우드 자원 할당 API 공고에 맞춘 문장 제안을 확인했다. |

공시 수는 지원자가 선택한 자료의 수다. 인용은 PDF에서 확인한 문구를 센다. 이 결과만으로 모든 공시 본문이 인용됐거나 모든 답변이 정확하다고 판단할 수는 없다.

1. [서버 설정](quickstart.md)과 [지원 준비·기존 PDF 선택](43-application.md)에 따라 지원 건을 저장한다. 연결한 PDF가 여러 개라면 분석할 문서 한 개를 고른다.
2. `POST /api/v1/applications/{id}/guides/from-saved`에 최신 `expectedRevision`과 선택한 `documentId`를 보낸다. 생성한 결과는 `guideId`로 구분한다.
3. 저장본은 `GET /api/v1/guides/{guideId}`로 다시 읽는다. 이 조회에는 GMS 호출이 없다. 같은 입력으로 새 결과가 필요하면 [재분석 확인](44-sol-guide.md) 후 생성 요청에 `"forceRegenerate": true`를 추가한다. 새 분석에는 크레딧이 든다.

## LG CNS 공시 해석 별도 점검

이전 공시 해석 실험은 위의 지원 가이드 3회와 별도다. LG CNS의 [반기보고서](https://dart.fss.or.kr/dsaf001/main.do?rcpNo=20260814002448)와 [분기보고서](https://dart.fss.or.kr/dsaf001/main.do?rcpNo=20261116001319)를 선택하고 같은 기업·연도·접수번호 쌍으로 `/api/v1/companies/{companyId}/disclosures/changes/interpret`를 확인했다.

| 확인한 동작 | 관찰한 결과 |
| --- | --- |
| 저장된 해석이 없을 때 GET | 204. 모델을 호출하지 않았다. |
| 로그인 없이 POST | 401. 해석을 생성하지 않았다. |
| 현재 비교와 다른 접수번호 쌍으로 요청 | 409. 화면의 비교 대상을 갱신해야 한다. |
| 로그인한 사용자가 해석을 요청 | GMS `gpt-6-luna`를 1회 호출해 해석과 질문 3쌍을 받았다. |
| 다른 회원으로 같은 결과 확인 | 200. 저장된 공통 해석을 재사용했다. |
| 같은 MySQL을 유지하고 Spring 서버를 다시 시작한 뒤 재조회 | 200. 공통 해석을 다시 읽었고 저장 행은 재시작 전후 모두 1개였다. |

이 사례에서는 조회와 재사용으로 추가 생성이 발생하지 않았다. 실제 차감 크레딧이나 해석의 정확도는 측정하지 않았다.

## 프론트엔드와 공시 수집 도구

[계정 변경 커밋](https://github.com/jaeyoon3/final_project/commit/19873f2654392393fbfe12fa13fbce0f27ec5752)은 별도 폴더에서 프론트엔드 테스트 142건과 일반·Pages 빌드를 확인했다. 아래는 홈까지 반영한 결과다.

| 검사 | 확인한 결과 | 실행 시간 |
| --- | --- | ---: |
| `npm test` | 144건 통과, 실패·취소·건너뜀 0건 | 약 0.950초 |
| `npm run build` | 일반 서비스 빌드 성공 | 7.19초 |
| `npm run build:pages` | 정적 시연용 Pages 빌드 성공 | 6.63초 |
| 공시 수집 도구 오프라인 테스트 | 18건 통과 | 0.056초 |

계정·마이페이지 변경 전에는 프론트엔드 133건이 통과했다. 이번에는 [계정 테스트](../frontend/tests/account.test.js)에 8건과 [한국 시간 변환](../frontend/tests/updates.test.js) 1건, [홈 집계](../frontend/tests/market.test.js) 2건을 더했다. 전체 집계와 관심 기업 합계 분리, 대기·실패·0건 구별, 일부 기간 및 365일 저장본을 확인했다. 모의 서버 응답과 시계를 사용해 다음 동작을 확인했다.

- **복원과 연장**　같은 탭에서 새로고침하면 남은 시간을 유지한다. 직접 연장했을 때만 토큰을 교체한다. 교체 전후에 이전 토큰의 401 응답이 도착해도 유효한 새 로그인이 풀리지 않는다.
- **요청 순서**　연장 중 중복 요청을 차단한다. 로그아웃이나 다른 회원 로그인 뒤에 도착한 이전 연장·비밀번호 변경 응답은 현재 계정을 바꾸지 않는다.
- **내 정보 수정**　이름을 검증한 후 `PATCH /api/users/me`를 보내고 서버에서 프로필을 다시 읽는다. 현재 비밀번호가 틀리면 로그인을 유지하고, 변경에 성공하면 이 탭의 로그인 정보를 지운다.

기존 검사에는 같은 이름의 PDF를 바이트 단위로 대조하고, 계정을 바꾸면 이전 회원의 PDF 처리를 멈추는 동작이 포함된다. 지원 건·버전·문서가 일치할 때만 저장한 분석을 다시 열고, 다른 문서나 다른 쪽의 문구에는 원문 확인 표시를 붙이지 않는지도 검사했다.

공시 도구의 [과거 공시 11건](../frontend/tools/test_history.py)과 [OpenDART 보관 7건](../frontend/tools/test_opendart.py)은 별도 오프라인 실행 기록이다. 누락된 페이지와 실제 0건 구분, 접수번호 중복, 날짜·총계 불일치, 중간 실패 시 마지막 정상 보관본 보존을 확인했다. 외부 서버의 실시간 응답은 이 검사에서 사용하지 않았다.

위 검사를 재현하려면 저장소 루트에서 다음 명령을 실행한다.

```powershell
Set-Location frontend
npm ci
npm test
npm run build
npm run build:pages
python -m unittest discover -s tools
```

## 자동 테스트 재현

JDK 21을 준비하고 저장소 루트에서 `backend`로 이동한다. 아래 명령은 PowerShell 기준이다. macOS와 Linux에서는 `.\gradlew.bat` 대신 `./gradlew`를 사용한다.

### 1. MySQL 설정 없이 확인

`GUIDE_MYSQL_TEST_URL`과 `GUIDE_API_MYSQL_TEST_URL`이 설정되지 않은 새 터미널에서 실행한다. 첫 Gradle 실행에는 의존성 다운로드가 필요할 수 있다.

```powershell
Set-Location backend
.\gradlew.bat --console=plain --rerun-tasks test compileTeamDevJava
```

성공 기준은 **264건 통과, 12건 건너뜀**이다. `compileTeamDevJava`는 팀 실행용 소스의 컴파일만 확인한다. 서버와 샘플 데이터 검사는 아래 `teamStart` 절차에서 진행한다.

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

전체 실행은 `build/reports/tests/test/index.html`과 `build/test-results/test/TEST-*.xml`에서 **276건, 실패·오류·건너뜀 각 0건**을 확인한다. `BUILD SUCCESSFUL`만으로는 MySQL 검사 실행 여부를 알 수 없다. 두 클래스만 재검사할 때는 같은 환경에서 다음 명령을 실행하고 `integrationTest` 결과에서 7건과 5건을 확인한다.

```powershell
.\gradlew.bat integrationTest --rerun-tasks --tests '*GuidePersistenceMySqlTests' --tests '*GuideApiIntegrationTests'
```

## 통합 당시 별도 실행한 시나리오

다음 두 점검은 A·B·C·D 통합 당시에 성공했다. 이후 A의 지분공시 제외 처리 등이 변경됐다. 아래 점검은 JUnit 276건의 집계에서 제외했다.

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
