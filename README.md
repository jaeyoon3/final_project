# 커리어숲

지원자가 올린 PDF의 경험을 지원 기업의 공시와 연결해 자기소개서 소재와 면접 질문을 찾는 취업 지원 플랫폼입니다. 예를 들어 삼성전자 보고서에서 **서버 SSD가 개발에서 양산으로 바뀐 근거**를 찾고, 지원자가 직접 개선한 API의 응답시간을 어떤 측정 조건과 함께 설명할지 준비합니다.

[**프로젝트 명세와 남은 작업**](PROJECT_SPEC.md) · [실행 안내](docs/quickstart.md) · [기능별 캡처](docs/features.md) · [테스트 241건](docs/test-results.md) · [검증 재현](docs/verification.md) · [최적화](docs/optimization.md) · [이전 브랜치 기록](docs/history.md)

| 통합 백엔드 | 검증 환경 | 최근 실행 결과 |
| --- | --- | --- |
| [`fedfcca`](https://github.com/jaeyoon3/final_project/commit/fedfcca72763474046858ccf10fe603fd8eccb1e) · 2026-12-21 | JDK 21 · Spring Boot · MyBatis · MySQL 8.0.37 | **241/241 통과** · 실패 0 · 오류 0 · 건너뜀 0 |

`master`에는 A·B·C·D 백엔드와 검증 문서가 있습니다. 로컬에서 직접 실행할 화면은 Swagger입니다. 아래 커리어숲 화면은 별도 Vue 클라이언트의 시연 기록입니다.

| 삼성전자 JOB초(草)와 최근 정기보고서 | 지원 직무와 모의 포트폴리오를 연결한 예시 |
| --- | --- |
| [![삼성전자 지분공시 제외 65건과 보고서 변화](docs/screens/92-jobcho.jpg)](docs/screens/92-jobcho.jpg) | [![IT 백엔드 직무에 맞춘 포트폴리오 2쪽의 근거](docs/screens/96-portfolio.jpg)](docs/screens/96-portfolio.jpg) |

## 공시 해석과 면접 준비

[주제별 화면](docs/topic-selection.md)에서 여러 행을 열어 공시 문장을 함께 읽을 수 있습니다. 같은 행을 다시 누르면 해당 설명만 닫힙니다. [공통 해석과 ERD](docs/shared-interpretation.md)에는 버튼을 눌러 만든 해석을 다른 사용자가 비용 없이 다시 읽는 과정, 저장 기준과 한계를 정리했습니다. 신규 환경은 [009 SQL](backend/db/009-disclosure-interpretations.sql)을 포함합니다. 기존 수동 환경도 적용 여부를 확인해 주세요.

[![LG CNS의 세 가지 원문을 함께 펼친 화면](docs/screens/161-topics-all.jpg)](docs/topic-selection.md)

## LG CNS 지원 준비 시연

[LG CNS 공시와 IT 백엔드 지원 가이드](docs/lg-cns.md)에서 비교가 비었던 원인과 수정 전후 화면을 볼 수 있습니다. 두 보고서의 연구개발 항목에서 문구 변경 2건, 추가 4건, 누락 1건을 확인했습니다. 최신 보고서에 적힌 주요 주제와 공시 내용의 변화를 구분했습니다.

[보고서 비교 기준과 API 비용](docs/comparison-strategy.md)에서 정기보고서 간 비교 범위와 OpenDART 요청량, 개인화 비용 관리 방안을 확인할 수 있습니다.

[![LG CNS 보고서 변화와 GPUaaS 근거](docs/screens/152-lg-live.jpg)](docs/lg-cns.md)

## 최근 시연과 문제 해결

[와이어프레임·기능 흐름·장애 복구·면접 대본](docs/flows.md)에서 화면별 동작과 근거를 확인할 수 있습니다. 365일 집계와 목록은 개발 PC에 보관했습니다. 공시 원본과 개인 환경 파일은 배포하지 않습니다.

| 관심 기업 세 곳 중 두 곳을 선택한 JOB초 | 삼성전자 정기보고서에 새로 나온 문구 |
| --- | --- |
| [![선택한 삼성전자와 NAVER의 접수 공시](docs/screens/144-two.jpg)](docs/screens/144-two.jpg) | [![클라우드 AI 에이전트 관련 원문 대조](docs/screens/140-added.jpg)](docs/screens/140-added.jpg) |

3월 31일은 지분 공시를 거르기 전 6,006건이라 기존 상한을 넘었습니다. 날짜별 원본 한도를 10,000건으로 조정한 후 4,679건을 확인했습니다. [마지막 468페이지의 공시 9건](docs/screens/136-march-last.jpg)까지 검증했습니다.

## 처음 실행하기

Git, **JDK 21**과 실행 중인 **로컬 MySQL**을 준비합니다. 기본 접속은 `127.0.0.1:3306`, 기본 계정은 `root`입니다. 첫 실행은 Gradle 의존성을 내려받고 개발용 DB `career_team_dev`에 연습 기업과 공시 XML을 준비합니다. 이 과정에는 외부 API 키가 필요 없습니다.

```sh
git clone --branch master --single-branch https://github.com/jaeyoon3/final_project.git
cd final_project/backend
```

| 환경 | `backend`에서 실행 |
| --- | --- |
| Windows PowerShell | `.\gradlew.bat --console=plain teamStart` |
| macOS · Linux | `./gradlew --console=plain teamStart` |

MySQL에 암호가 있으면 [터미널에서 암호를 숨겨 입력하는 방법](docs/quickstart.md#2-서버-실행)으로 실행합니다. `TEAM_DB_USER`, `TEAM_DB_PORT`, `TEAM_HTTP_PORT`로 계정과 포트를 변경할 수 있습니다. `teamStart`는 로컬 `.env` 파일을 자동으로 읽지 않습니다.

1. 터미널에 **검증 통과**가 표시되면 [Swagger UI](http://127.0.0.1:18196/swagger-ui/index.html)를 엽니다. 다른 포트를 지정했다면 터미널의 링크를 사용합니다.
2. `GET /api/v1/companies`에서 **Try it out**을 누르고 `keyword`에 **팀연습전자**를 입력한 뒤 **Execute**를 누릅니다. 응답의 `items`에서 `companyId`를 복사합니다.
3. `GET /api/v1/companies/{companyId}`에 방금 받은 ID를 넣습니다. `TEAM-DEMO-0001`을 확인하고 터미널의 **공시 원문** 링크에서 XML을 엽니다.
4. `GET /api/v1/companies/scroll`에 같은 검색어와 `size=1`을 넣습니다. 샘플 한 곳만 있으면 `hasNext=false`, `nextCursor=null`입니다. 서버를 종료하려면 `Ctrl+C`를 누릅니다.

[회원 가입부터 PDF 업로드·지원 건 생성까지](docs/quickstart.md#4-회원pdf지원-건-체험) · [실기업 적재와 외부 키 설정](docs/quickstart.md#5-실제-데이터와-ai가-필요한-경우) · [연결 오류·권한·포트 진단](docs/quickstart.md#6-막힐-때-확인할-곳)

## 지원 가이드를 만드는 과정

| 기능 | 주요 동작 | 확인할 자료 |
| --- | --- | --- |
| **A · 기업과 공시** | 기업명 또는 DART 고유번호로 법인을 식별하고 공시·재무·분석 버전을 조회합니다. JOB초는 접수일 기준으로 집계합니다. | [기업 API](backend/docs/company-data/README.md) · [검색 이어보기](backend/docs/integration/company-search-cursor.md) |
| **B · 인증과 문서** | 회원 인증 후 PDF를 등록합니다. 서버가 소유권과 PDF 구조를 확인해 원본을 보관합니다. 시연 화면은 브라우저에서 페이지별 텍스트를 읽습니다. | [계정 복구](backend/docs/password-reset.md) · [PDF 보관 경로](backend/docs/integration/pdf-storage.md) |
| **C · 지원 건과 이력** | 기업, 직무, 공고와 본인 문서 1~3개를 묶습니다. 수정 충돌과 공고·문서의 변경 사유를 따로 확인합니다. | [요청 JSON과 상태 코드](backend/docs/application-api.md) · [Swagger 캡처](docs/screens/99-applications.jpg) |
| **D · AI 가이드** | 저장한 지원 건에서 연결 문서 한 개와 공시 근거를 선택해 가이드를 만듭니다. 인용과 입력 버전을 확인하고 저장합니다. | [가이드 계약](backend/docs/guide-contract.md) · [저장 구조](backend/docs/guide-storage.md) · [GMS 검증 기록](backend/docs/integration/guide-http.md) |

**기본 서버와 외부 연동**　팀 실행에서는 샘플과 저장본을 확인합니다. 실기업 검색에는 법인 적재가 필요하고 공시 갱신에는 `OPENDART_API_KEY`가 필요합니다. 서버 AI 생성은 `guide-api` 프로필과 `GMS_API_KEY`를 사용합니다. 외부 호출에는 비용이 들 수 있으므로 실습에는 공개 가능한 모의 문서를 사용하세요.

**저장 후 다시 열기**　`POST /api/v1/applications`로 받은 지원 건의 ID와 최신 `revision`을 사용해 `POST /api/v1/applications/{id}/guides/from-saved`를 호출합니다. 응답의 `guideId`로 `GET /api/v1/guides/{guideId}`를 호출하면 모델을 다시 호출하지 않고 저장된 결과를 읽습니다. [가이드 API 명세](backend/docs/api-spec.md)

## 테스트 결과

[테스트 클래스별 결과와 기존 실행 화면](docs/test-results.md)

| 검증 | 결과 | 확인한 경계 조건 |
| --- | ---: | --- |
| A 기업·공시 | 71/71 | 동명 법인, 커서 중복, 지분공시 중복 차감, 비교 원문 부족 |
| B 인증·문서 | 12/12 | 타인 문서, 계정 연결, 비밀번호 재설정 링크 재사용 |
| C 지원 건 | 4/4 | 문서 ID 비교, 수정 충돌, 생성 도중 입력 변경 |
| D 가이드 | 139/139 | PDF 원본, JSON 및 인용 검증, MySQL 저장과 HTTP 재조회 |
| Spring 기동 | 1/1 | 테스트 프로필에서 애플리케이션 기동 |

단위 150건과 통합 91건을 한 번씩 집계했습니다. `backend`에서 Windows는 `.\gradlew.bat test compileTeamDevJava`, macOS·Linux는 `./gradlew test compileTeamDevJava`로 실행합니다. **MySQL 테스트 설정이 없으면 12건이 건너뛰어집니다.** 이 경우 229건 통과가 정상입니다. [빈 테스트 DB 두 개로 전체 실행하기](docs/verification.md) · [36개 클래스와 241개 개별 결과](docs/test-results.md)

실제 MySQL을 사용한 12건은 가이드 HTTP 5건과 저장 7건입니다. 자동 검증에는 모의 모델 응답을 썼습니다. [통합 당시 두 회원과 PDF 두 개로 확인한 권한·버전·삭제 흐름](docs/verification.md#통합-당시-별도-실행한-시나리오)은 이 숫자에서 제외했습니다.

## 최적화와 문제 해결

| 문제 | 적용한 방법과 확인 결과 |
| --- | --- |
| 첫 페이지 조회 후 새 법인이 앞에 들어오면 다음 페이지에서 같은 기업이 보임 | 마지막 기업명과 ID를 커서로 사용했습니다. ID 71을 본 뒤 앞에 74를 넣었을 때 이어보기는 72, 73을 반환했습니다. [변경 전후 Swagger 8장](backend/docs/integration/company-search-cursor.md#수정-전후-swagger-비교) |
| 검색어에 따라 전체 건수 조회 비용이 달라짐 | 법인 120,258곳을 사용한 기존 실험에서 ‘삼성전자’ 단일 요청의 첫 페이지 p95는 181.63 → 46.52ms였습니다. ‘전’의 동시 작업자 4명 재측정은 51.98 → 66.94ms였습니다. 페이지 이동과 연속 탐색 API를 모두 유지합니다. [측정 조건과 원자료](backend/docs/integration/company-scroll-performance.md) |
| 연간 공시를 한꺼번에 요청하면 대기 시간이 길어짐 | 날짜별 집계와 일별 목록을 분리합니다. 최대 28일씩 불러오고 오늘은 10분, 지난날은 24시간 재사용합니다. 실패한 날짜는 미확인으로 둡니다. [공시 호출량과 캐시](docs/optimization.md) |
| 저장 직후에도 문서가 바뀌었다고 표시됨 | JSON 역직렬화 후 숫자 표현이 달라지는 문제를 확인했습니다. 문서 ID를 숫자 값으로 비교하고 공고만 수정할 때 문서 변경 사유가 생기지 않는지 검사했습니다. [회귀 테스트](docs/screens/101-application-test.jpg) |

[전체 최적화 기록](docs/optimization.md) · [성능 테스트 재현](backend/tests/performance/README.md) · [성능 그래프](backend/docs/integration/test-captures/company-scroll-http-p95.png)

## 기존 브랜치와 자료

| 기록 | 포함된 내용 |
| --- | --- |
| [이전 README 통합 보관본](docs/history.md) | 팀 실행과 재기동, 검색 실험, PDF 기본·지정 경로, 실제 GMS 생성·재조회, 개별 테스트 150건과 기업 데이터 회귀 6건 |
| [팀 QuickStart](https://github.com/jaeyoon3/final_project/blob/0c6389b59810b558d97813407cf02eaffb9ec786/README.md) · [기업 검색 이어보기](https://github.com/jaeyoon3/final_project/blob/0f9124c88980700c2797625fcdc132028db8d25a/README.md) | 당시 150건과 154건의 검증 기준 및 실행기 원본 |
| [기능별 캡처 모음](docs/features.md) · [기존 통합 자료](backend/docs/integration/README.md) | 최신 시연·Gradle 결과와 기존 Swagger·PDF·AI 증빙을 구분해 열람 |
| [백엔드 개발 문서](backend/README.md) · [DB 스키마와 변경 SQL](backend/db) | 개발 환경, 상세 명령, 데이터 모델과 마이그레이션 |
