# JOB초투성이 · TEAM-JJ

**잡초투성이**라고 읽습니다. 기업 공시가 쌓일수록 공시 달력 **JOB초(草)**의 초록색이 짙어집니다.

지금 지원하려는 기업에는 어떤 이슈가 있을까요? 여러 기업의 새 공시를 **JOB초** 달력에 모아 보고, 관심 있는 이슈와 내 PDF의 경험을 연결해 자기소개서와 면접을 준비할 수 있습니다. [삼성전자 모의 지원 사례](docs/72-issue-guide.md)에서는 저장공간 수요가 늘었다는 공시를 읽은 뒤, 검색 결과의 중복을 줄인 경험을 어떻게 설명할지 살펴봅니다.

[**프로젝트 명세와 남은 작업**](PROJECT_SPEC.md) · [실행 안내](docs/quickstart.md) · [기능별 캡처](docs/features.md) · [테스트 결과](#테스트-결과) · [검증 재현](docs/verification.md) · [최적화](docs/optimization.md) · [이전 브랜치 기록](docs/history.md)

[기업 이슈별 면접 질문과 자기소개서·이력서 첨삭](docs/72-issue-guide.md) · [정기 공시 수집과 복구](docs/70-disclosure-batch.md) · [실제 공시 검증과 트러블슈팅](docs/68-ai-disclosures.md)

| 제출처 | 용도 | 자료 |
| --- | --- | --- |
| EduSSAFY | 현장 발표 | [발표 자료 14장](https://chatgpt.com/space/page_101776f30088819188a017e090120635) · [6분 대본과 질의응답](docs/69-presentation.md) |
| GitLab | 프로젝트 결과보고서 | [프로젝트 결과보고서 80쪽](https://chatgpt.com/space/page_01a36b3e9f708191a6f3b705c6af99f4) · [목차와 근거](docs/71-project-report.md) · [화면 359장](docs/74-view-catalog.md) |

6분 발표를 마치고 14장에서 실제 서비스 시연으로 전환합니다. [카카오뱅크 시연 입력 자료와 PDF](docs/73-kakaobank-demo.md)를 준비하고, 현장에서 분석을 실행합니다. 데모와 기능별 상세 설명은 발표 시간에서 제외합니다.

| 통합 백엔드 | 검증 환경 | 최근 실행 결과 |
| --- | --- | --- |
| [TEAM-JJ · v0.35 기업 이슈별 개인 가이드](docs/72-issue-guide.md) · 2026-12-23 | Spring Boot · MyBatis · MySQL 8.0.37 | **434/434 통과** · 실패 0 · 오류 0 · 건너뜀 0 |
| [TEAM-JJ · v0.34 검증](docs/daily/2026-12-23.md) · 2026-12-23 | Spring Batch 6.1 · MySQL 8.0.37 | **415/415 통과** · 실패 0 · 오류 0 · 건너뜀 0 |
| [TEAM-JJ · AI 변화 감지와 공시 분석](docs/68-ai-disclosures.md) · 2026-12-22 | Spring Boot · MyBatis · MySQL | **401/401 통과** · 실패 0 · 오류 0 · 건너뜀 0 |
| [TEAM-JJ · 직무 연결과 원문 복구](docs/67-common-career-evidence.md) · 2026-12-22 | Spring Boot · MyBatis · MySQL | **358/358 통과** · 실패 0 · 오류 0 · 건너뜀 0 |
| [TEAM-JJ · 일별 저장과 공통 비교](docs/66-disclosure-archive.md) · 2026-12-22 | Spring Boot · MyBatis · MySQL | **351/351 통과** · 실패 0 · 오류 0 · 건너뜀 0 |
| [TEAM-JJ · 인증·마이페이지 검증](docs/verification.md) · 2026-12-21 | JDK 21 · Spring Boot · MyBatis · MySQL 8.0.37 | **276/276 통과** · 실패 0 · 오류 0 · 건너뜀 0 |

## TEAM-JJ에서 시작하기

[서버](backend/)와 [웹 화면](frontend/)을 같은 브랜치에서 실행합니다. [작업 기록](docs/44-sol-guide.md)과 [전체 명세](PROJECT_SPEC.md)에서 실제 동작과 남은 과제를 확인할 수 있습니다.

| 경로 | 실행 방법 |
| --- | --- |
| [backend/](backend/README.md) | JDK 21과 MySQL 8을 준비한 뒤 Windows에서 `.\gradlew.bat teamStart` 실행. [Swagger](http://127.0.0.1:18196/swagger-ui/index.html)에서 API 확인 |
| [frontend/](frontend/README.md) | 두 번째 터미널에서 `cd frontend`, `npm ci`, `npm run dev` 순으로 실행. [웹 화면](http://localhost:5173/) 열기 |
| [docs/](docs/features.md) | 기능별 캡처, API 사용법, 재현 절차, 테스트 결과와 면접 답변 |

처음 받는 경우 아래의 복제 명령부터 실행하세요. 실제 OpenDART와 GMS를 연결하려면 [서버 프로필과 키 설정](docs/quickstart.md#5-실제-데이터와-ai가-필요한-경우)을 따릅니다. 모의 PDF는 [자기소개서](frontend/public/examples/cover-letter.pdf)와 [포트폴리오](frontend/public/examples/portfolio.pdf)를 사용하세요.

Vue 자동 테스트 325건과 일반 빌드, Pages 빌드가 통과했습니다. [실행 결과와 재현 방법](docs/verification.md)

## 홈에서 기업 탐색 시작하기

[![최근 365일 공시와 기업 탐색하기 버튼](docs/screens/job-grass-home.png)](docs/47-home.md)

홈과 **기업 탐색**은 같은 전체 기업 집계를 사용합니다. 위 화면은 2026년 12월 21일 15시 55분에 저장한 OpenDART 집계 174,245건으로 재현했습니다. [모바일 홈](docs/screens/job-grass-home-mobile.png) · [다크 모드](docs/screens/job-grass-explore-dark.png) · [관심 기업 예시](docs/screens/job-grass-favorites.png) [JOB초와 공시 목록](docs/screens/job-grass-explore.png) · [로그인과 마이페이지](docs/46-account.md)

## 내 공시와 PDF로 지원 준비하기

아래 기능별 검증 화면은 테스트 당시 촬영한 자료입니다. 일부 화면에는 이전 서비스 이름이 표시됩니다.

1. Vue 화면에서 기업을 고르고 **지원 준비**를 누릅니다. 로그인하지 않았다면 로그인 창이 열리고, 인증을 마치면 같은 기업에서 작성을 이어갑니다.
2. **참고 공시**는 기본 **3개**입니다. **5개**나 **10개**로 바꾸거나, **자세히 보기**에서 공시를 직접 고르고 키워드와 최근 이슈를 수정할 수 있습니다.
3. **보관함에서 선택**을 열어 이름으로 검색한 뒤 **선택 완료**를 누르세요. **새 PDF 추가** 옆에 최대 10MB·20쪽 제한이 표시됩니다. 텍스트 PDF를 하나씩 추가하면 보관함에 저장됩니다. **지원 저장**으로 문서 1~3개와 직무·공고 본문·공시를 함께 저장합니다.
4. 여러 문서를 첨부하면 목록에서 **분석용** 파일을 지정하세요. **AI 분석**을 누르면 선택한 PDF 한 개와 지원 정보를 GMS로 보내며 크레딧을 사용합니다. 결과가 나올 때까지 경과 시간과 분석 자료를 볼 수 있습니다. 자기소개서·이력서 문장 제안이 있으면 수정 이유와 PDF 해당 쪽의 인용을 대조하세요.
5. 상단 **내 지원 가이드**에서 지원 건과 분석 회차를 골라 **저장된 분석 보기**를 누릅니다. 재조회에는 추가 비용이 들지 않습니다. 같은 자료로 새 결과를 원할 때만 **다시 분석**에서 크레딧 사용을 확인합니다. 기존 결과도 이력에 남습니다.

[지원 준비 화면과 테스트](docs/56-preparation.md) · [지원 준비와 PDF 다시 사용](docs/43-application.md) · [SOL 가이드 생성과 저장본 조회](docs/44-sol-guide.md) · [Swagger 요청 예시](docs/quickstart.md#4-회원pdf지원-건-체험)

| AI 분석 중 경과 시간과 참고 자료 | LG씨엔에스 2차 분석과 당시 공고 본문 |
| --- | --- |
| [![결과 영역에 스켈레톤을 표시하고 분석 자료를 유지한 화면](docs/screens/177-guide-skeleton.jpg)](docs/screens/177-guide-skeleton.jpg) | [![분석 이력과 지원 수정, 다시 분석 버튼을 제공하는 내 지원 가이드](docs/screens/180-guide-history.jpg)](docs/screens/180-guide-history.jpg) |

| 삼성전자 JOB초(草)와 최근 정기보고서 | 초기 연습 화면에서 지원 직무와 모의 포트폴리오를 연결한 예시 |
| --- | --- |
| [![삼성전자 지분공시 제외 65건과 보고서 변화](docs/screens/92-jobcho.jpg)](docs/screens/92-jobcho.jpg) | [![IT 백엔드 직무에 맞춘 포트폴리오 2쪽의 근거](docs/screens/96-portfolio.jpg)](docs/screens/96-portfolio.jpg) |

## 공시 해석과 면접 준비

**v0.33 · 공시 정기 수집**　[수집 옵션과 복구 절차](docs/70-disclosure-batch.md)를 적용하면 한국 시간 매일 01시 전날 목록을 저장하고, 일요일에 최근 9일과 변경 기업을 확인합니다. 기본값은 꺼짐입니다. 야간에는 GMS를 사용하지 않습니다. [실행 이력과 기업별 대기열 ERD](backend/docs/company-data/erd-disclosure-batch.svg)

**v0.32 · 기업 상세에서 AI 사용하기**　[실제 화면과 예스24 오류 복구](docs/68-ai-disclosures.md)에서 입력 범위와 테스트 결과를 확인하세요. 기업 상세에서 기존 감지 결과를, 공시 분석 주제를 고르면 해당 주제의 저장 결과를 조회합니다. 새 분석은 로그인 후 직접 요청할 때만 GMS를 사용합니다. 공시 분석에는 개인 PDF를 보내지 않습니다.

| 어떤 점이 궁금한가요? | 기업 상세에서 선택할 기능 |
| --- | --- |
| 표시된 변화가 어떤 의미인가요? | **AI로 변화 해석**은 자동 비교에서 찾은 근거를 설명합니다. |
| 자동 비교에서 놓친 변화가 있나요? | **AI로 변화 감지**는 직전·기준 정기보고서의 같은 절에서 추가 문구를 대조합니다. 검토를 마치면 **AI 감지 결과**에서 근거를 열어 볼 수 있습니다. |
| 정기보고서가 한 건이거나 기타공시만 있으면요? | **AI로 공시 분석**에서 **사업 내용** 또는 **면접 준비**를 선택합니다. 선택 연도의 최신 정기보고서 최대 1건과 투자·계약·자산양도 등 주요 공시 최대 3건 중 원문 근거를 확인할 수 있는 자료를 사용합니다. |

**v0.31 · 공시와 내 경험 연결**　[화면 5장과 아주스틸 XML 복구](docs/67-common-career-evidence.md)에서 선택한 공시와 지원 자료를 연결하는 기준, 단일 보고서와 비교 미검출의 차이, AI가 실제로 읽는 범위를 확인할 수 있습니다.

**v0.30 · 일별 집계와 공시 목록 복구**　[일별 공시 복구와 갱신 범위](docs/66-disclosure-archive.md)에서 오늘과 과거의 조회 경로, 누락일 수집 명령, 두 갱신 버튼과 비교 규칙을 확인할 수 있습니다. 수동 설치 DB에는 [011 SQL](backend/db/011-disclosure-days.sql)이 필요합니다. v0.33에서 예약 실행을 추가했습니다.

**v0.29 · JOB초 표시 안정화**　[관심 기업 진입과 화면 너비 10종 검증](docs/64-skeleton.md)에서 대기 전후 카드의 위치와 높이를 확인했습니다. 프론트엔드 263건과 두 빌드가 통과했습니다. [4차 AI 심층 비교와 5차 공시 배치](docs/65-ai-batch-review.md)는 당시 설계 검토 기록입니다.

**v0.28 · 화면 전환**　[공통 스켈레톤과 화면 캡처](docs/64-skeleton.md)에 기업 탐색과 연도 변경, 보고서·가이드·문서 조회 동작을 정리했습니다. 프론트엔드 262건과 일반·Pages 빌드가 통과했습니다.

**v0.27 · 정기보고서 자동 비교 저장**　기업 상세에서 보고 기간과 정정 접수본을 확인한 뒤, 같은 입력과 규칙으로 완료한 비교가 있으면 MySQL에서 읽습니다. 서버 재시작 후에도 같은 원문 XML을 다시 내려받지 않아도 됩니다. 공시 목록 확인은 별도로 진행합니다. [현행 ERD와 저장 기준](docs/63-erd.md) · [010 SQL](backend/db/010-disclosure-changes.sql)

[주제별 화면](docs/topic-selection.md)에서 여러 행을 열어 공시 문장을 함께 읽을 수 있습니다. 같은 행을 다시 누르면 해당 설명만 닫힙니다. [공통 해석과 ERD](docs/shared-interpretation.md)에는 버튼을 눌러 만든 해석을 다른 사용자가 비용 없이 다시 읽는 과정, 저장 기준과 한계를 정리했습니다. 신규 환경은 [009 SQL](backend/db/009-disclosure-interpretations.sql)을 포함합니다. 기존 수동 환경도 적용 여부를 확인해 주세요.

[![LG CNS의 세 가지 원문을 함께 펼친 화면](docs/screens/161-topics-all.jpg)](docs/topic-selection.md)

## LG CNS 지원 준비 시연

[LG CNS 공시와 IT 백엔드 지원 가이드](docs/lg-cns.md)에서 비교가 비었던 원인과 수정 전후 화면을 볼 수 있습니다. 두 보고서의 연구개발 항목에서 문구 변경 2건, 추가 4건, 누락 1건을 확인했습니다. 최신 보고서에 적힌 주요 주제와 공시 내용의 변화를 구분했습니다.

[보고서 비교 기준과 API 비용](docs/comparison-strategy.md)에서 정기보고서 간 비교 범위와 OpenDART 요청량, 개인화 비용 관리 방안을 확인할 수 있습니다.

[![LG CNS 보고서 변화와 GPUaaS 근거](docs/screens/152-lg-live.jpg)](docs/lg-cns.md)

## 최근 시연과 문제 해결

[와이어프레임·기능 흐름·장애 복구·면접 대본](docs/flows.md)에서 화면별 동작과 근거를 확인할 수 있습니다. 과거 날짜의 집계와 순서는 개발 PC의 MySQL에 보관합니다. 오늘 접수분은 수시로 확인합니다. 공시 원본과 개인 환경 파일은 배포하지 않습니다.

| 관심 기업 세 곳 중 두 곳을 선택한 JOB초 | 삼성전자 정기보고서에 새로 나온 문구 |
| --- | --- |
| [![선택한 삼성전자와 NAVER의 접수 공시](docs/screens/144-two.jpg)](docs/screens/144-two.jpg) | [![클라우드 AI 에이전트 관련 원문 대조](docs/screens/140-added.jpg)](docs/screens/140-added.jpg) |

3월 31일은 지분 공시를 거르기 전 6,006건이라 기존 상한을 넘었습니다. 날짜별 원본 한도를 10,000건으로 조정한 후 4,679건을 확인했습니다. [마지막 468페이지의 공시 9건](docs/screens/136-march-last.jpg)까지 검증했습니다.

## 처음 실행하기

Git, **JDK 21**과 실행 중인 **로컬 MySQL**을 준비합니다. 기본 접속은 `127.0.0.1:3306`, 기본 계정은 `root`입니다. 첫 실행은 Gradle 의존성을 내려받고 개발용 DB `career_team_dev`에 연습 기업과 공시 XML을 준비합니다. 이 과정에는 외부 API 키가 필요 없습니다.

```sh
git clone --branch TEAM-JJ --single-branch https://github.com/jaeyoon3/final_project.git
cd final_project/backend
```

| 환경 | `backend`에서 실행 |
| --- | --- |
| Windows PowerShell | `.\gradlew.bat --console=plain teamStart` |
| macOS · Linux | `./gradlew --console=plain teamStart` |

MySQL에 암호가 있으면 [터미널에서 암호를 숨겨 입력하는 방법](docs/quickstart.md#2-서버-실행)으로 실행합니다. `TEAM_DB_USER`, `TEAM_DB_PORT`, `TEAM_HTTP_PORT`로 계정과 포트를 변경할 수 있습니다. `teamStart`는 환경 변수에 Google ID가 없을 때 `backend/.env`에서 `GOOGLE_CLIENT_ID`만 읽습니다.

1. 터미널에 **검증 통과**가 표시되면 [Swagger UI](http://127.0.0.1:18196/swagger-ui/index.html)를 엽니다. 다른 포트를 지정했다면 터미널의 링크를 사용합니다.
2. `GET /api/v1/companies`에서 **Try it out**을 누르고 `keyword`에 **팀연습전자**를 입력한 뒤 **Execute**를 누릅니다. 응답의 `items`에서 `companyId`를 복사합니다.
3. `GET /api/v1/companies/{companyId}`에 방금 받은 ID를 넣습니다. `TEAM-DEMO-0001`을 확인하고 터미널의 **공시 원문** 링크에서 XML을 엽니다.
4. `GET /api/v1/companies/scroll`에 같은 검색어와 `size=1`을 넣습니다. 샘플 한 곳만 있으면 `hasNext=false`, `nextCursor=null`입니다. 서버를 종료하려면 `Ctrl+C`를 누릅니다.

[회원 가입부터 PDF 업로드·지원 건 생성까지](docs/quickstart.md#4-회원pdf지원-건-체험) · [실기업 적재와 외부 키 설정](docs/quickstart.md#5-실제-데이터와-ai가-필요한-경우) · [연결 오류·권한·포트 진단](docs/quickstart.md#6-막힐-때-확인할-곳)

## 지원 가이드를 만드는 과정

| 기능 | 주요 동작 | 확인할 자료 |
| --- | --- | --- |
| **A · 기업과 공시** | 기업명 또는 DART 고유번호로 법인을 식별하고 공시·재무·분석 버전을 조회합니다. JOB초는 접수일 기준으로 집계합니다. | [기업 API](backend/docs/company-data/README.md) · [검색 이어보기](backend/docs/integration/company-search-cursor.md) |
| **B · 인증과 문서** | 서버가 PDF 구조를 확인하고 원본을 보관합니다. 본인만 문서 목록과 원본을 읽을 수 있습니다. | [로그인·연장 API](backend/docs/session-and-profile.md) · [계정 복구](backend/docs/password-reset.md) · [PDF 보관 경로](backend/docs/integration/pdf-storage.md) |
| **C · 지원 건과 이력** | 공고와 별도로 공시·키워드·최근 이슈를 버전별로 저장합니다. 직무·공고·연결 문서·참고 자료의 변경 사유를 구분합니다. | [요청 JSON과 상태 코드](backend/docs/application-api.md) · [선택 자료 저장 테이블](backend/db/c-application-context.sql) · [Swagger 캡처](docs/screens/99-applications.jpg) |
| **D · AI 가이드** | 선택한 접수번호를 해당 기업의 공시 목록에서 확인합니다. 확인한 기업 근거와 지원자의 관심사를 구분하고 인용과 입력 버전을 검토합니다. | [가이드 계약](backend/docs/guide-contract.md) · [저장 구조](backend/docs/guide-storage.md) · [GMS 검증 기록](backend/docs/integration/guide-http.md) |

**기본 서버와 외부 연동**　`teamStart`로 샘플과 저장본을 확인합니다. 실기업 검색에는 법인 적재가 필요하고 공시 갱신에는 `OPENDART_API_KEY`가 필요합니다. 서버 AI까지 실행하려면 [설정 순서](docs/quickstart.md#5-실제-데이터와-ai가-필요한-경우)에 따라 같은 DB와 원본 폴더를 사용해 `team-dev,guide-api`로 기동합니다. 서버에서 `GMS_API_KEY`를 설정하고 `GMS_MODEL`과 `AI_MODEL`은 모두 `gpt-6.1-sol`로 지정합니다. 외부 호출에는 비용이 들 수 있으므로 실습에는 공개 가능한 모의 문서를 사용하세요.

**저장과 재분석**　`POST /api/v1/applications/{id}/guides/from-saved`에 최신 `expectedRevision`과 `documentId`를 보냅니다. 같은 조건의 성공본은 재사용합니다. `forceRegenerate=true`를 추가하면 새 분석을 요청합니다. `GET /api/v1/guides/{guideId}`는 해당 회차의 결과와 공고 본문을 읽습니다. 동시 요청을 합치는 범위는 서버 한 대입니다. [가이드 API 명세](backend/docs/api-spec.md)

## 테스트 결과

**12월 23일 · v0.35**　면접 질문과 문장별 수정 이유에 기업 공시의 구절과 PDF 경험을 연결했습니다. 삼성전자 모의 지원에서 두 질문과 두 제안의 근거를 재열람했습니다. [화면과 검증 기록](docs/72-issue-guide.md)

**12월 23일 · v0.34**　JOB초투성이 이름을 화면과 예시 PDF, 비밀번호 재설정, Swagger와 발표 자료에 반영했습니다. 백엔드 415건과 Vue 318건이 모두 통과했습니다. [검증 범위와 재현 조건](docs/daily/2026-12-23.md)

**12월 23일 · v0.33**　백엔드 414건과 Vue 317건이 통과했습니다. [개발 일지](docs/daily/2026-12-23.md)에 강제 종료 후 복구, 중복 실행 차단과 팀 DB 재기동 검증을 기록했습니다.

**12월 22일 · v0.32**　백엔드 401건, 프론트엔드 317건과 일반·Pages 빌드가 통과했습니다. [기업별 화면·DB 대조와 실제 GMS 검증](docs/68-ai-disclosures.md)을 자동 테스트와 구분해 기록했습니다.

**12월 22일 · v0.31**　백엔드 358건, 프론트엔드 282건과 일반·Pages 빌드가 통과했습니다. [29개 기업·연도 조합](docs/67-common-career-evidence.md#테스트와-확인-범위)에서 비교를 완료한 25건은 저장값과 일치했고, 4건은 비교 자료 부족으로 구분했습니다.

**12월 22일 · v0.30**　기업·공시 158건, 인증·문서 26건, 지원 건 12건, 가이드 154건, 기동 1건으로 백엔드 351건이 통과했습니다. 프론트엔드 272건과 일반·Pages 빌드도 통과했습니다. [기업 12곳의 API와 저장 결과](docs/66-disclosure-archive.md#v030-최종-검증)에서 직전 대비 변화, 확대 비교, 미검출 사례를 확인할 수 있습니다.

### 12월 21일 검증 기록

[테스트 클래스별 결과와 기존 실행 화면](docs/test-results.md)

| 검증 | 결과 | 확인한 경계 조건 |
| --- | ---: | --- |
| A 기업·공시 | 90/90 | 동명 법인, 커서 중복, 지분공시 중복 차감, 비교 원문 부족 |
| B 인증·문서 | 19/19 | 로그인 연장, 이전 토큰 폐기, 비밀번호 변경, 타인 문서, 계정 연결과 복구 |
| C 지원 건 | 12/12 | 문서 ID 비교, 수정 충돌, 생성 도중 입력 변경 |
| D 가이드 | 154/154 | PDF 원본, JSON 및 인용 검증, MySQL 저장과 HTTP 재조회 |
| Spring 기동 | 1/1 | 테스트 프로필에서 애플리케이션 기동 |

단위 177건과 통합 99건을 한 번씩 집계했습니다. `backend`에서 Windows는 `.\gradlew.bat test compileTeamDevJava`, macOS·Linux는 `./gradlew test compileTeamDevJava`로 실행합니다. **MySQL 테스트 설정이 없으면 12건이 건너뛰어집니다.** 이 경우 264건 통과가 정상입니다. [빈 테스트 DB 두 개로 전체 실행하기](docs/verification.md) · [41개 클래스와 276개 개별 결과](docs/test-results.md)

실제 MySQL을 사용한 12건은 가이드 HTTP 5건과 저장 7건입니다. 자동 검증에는 모의 모델 응답을 썼습니다. [통합 당시 두 회원과 PDF 두 개로 확인한 권한·버전·삭제 흐름](docs/verification.md#통합-당시-별도-실행한-시나리오)은 이 숫자에서 제외했습니다.

## 최적화와 문제 해결

| 문제 | 적용한 방법과 확인 결과 |
| --- | --- |
| 첫 페이지 조회 후 새 법인이 앞에 들어오면 다음 페이지에서 같은 기업이 보임 | 마지막 기업명과 ID를 커서로 사용했습니다. ID 71을 본 뒤 앞에 74를 넣었을 때 이어보기는 72, 73을 반환했습니다. [변경 전후 Swagger 8장](backend/docs/integration/company-search-cursor.md#수정-전후-swagger-비교) |
| 검색어에 따라 전체 건수 조회 비용이 달라짐 | 법인 120,258곳을 사용한 기존 실험에서 ‘삼성전자’ 단일 요청의 첫 페이지 p95는 181.63 → 46.52ms였습니다. ‘전’의 동시 작업자 4명 재측정은 51.98 → 66.94ms였습니다. 페이지 이동과 연속 탐색 API를 모두 유지합니다. [측정 조건과 원자료](backend/docs/integration/company-scroll-performance.md) |
| 연간 공시를 한꺼번에 요청하면 대기 시간이 길어짐 | 날짜별 집계와 일별 목록을 분리합니다. 오늘은 별도 요청으로 최대 10분 재사용합니다. 과거는 28일 단위로 DB에서 먼저 조회합니다. 실패한 날짜는 미확인으로 둡니다. [공시 호출량과 캐시](docs/optimization.md) |
| 저장 직후에도 문서가 바뀌었다고 표시됨 | JSON 역직렬화 후 숫자 표현이 달라지는 문제를 확인했습니다. 문서 ID를 숫자 값으로 비교하고 공고만 수정할 때 문서 변경 사유가 생기지 않는지 검사했습니다. [회귀 테스트](docs/screens/101-application-test.jpg) |

[전체 최적화 기록](docs/optimization.md) · [성능 테스트 재현](backend/tests/performance/README.md) · [성능 그래프](backend/docs/integration/test-captures/company-scroll-http-p95.png)

## 기존 브랜치와 자료

| 기록 | 포함된 내용 |
| --- | --- |
| [이전 README 통합 보관본](docs/history.md) | 팀 실행과 재기동, 검색 실험, PDF 기본·지정 경로, 실제 GMS 생성·재조회, 개별 테스트 150건과 기업 데이터 회귀 6건 |
| [팀 QuickStart](https://github.com/jaeyoon3/final_project/blob/0c6389b59810b558d97813407cf02eaffb9ec786/README.md) · [기업 검색 이어보기](https://github.com/jaeyoon3/final_project/blob/0f9124c88980700c2797625fcdc132028db8d25a/README.md) | 당시 150건과 154건의 검증 기준 및 실행기 원본 |
| [기능별 캡처 모음](docs/features.md) · [기존 통합 자료](backend/docs/integration/README.md) | 최신 시연·Gradle 결과와 기존 Swagger·PDF·AI 증빙을 구분해 열람 |
| [백엔드 개발 문서](backend/README.md) · [DB 스키마와 변경 SQL](backend/db) | 개발 환경, 상세 명령, 데이터 모델과 마이그레이션 |

## 진행 상황과 팀 작업 일지

[v0.33 배치 ERD](backend/docs/company-data/erd-disclosure-batch.svg)에서 추가한 10개 테이블을 확인하세요. 015 적용 후 격리 MySQL의 팀 개발 DB에서 마이그레이션 기록을 제외하고 테이블 34개와 외래 키 33개를 확인했습니다.

[v0.32 통합 ERD](backend/docs/company-data/erd-team-jj.svg)는 로컬 MySQL 실측 기준 24개 테이블, 162개 열, 기본 키 24개, 외래 키 27개, 추가 UNIQUE 10개, CHECK 23개입니다. [010 자동 비교](backend/docs/company-data/erd-disclosure-changes.svg) · [011 일별 목록](backend/docs/company-data/erd-disclosure-days.svg) · [012 AI 감지와 013 공시 분석](backend/docs/company-data/erd-disclosure-ai.svg)은 모든 사용자가 함께 읽는 자료입니다. 수동 설치 시 [SQL 적용 순서](docs/quickstart.md)를 확인하세요.

v0.30 당시에는 22개 테이블과 145개 열이 있었습니다. 격리 MySQL에서 자동 비교 5건, 가이드 API 5건, 가이드 저장 7건이 통과했습니다.

[정기보고서 비교와 업종별 근거](docs/62-report-periods.md)에 국민은행의 정정본 처리와 서비스 표 비교, LG씨엔에스·삼성전자 검증 결과를 정리했습니다. 기업 상세에서 제목 옆 **AI로 변화 해석**을 누르거나, 근거를 읽은 뒤 카드 하단 **내 직무와 연결하기**로 지원 준비를 시작할 수 있습니다.

[프론트엔드 공통 UI와 화면 9장](docs/61-frontend-structure.md)에서 기업 탐색·상세, 관심 기업, 지원 가이드 목록·상세, 마이페이지의 제목과 여백을 확인할 수 있습니다. JOB초는 월~금 5행으로 표시합니다. 프론트엔드 테스트 224건과 일반·Pages 빌드가 통과했습니다.

### 2026.12.21 · DB 구축 및 프론트엔드 데모 페이지 완성

MySQL에 회원·기업·문서·지원 이력과 AI 분석 결과를 저장하도록 구성했습니다. Vue 데모에서 **기업 탐색 → 공시 선택 → 보관함 PDF 연결 → AI 분석 → 저장한 가이드 다시 보기**까지 확인했습니다.

| 정인호 | 전승현 | 공동 작업 |
| :---: | :---: | --- |
| 50% | 50% | DB 구축, 프론트엔드 데모 구현, API 연동 및 시연 검증 |

[**새 홈**](docs/47-home.md)에서 최근 365일 공시 건수를 확인하고 **기업 탐색하기**를 누르면 JOB초와 관심 기업 필터가 열립니다.

**마이페이지**에서 로그인 남은 시간 확인과 1시간 연장, 이름·비밀번호 변경, 이전 지원 이어 쓰기를 할 수 있습니다. [화면과 검증 기록](docs/46-account.md)

[12월 21일 개발 일지](docs/daily/2026-12-21.md) · [WBS와 작업별 진행도](docs/WBS.md) · [지원 준비 화면](docs/43-application.md) · [AI 분석과 이력](docs/44-sol-guide.md)

### 12월 22일 · 홈과 관심 기업, Google 로그인, 공시 탐색

홈의 JOB초가 왼쪽부터 물결처럼 움직입니다. 기업 탐색의 [JOB초](docs/52-weekdays.md)는 최근 365일 중 월~금 다섯 행을 표시합니다. 로그인 전에 관심 기업 목록, 기업별 별표, 관심 기업 필터를 누르면 로그인 창이 열리고 인증 후 선택한 동작이 이어집니다. 관심 기업은 현재 브라우저에 회원별로 저장합니다.

**Google로 계속하기**에서 처음 가입할 때는 이메일과 표시 이름을 확인합니다. 기존 회원은 이메일로 로그인한 뒤 마이페이지에서 Google 계정을 연결할 수 있습니다. [설정과 화면](docs/53-google.md)

**기업 탐색**에서 날짜를 고르면 [다음 공시 3건만 미리 받습니다](docs/54-day-prefetch.md). 다음 페이지에서 먼저 3건을 보여 주고 나머지 7건을 이어 받습니다. 일별 목록에서 칸을 넘는 회사명은 한 줄 안에서 좌우로 움직입니다. 로딩 중이거나 공시가 10건 미만이어도 목록은 10행 높이를 유지합니다. 백엔드 일별 조회 11건, 프론트엔드 160건과 일반·Pages 빌드가 통과했습니다.

**마이페이지 → [내 문서](docs/55-my-documents.md)** 에서 자기소개서와 포트폴리오를 추가하고, 이름으로 검색하거나 쪽별로 미리 본 뒤 내려받을 수 있습니다. 이름을 바꿔도 이전 지원에 연결된 원본은 유지합니다. 미사용 문서만 삭제할 수 있습니다. 프론트엔드 167건, 백엔드 274건이 통과했고 별도 MySQL 설정이 필요한 가이드 시험 12건은 생략했습니다.

![마이페이지 내 문서에서 지원 건수와 사용 여부를 확인하는 화면](docs/screens/219-documents.jpg)

[지원 준비](docs/56-preparation.md)에서 공시 개수와 보관함 PDF를 고르는 절차를 줄였습니다. 모의 문서 35개로 검색과 선택을 점검하고 공시 10건과 PDF 2개를 저장해 다시 열었습니다. 프론트엔드 173건과 일반·Pages 빌드가 통과했습니다.

[12월 22일 개발 일지](docs/daily/2026-12-22.md) · [관심 기업 화면](docs/49-favorites-login.md) · [백엔드 API 57개 연결 현황](docs/50-api-coverage.md) · [정기 수집 제안과 예상 호출량](docs/51-batch.md)
