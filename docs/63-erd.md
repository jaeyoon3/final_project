# 63. 현행 ERD와 정기보고서 비교 저장 설계

2026년 12월 23일 · TEAM-JJ · v0.33 · MySQL

[배치 실행 이력과 기업 대기열](../backend/docs/company-data/erd-disclosure-batch.svg) · [자동 수집 실행과 점검](70-disclosure-batch.md)

기업 상세에서는 정기보고서 자동 비교(010)와 사용자가 직접 요청한 AI 해석(009)·감지(012)·공시 분석(013)을 분리해 저장한다. 기업 탐색의 일별 목록(011)은 접수일을 기준으로 JOB초 건수와 페이지 순서를 함께 복구한다.

## 업무 데이터 · 013까지

![JOB초투성이 업무 ERD · 013 기준 테이블 24개와 외래 키 27개](../backend/docs/company-data/erd-team-jj.svg)

013 적용 기준으로 열 162개 중 주요 열을 표시하고 외래 키 27개를 연결했다. 기본 키는 24개, 기본 키 외 고유 제약은 10개, CHECK는 23개다. 화살표는 부모에서 자식 방향이다. 자식 쪽의 1은 부모당 최대 한 건, N은 여러 건을 허용한다는 뜻이다. 같은 표에 표시한 여러 PK 열은 하나의 복합 기본 키다.

- **전체 기업 일별 공시 2개**　한국 시간 기준 접수일로 집계와 목록을 연결한다. 한 날짜에 마지막으로 검증된 목록 한 벌을 보관한다.
- **기업과 공시 12개**　기업과 원문을 중심으로 기업 개황, 갱신 상태, 재무 비교, 분석 버전, 뉴스, 원문 비교, 정기보고서 자동 비교, 공통 AI 해석, AI 변화 감지와 공시 분석이 연결된다.
- **회원과 문서 5개**　회원, 개인 문서, Google 계정 연결, 비밀번호 재설정과 로그아웃 토큰이다. 로그아웃 토큰은 토큰 ID와 만료 시각으로 관리하며 회원 외래 키가 없다.
- **지원 4개**　지원 건에 문서를 연결하고 수정할 때마다 직무·공고·문서 선택을 버전별로 남긴다. 선택 공시·키워드·최근 이슈는 해당 버전에 연결한다.
- **개인 가이드 1개**　지원 건 하나에 가이드 여러 개를 연결한다. 생성 당시 입력은 결과 JSON에 남는다. 지원 수정 이력과 가이드 사이에 직접 외래 키는 없다.

## 5차 · 예약 실행과 기업별 처리 상태

![Spring Batch 실행과 단계별 이력, 접수번호별 기업 대기열의 관계](../backend/docs/company-data/erd-disclosure-batch.svg)

[014 실행 이력](../backend/db/014-disclosure-batch.sql)에 Spring Batch 6.1.0의 MySQL 테이블 9개를 추가하고 [015 기업 대기열](../backend/db/015-disclosure-company-queue.sql)에 업무 테이블 1개를 추가한다. 013 기준 그림과 합치면 **테이블 34개, 외래 키 33개**다. 12월 23일 격리 MySQL 8.0.37의 팀 개발 DB에서 최초 설치와 재실행 모두 같은 값을 확인했다. 개발용 마이그레이션 이력 테이블은 제외했다.

| 확인할 내용 | 저장 위치와 키 |
| --- | --- |
| 어느 작업을 몇 번 실행했나 | `BATCH_JOB_INSTANCE`는 작업 이름과 식별 파라미터에서 만든 키의 조합이 유일하다. `BATCH_JOB_EXECUTION`이 각 시도의 시작·종료 시각과 상태를 남긴다. |
| 어떤 입력과 단계에서 실패했나 | `BATCH_JOB_EXECUTION_PARAMS`가 파라미터를 보관하고 `BATCH_STEP_EXECUTION`이 단계 이름과 상태, 종료 사유를 남긴다. |
| 실행 단위별로 어떤 정보가 남나 | `BATCH_JOB_EXECUTION_CONTEXT`와 `BATCH_STEP_EXECUTION_CONTEXT`가 각각 실행 ID를 기본 키이자 외래 키로 쓴다. 작업·실행·단계 ID를 발급하는 `*_SEQ` 테이블은 3개다. |
| 어떤 기업의 보고서가 남았나 | `disclosure_company_queue`가 `rcept_no`를 기본 키로, `company_id`를 `companies`의 외래 키로 쓴다. 접수일, 처리 상태, 시도 횟수, 선점 정보, 마지막 갱신 시각을 기록한다. |

**일정과 실행을 구분한다.** [스케줄러](../backend/src/main/java/com/ssafy/enterprise/company/DisclosureBatchScheduler.java)는 작업 종류(`kind`)와 대상 마지막 접수일(`through`)을 식별에 사용한다. 그룹별 비교에는 그룹 번호(`shard`)를 더한다. 서버를 재시작할 때는 매번 기동 ID(`boot`)를 부여해 복구 범위를 다시 검사한다. 마감 시각(`deadline`)은 식별 키에 넣지 않는다.

**목록을 교체해도 기업별 작업은 남는다.** 011의 `disclosure_day_items`와 015는 같은 접수번호를 사용한다. 하루치 목록을 지우고 다시 넣어도 이미 처리한 이력이 함께 삭제되지 않도록 두 테이블 사이에는 외래 키를 두지 않는다. 같은 접수번호를 다시 발견해도 대기열에 중복 등록할 수 없다. 새 접수번호가 부여된 본문 정정은 별도로 등록할 수 있다.

**한 번에 처리할 범위는 기업과 접수 연도로 묶는다.** [MyBatis 대기열](../backend/src/main/java/com/ssafy/enterprise/company/DisclosureCompanyQueueMapper.java)은 같은 기업과 접수 연도의 미처리 행을 한 작업자가 5분간 선점한다. 작업자가 중단되어도 선점 기한이 지나면 다른 실행에서 다시 처리할 수 있다. 완료 시에는 선점 ID가 같은 행만 갱신한다.

**처리 상태와 비교 결과를 구분한다.** 015에서 대기 중인 행은 `PENDING`, 재시도할 행은 `RETRY`다. `RUNNING`일 때만 `claim_id`와 `claim_until`에 선점 주체와 기한을 기록한다. `CHANGED`와 `NO_MATCH`는 비교를 끝냈을 때의 상태다. `INSUFFICIENT`는 비교 자료가 부족한 경우다. 010에는 비교를 마친 두 종류의 결과만 저장한다. 특정 기업의 작업 진행 여부는 015, 사용자에게 보여 줄 공시 근거는 010에서 확인한다.

## 4차 · 같은 검토를 여러 사람이 다시 읽는 방법

![공개 AI 감지와 공시 분석의 키, 결과 검증 및 상태](../backend/docs/company-data/erd-disclosure-ai.svg)

[012 SQL](../backend/db/012-disclosure-deep-comparisons.sql)과 [013 SQL](../backend/db/013-disclosure-briefs.sql)은 각각 `companies.company_id`를 참조한다. 둘 다 회원이나 지원 건과 연결하지 않는다. 011 적용 당시 업무 테이블은 22개, 열 145개, 기본 키 22개, 외래 키 25개, 추가 UNIQUE 10개, CHECK 13개였다.

| 테이블 | 한 행을 구분하는 복합 기본 키 | 재조회 때 확인할 내용 |
| --- | --- | --- |
| `company_disclosure_deep_comparisons` | `company_id`, `previous_rcept_no`, `current_rcept_no`, `model`, `prompt_version`, `evidence_hash` | `result_json`은 문단 번호와 근거 해시, 해석과 질문을 담는다. 원문을 복원해 해시를 확인하므로 모델이 인용을 새로 쓰지 않는다. |
| `company_disclosure_briefs` | `company_id`, `calendar_year`, `focus`, `model`, `prompt_version`, `source_hash` | 선정한 공시 목록으로 키를 만들고, 실제로 읽은 접수번호 1~4개는 `reviewed_receipts`에 별도로 남긴다. `result_json`에 발췌와 출처를 함께 보관한다. |

각 테이블은 검토 결과를 0~3건의 JSON 배열로 보관한다. 빈 배열은 AI 검토를 끝냈지만 의미 있는 변화를 찾지 못했거나(`NO_MATERIAL_CHANGE`) 정리할 근거를 선택하지 않았다는 뜻이다(`NO_INSIGHT`). 저장 행이 없으면 미실행, 자료 부족 또는 장애일 수 있다. 이전 009 해석의 0건은 최대 30분간 서버 메모리에만 남는다.

[공개 결과·오류 확인 절차](68-ai-disclosures.md) · 같은 서버에서 동시 요청은 합친다. DB 쓰기에 실패하면 메모리에 임시로 보관하므로 서버를 다시 시작했을 때 결과를 재사용하지 못할 수 있다.

## 5차 첫 작업 · 일별 공시와 JOB초 집계

![011 일별 공시 집계와 목록의 전체 열, 키 및 조회 순서](../backend/docs/company-data/erd-disclosure-days.svg)

[011 SQL](../backend/db/011-disclosure-days.sql)은 두 테이블을 추가한다. [검토안](65-ai-batch-review.md)에서는 접수번호별 공시와 버전별 순서를 분리했다. 현재는 날짜별로 최신 목록 한 벌만 공개하므로 공시 정보와 순서를 한 행에 둔다. 같은 날의 과거 목록 버전까지 보존하지는 않는다.

| 테이블 | 키와 관계 | 저장하는 값 |
| --- | --- | --- |
| `disclosure_days` | `receipt_date`가 기본 키다. | 지분공시를 제외한 건수, 현재 목록의 버전, 수집 시작 시각을 기록한다. 접수일은 한국 날짜, `checked_at`은 UTC다. |
| `disclosure_day_items` | `receipt_date`와 `position_no`가 복합 기본 키다. 접수일은 위 테이블을 참조한다. | 1부터 시작하는 순번, 고유한 접수번호, 법인 고유번호, 기업명, 공시 제목을 기록한다. 집계 행을 삭제하면 해당 목록도 삭제된다. |

- **기업 연결**　기업 검색 DB에 등록되기 전의 법인도 공시할 수 있다. 따라서 `corp_code`는 8자리로 검증하고 기업 테이블과의 외래 키는 두지 않는다. 법인과 접수일을 함께 찾는 인덱스를 둔다. 원문 주소는 14자리 `rcept_no`로 복원한다. 보고서 XML과 개인 자료는 이 두 테이블에 저장하지 않는다.
- **미확인과 정상 0건**　처음 수집이 끝나지 않았거나 실패한 날에는 집계 행이 없다. 지분공시를 제외하고 0건임을 확인한 날에는 건수 0인 집계 행만 있다. 당일은 접수가 더 들어올 수 있어 지난 날짜 보관 대상에서 제외한다.
- **서비스 이용 중 갱신**　[저장 서비스](../backend/src/main/java/com/ssafy/enterprise/company/DisclosureDayArchive.java)는 외부 요청을 끝내고 검증한 뒤에만 트랜잭션을 시작한다. 같은 날짜의 집계와 순번별 목록을 한꺼번에 교체한다. 실패하면 이전 성공본이 남는다. [MyBatis 조회](../backend/src/main/java/com/ssafy/enterprise/company/DisclosureDayMapper.java)는 집계와 목록을 읽는 동안 해당 날짜를 공유 잠금으로 보호한다. 갱신 도중 서비스 전체를 멈추지 않으며 같은 날짜의 교체 시점에는 조회가 잠시 기다릴 수 있다.
- **동시 요청과 페이지 이동**　더 일찍 시작한 수집이 늦게 끝나도 최신 저장본을 덮지 않는다. 내용과 순서가 같으면 버전을 유지한다. [날짜별 목록](../backend/src/main/java/com/ssafy/enterprise/company/DisclosureDayController.java)은 같은 버전에서만 다음 페이지 미리보기 3건을 재사용한다. 바뀐 버전이면 해당 페이지를 처음부터 반환한다.

첫 수집 범위와 재개 방법, 실제 검증 결과는 [66번 공시 목록 저장 기록](66-disclosure-archive.md)에서 확인한다.

## 3차까지 보완한 관계

이전 팀 그림과 기업 그림은 초기 기능을 설명하는 부분 ERD다. 이 두 그림에 없었던 기존 테이블 네 개를 통합본에 표시했다.

1. `company_disclosure_interpretations.company_id` → `companies.company_id`. 같은 두 공시를 사용한 공개 AI 해석은 모델·프롬프트 버전·근거 해시까지 일치할 때 재사용한다. 달력에만 있는 접수번호도 있으므로 원문 테이블과 직접 연결하지 않는다.
2. `google_identities.user_id` → `users.user_id`. Google 계정의 고유 식별자가 기본 키이고 회원 ID도 고유하다. 회원당 최대 한 개의 연결을 허용한다.
3. `application_revisions.application_id` → `applications.application_id`. 지원 ID와 수정 번호가 함께 기본 키다. 지원 한 건이 여러 버전을 가질 수 있다.
4. `application_preparation_context(application_id, revision)` → `application_revisions(application_id, revision)`. 같은 복합 키가 기본 키이자 외래 키다. 한 버전에는 선택 내역이 없거나 한 건만 있다.
5. `company_disclosure_changes.company_id` → `companies.company_id`. 3차에서 신설한 테이블이다. 기업 하나가 여러 연도와 여러 버전의 결과를 가질 수 있다.

## 최근 이슈가 저장되는 곳

- **기업 상세 자동 비교**　`GET /api/v1/companies/{companyId}/disclosures/changes`는 두 원문의 문구·수치와 최신 주제를 코드로 비교한다. 완료된 응답은 010의 `company_disclosure_changes.result_json`에 남는다.
- **기업 선택 시 비교**　`POST /api/v1/companies/{companyId}/select`에서 생성하는 비교는 007의 `company_disclosure_comparisons.result_json`과 원문 요약에 저장된다. 기업 상세의 자동 비교 결과와 용도가 다르다.
- **AI로 변화 해석**　009의 `company_disclosure_interpretations.result_json`은 공개 해석과 면접 질문을 보관한다. 기존 해석을 읽을 때는 새 모델 호출이 없다.
- **AI로 변화 감지와 공시 분석**　012는 직전·기준 보고서를 대상으로 한 추가 감지를, 013은 연도와 관점별 공시 분석을 저장한다. 두 결과는 공개 열람용이다.
- **내 지원 준비**　지원 저장 시 `application_preparation_context.selection_json`의 `$.recentIssues`에 사용자가 선택한 이슈가 남는다. 이전 업데이트 필터에서도 최신 보고서 기준의 추천을 사용한다.
- **내 지원 가이드**　`guides.result_json`의 `$.applicationInput.preparationContext.recentIssues`는 그때 사용한 입력이고, `$.companyIssues`는 AI의 출력이다. 개인의 지원 내용은 공통 해석과 분리한다.

## 3차 · 비교 결과를 저장하고 다시 읽는 순서

![기업 선택 시 비교 007, 화면 자동 비교 010, 공통 AI 해석 009의 저장 기준](../backend/docs/company-data/erd-disclosure-changes.svg)

007의 고유 키는 기업과 현재 원문 ID다. 같은 원문에 비교 기준만 달라진 결과를 구분하기 어렵고, 달력의 공시에는 내부 원문 ID가 없을 수도 있다. 009에는 모델과 프롬프트 버전이 필요하다. 두 경로를 유지하고 자동 비교에는 010을 사용한다.

### 국민은행 사례

1. 2025년을 선택하면 11월 접수된 9월 분기보고서와 8월 접수된 6월 반기보고서를 먼저 비교한다. 주요 문구 변화가 2건이다.
2. 3건에 못 미쳐 5월 접수본과 8월 접수본의 변화 1건을 `earlier`로 보충했다. 지원 입력에는 이 항목을 자동으로 섞지 않는다.
3. 기본 비교에서 주요 문구 변화가 0건일 때만 5월과 11월을 직접 비교한다. 그래도 부족하면 과거의 같은 유형을 확인할 수 있다. 확인된 확대 비교를 `wider`에 담는다. 이전 기간과 확대 비교가 모두 있으면 화면은 확대 비교를 우선한다.
4. 모든 보고서 쌍을 미리 만들지 않는다. 필요한 기간을 순서대로 확인한 뒤 기본 비교·추가 근거·주제를 포함한 최종 응답 한 건을 저장한다.

기본·확대에서 뚜렷한 변화가 없으면 같은 절·법인·하위 제목의 문장과 두 열 표 항목을 기업명에 관계없이 대조한다. 날짜·분기 표기나 장식 문자만 바뀐 경우와 대응 관계가 모호한 경우를 제외한다. 자동 비교 규칙은 period-changes-v8이다. 업종명이 붙은 절 제목도 인식하고, ‘판매 진행중’과 ‘판매중’ 같은 표현 정리는 제외한다. checkedAgainst는 기준 보고서와 실제 대조를 마친 상대 문서만 담는다. 두 건 이상이면 원문과 접수일을 펼쳐 볼 수 있다. 미검출 시에는 기본으로 펼친다. 이전 업데이트용으로만 읽은 문서와 실패한 조회는 제외한다.

[규칙 대조와 실측 화면](66-disclosure-archive.md) · [신영증권 실제 비교 범위](screens/317-shinyoung-evidence.jpg)

### 키와 복구 조건

- **입력 식별**　복합 기본 키는 `company_id`, `calendar_year`, `input_hash`, `algorithm_version`이다. 선택한 접수 연도에 대해 기간별 최종 보고서를 고른다. 전년도 참조 여부와 후보별 접수번호·제목·접수일을 보고 기간 순으로 직렬화해 SHA-256으로 식별한다. 현재 규칙 버전은 `period-changes-v8`이다. [v0.31 검증](67-common-career-evidence.md)에서 010의 기존 키를 그대로 사용했다. 010의 테이블 구조는 v0.30과 같다. 이전 저장본은 유지하되, 새 규칙으로 읽을 때는 원문을 다시 대조한다.
- **조회**　기존 `GET /api/v1/companies/{companyId}/disclosures/changes?year=2025`를 사용한다. 달력으로 현재 보고서 목록을 확인하고, 서버 메모리와 DB 순으로 찾는다. DB 값도 접수번호·원문 링크·보고서 조합과 발췌 구조를 검증한다. 일치하면 보고서 XML 다운로드와 비교를 생략한다. 서버를 재시작하면 달력은 다시 확인해야 한다.
- **저장**　기본 쌍에서 근거가 확인된 `CHANGED`와 비교를 완료했지만 규칙에 맞는 변화가 없었던 `NO_MATCH`를 저장한다. `NO_MATCH`에도 주요 주제나 확대 근거가 있을 수 있다. 같은 키로 동시에 저장해도 최초 성공 결과와 `checked_at`을 보존한다. 기업·연도·저장 시각에 조회 인덱스를 둔다.
- **일시 장애**　자료 부족(`INSUFFICIENT`)과 일부 수집 실패는 DB에 쓰지 않는다. 메모리 한도는 결과 32개로, 완전한 결과는 24시간, 자료 부족·부분 수집은 5분이다. DB 조회 실패 시 원문 비교를 시도하고 저장 실패 시에도 확인한 근거를 표시한다. 달력을 확인할 수 없으면 이전 DB 결과를 무조건 최신 결과로 보여주지 않는다.
- **변경 관리**　정정 접수번호나 후보가 바뀌면 새 키가 생성된다. 같은 접수번호·제목·접수일에서 원문만 바뀌는 경우는 자동으로 감지하지 못한다. 추출·선정·비교 규칙을 수정하거나 이런 변경을 반영하려면 규칙 버전을 올린다. 저장한 이전 버전을 사용자가 직접 선택하는 화면은 없다.
- **설치**　TEAM-JJ 신규 DB 초기화에 010을 포함했다. 수동 관리하는 기존 개발 DB에는 테이블이 없는지 확인하고 `backend/db/010-disclosure-changes.sql`을 한 번 적용한다. 새 테이블에는 공개 공시 근거와 비교 결과만 두고 개인 PDF와 지원 내용은 넣지 않는다.

## 연도와 필터를 바꿀 때

**연도**　현재 연도는 ‘최근 정기보고서의 변화’를 유지한다. 과거 연도는 접수 연도와 실제 보고 기간을 구분한다. 2025년 11월 14일에 접수한 9월 분기보고서는 ‘2025년 9월 분기보고서의 주요 주제’로 표시한다. 대상월을 확인할 수 없으면 접수 연도만 쓴다. 새 지원 준비에는 ‘2025년 공시 기준’을 표시한다.

![국민은행 · 2025년 접수 공시와 9월 분기보고서의 주요 주제](screens/292-kb-year.jpg)

**변화 유형**　전체와 함께 새로 추가·언급 빠짐·내용 변경·수치 변화·기간 확대·이전 업데이트 중 결과가 있는 항목만 한 줄에 표시한다. 국민은행은 ‘전체 3 / 내용 변경 2 / 이전 업데이트 1’이다. 이전 업데이트를 눌러도 지원 준비와 주요 주제는 선택 연도의 마지막 보고서가 기준이다.

![국민은행의 내용 변경 2건](screens/310-kb-change-filter.jpg)

![이전 업데이트 선택 후에도 유지되는 AI 해석과 내 직무 연결 버튼](screens/311-kb-earlier-filter.jpg)

### 변경 전 필터 화면 · v0.27

![이번 업데이트 · 반기보고서에서 9월 분기보고서까지의 변화 두 건](screens/296-kb-filter-current.jpg)

![이전 업데이트 · 3월에서 6월까지의 변화 한 건과 비활성 AI 버튼](screens/295-kb-filter-previous.jpg)

![모바일 · 이전 업데이트에서 연도와 직무 연결 유지](screens/293-kb-previous-mobile.jpg)

### 두 갱신 버튼

- **정기보고서 갱신**　`POST /api/v1/companies/{companyId}/refresh`는 선택 연도와 무관하게 그 기업의 접수일이 가장 늦은 유효 정기보고서와 저장한 원문을 확인한다. 기본 24시간 안의 성공 결과는 재사용할 수 있다. 이후 선택 연도 달력은 일반 조회한다.
- **공시 업데이트 확인**　`POST /api/v1/companies/{companyId}/disclosures/calendar/check?year=2025&excludeEquity=true`는 선택한 연도의 지분공시 제외 목록을 다시 확인한다. 같은 기업과 연도의 수동 확인 성공 결과를 60초간 재사용한다. 서버가 돌려준 접수번호를 직전 목록과 대조한다. 두 버튼 모두 GMS를 호출하지 않는다.

## 트러블슈팅과 검증 · 3차 당시 기록

- **제목 행이 흔들린 원인**　이전 업데이트는 과거 원문 근거만 제공한다. 기존에는 버튼을 제거해 제목 행이 40px에서 29px로 줄었고 카드 상단부터 필터까지 거리도 280px에서 269px로 줄었다. 카드 패딩은 24px로 같았다. 동일 크기 버튼을 비활성으로 유지하고 사유를 제공했다. 이번 업데이트의 해석 결과와 접힘 상태를 유지해 필터 왕복 시 다시 요청하지 않는다.
- **재현 확인**　국민은행 2025년 데스크톱에서 두 기간 모두 높이 40px, 필터 위치 280px였다. 폭 1100·768·390·360·320px에서도 전환에 따른 위치 차이와 카드 가로 넘침이 0px였다. 이전 업데이트에서 직무 연결을 눌러 지원 준비의 공시 연도를 확인했다.

![수정 전 · 이전 업데이트를 선택하면 버튼이 사라지고 제목 행 높이가 줄었다](screens/294-kb-filter-before.jpg)

- **MySQL 8.0.37 실측**　초기 제공본 `FINAL_GPT.sql`은 17개 테이블과 외래 키 8개다. 로컬 업무 스키마에 010을 적용해 19개에서 20개로 늘었다. 열 135개, 기본 키 20개, 외래 키 24개, 기본 키 외 UNIQUE 9개, CHECK 7개를 확인했다. 삭제 규칙은 NO ACTION 17개, CASCADE 6개, SET NULL 1개다. ERD에 그린 테이블과 외래 키를 실제 메타데이터와 대조했다.
- **서버 재시작**　국민은행 2025·2026년, 삼성전자·LG씨엔에스 2026년 조회가 모두 HTTP 200이었다. 저장된 네 건은 재시작 후에도 최초와 JSON 응답 및 저장 시각이 같았다. 주요 문구 변화는 각각 2·2·6·7건이었다.
- **자동 테스트**　백엔드 일반 테스트 300건이 통과했다. 기본 실행이 건너뛴 MySQL 전용 17건은 격리 DB에서 모두 통과했다. 임시 검증 프로젝트에 빠졌던 SQL 디렉터리를 복사한 뒤 재검증했다. 중복 보존·한글 JSON·정정본과 규칙 버전 공존·제약 위반 거절·새 컨트롤러에서 XML 요청 0회를 확인했다. 화면 수정 시점 프론트 249건과 일반·Pages 빌드를 통과했다.

## 설계에서 구현까지

[초기 설계](65-ai-batch-review.md) 이후 011에서 일별 목록과 집계를, 012·013에서 사용자 요청 기반 AI 분석을, 014·015에서 정기 수집 이력과 기업 대기열을 분리했다. 예약 작업은 `disclosure.batch.enabled=true`로 활성화한다. [실행 조건과 실패 복구](70-disclosure-batch.md)를 참고한다.

[프로젝트 명세](../PROJECT_SPEC.md) · [1·2차 검증과 화면](62-report-periods.md) · [공통 AI 해석](shared-interpretation.md) · [주간 수집 전략](51-batch.md)

[TEAM-JJ 설치 코드](../backend/dev/team/TeamDatabase.java) · [010 자동 비교](../backend/db/010-disclosure-changes.sql) · [007 저장형 비교](../backend/db/007-company-disclosure-comparisons.sql) · [009 공통 해석](../backend/db/009-disclosure-interpretations.sql) · [Google 계정 연결](../backend/db/b-google-identity.sql) · [지원 이력](../backend/db/c-application-revisions.sql) · [지원 입력](../backend/db/c-application-context.sql)
