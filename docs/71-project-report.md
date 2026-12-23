# JOB초투성이 프로젝트 결과보고서 80쪽

[GitLab 제출용 보고서](https://chatgpt.com/space/page_01a36b3e9f708191a6f3b705c6af99f4) · [별도 EduSSAFY 발표 자료](https://chatgpt.com/space/page_101776f30088819188a017e090120635) · [6분 대본](69-presentation.md)

SSAFY 16기 TEAM-JJ 정인호, 전승현　2026년 12월 23일　v0.35

1쪽은 표지, 2쪽은 목차다. 8쪽은 두 사람이 기능 영역을 나눠 맡는다는 계획이다. 9쪽은 [WBS](WBS.md)의 T01~T12를 12월 11~23일의 일별 계획으로 표시한다. Git과 일지에서 확인한 실제 작업일은 WBS의 별도 표에 보존했다. [기능별 화면 359장](74-view-catalog.md)에서 원본을 확인할 수 있다.

| 쪽 | 장 | 주요 항목과 쪽수 |
| --- | --- | --- |
| 3–7 | 01   기획 배경과 경쟁력 | 대상과 문제 3~4, 해결 방식 5, 차별점 6, 적용 범위 7 |
| 8–13 | 02   계획과 기능 명세 | 담당 계획 8, 일별 계획 간트차트 9, 기능 명세 10~11, 유스케이스 12, 화면 설계 13 |
| 14–21 | 03   시스템 설계 | 구성도 14, ERD 15~16, 클래스 17~18, API 19~20, 화면 구조 21 |
| 22–34 | 04   기능 구현과 운영 | 기업 탐색 22~23, 공시 비교와 배치 24~27, 회원과 지원 28~31, 운영 32~34 |
| 35–39 | 05   AI 분석과 지원 가이드 | 공개 분석 35~36, 개인 가이드 37~38, 모의 지원 결과 39 |
| 40–44 | 06   트러블슈팅 | 공시 복구 40, XML 41, 비교 범위 42, 화면 전환 43, AI 응답 44 |
| 45–48 | 07   검증 결과와 한계 | 자동 테스트 45, 공시 DB 46, 기업 22곳 47, GMS 결과 재사용 48 |
| 49–78 | 08   기능별 화면 | 색인 49, 기업 탐색과 공시 50~58, 공개 AI 59~61, 계정과 문서 62~67, 지원과 가이드 68~78 |
| 79–80 | 09   v2 개선 계획 | 공시 품질과 수집 안정성 79, 개인화와 효과 검증 80 |

## 설계 원본

- [시스템 구성도](diagrams/architecture.png)와 [PlantUML 원본](diagrams/architecture.puml)
- [업무 ERD](../backend/docs/company-data/erd-team-jj.svg)와 [배치 ERD](../backend/docs/company-data/erd-disclosure-batch.svg)
- [공시 비교 클래스](diagrams/disclosure-comparison.png)와 [PlantUML 원본](diagrams/disclosure-comparison.puml)
- [개인 가이드 클래스](diagrams/guide-generation.png)와 [PlantUML 원본](diagrams/guide-generation.puml)

## 검증 범위

[삼성전자 가이드](72-issue-guide.md)로 실제 생성 결과와 DB를 확인했다. [카카오뱅크 시연](73-kakaobank-demo.md)은 지원 자료와 PDF 읽기를 검증한 상태다. 자동 테스트 759건, 기업 22곳의 표본 확인, 공개 분석 9건 재조회와 개인 가이드 검증을 별도로 집계했다.

## 기획 배경과 경쟁력

| 쪽 | 항목 | 검토 내용 | 근거 |
| --- | --- | --- | --- |
| 3 | 프로젝트 개요와 개발 배경 | 여러 기업에 지원하는 신입 구직자는 새로 접수된 공시를 찾고, 자신이 지원하는 직무에 어떤 의미가 있는지 따로 판단해야 한다. | [PROJECT_SPEC.md](../PROJECT_SPEC.md) · [60-favorites-page.md](60-favorites-page.md) · [72-issue-guide.md](72-issue-guide.md) · [391-kakao-favorites.jpg](screens/391-kakao-favorites.jpg) |
| 4 | 지원 준비 과정에서 반복되는 정보 손실 | 지원 동기를 작성하는 과정에서 자료를 다시 찾아야 하는 지점을 네 단계로 나눴다. 각 단계에 남겨야 할 정보를 기능 요구사항으로 바꿨다. | [PROJECT_SPEC.md](../PROJECT_SPEC.md) · [flows.md](flows.md) · [59-guide-library.md](59-guide-library.md) |
| 5 | 공시 추적에서 지원서 작성까지의 해결 방식 | 공시는 회사가 밝힌 사실을, 채용공고는 맡을 업무를, 개인 PDF는 지원자가 맡았던 역할을 확인하는 데 쓴다. | [68-ai-disclosures.md](68-ai-disclosures.md) · [72-issue-guide.md](72-issue-guide.md) · [329-ak-deep.jpg](screens/329-ak-deep.jpg) |
| 6 | 기업 조사와 지원서 작성에서의 차별점 | 기존에 지원자가 직접 이어 붙이던 작업을 기준으로 비교했다. 검토할 수 있는 차이는 자료를 연결하는 단위와 결과를 다시 확인하는 방법이다. | [62-report-periods.md](62-report-periods.md) · [68-ai-disclosures.md](68-ai-disclosures.md) · [72-issue-guide.md](72-issue-guide.md) |
| 7 | 제공 범위와 결과 해석 기준 | 공시가 적은 기업도 지원할 수 있다. 확보한 원문 수와 요청의 성공 여부에 따라 가이드에서 사용할 근거의 범위를 정한다. | [PROJECT_SPEC.md](../PROJECT_SPEC.md) · [62-report-periods.md](62-report-periods.md) · [68-ai-disclosures.md](68-ai-disclosures.md) |

## 계획과 기능 명세

| 쪽 | 항목 | 검토 내용 | 근거 |
| --- | --- | --- | --- |
| 8 | 작업 ID별 담당 계획과 백엔드 분담 | 두 사람이 각자 맡은 도메인의 ERD 작성과 MySQL 구축, Spring Boot API 개발을 먼저 진행한 뒤 화면과 통합 검증을 나눠 맡도록 계획했다. | [WBS.md](WBS.md) · [PROJECT_SPEC.md](../PROJECT_SPEC.md) · [63-erd.md](63-erd.md) · [70-disclosure-batch.md](70-disclosure-batch.md) |
| 9 | 12월 11~23일 개발 계획 간트차트 | 2026년 12월의 작업 계획을 하루 단위로 나눴다. 설계가 끝난 기능부터 서버와 화면 개발을 병행한다. | [담당과 일정](WBS.md) · [실제 작업 일지](daily/2026-12-23.md) |
| 10 | 기능 명세서 1. 개인 문서와 기업 탐색, 지원 입력 | 제출 기능 F01~F04에서 문서 소유자와 법인, 공시를 식별하는 기준을 정했다. 지원 입력은 자료의 출처와 함께 보관한다. | [PROJECT_SPEC.md](../PROJECT_SPEC.md) · [55-my-documents.md](55-my-documents.md) · [56-preparation.md](56-preparation.md) · [62-report-periods.md](62-report-periods.md) · [application-api.md](../backend/docs/application-api.md) |
| 11 | 기능 명세서 2. 가이드와 이력, 인증과 삭제 | 제출 기능 F05~F07은 추천 근거와 분석 시점을 보존한다. 인증·삭제와 회원 관리에는 본인 확인과 원본 보호 규칙을 적용한다. | [PROJECT_SPEC.md](../PROJECT_SPEC.md) · [46-account.md](46-account.md) · [53-google.md](53-google.md) · [59-guide-library.md](59-guide-library.md) · [60-favorites-page.md](60-favorites-page.md) · [68-ai-disclosures.md](68-ai-disclosures.md) · [70-disclosure-batch.md](70-disclosure-batch.md) · [72-issue-guide.md](72-issue-guide.md) |
| 12 | 유스케이스와 예외 대응 | 비회원은 공개 기업 자료를 확인하고 회원은 본인 지원 건을 관리한다. 조회 실패와 자료 부족을 구분해 다음 행동을 안내한다. | [PROJECT_SPEC.md](../PROJECT_SPEC.md) · [flows.md](flows.md) · [44-sol-guide.md](44-sol-guide.md) · [55-my-documents.md](55-my-documents.md) · [68-ai-disclosures.md](68-ai-disclosures.md) · [72-issue-guide.md](72-issue-guide.md) · [application-api.md](../backend/docs/application-api.md) |
| 13 | 화면 설계서와 초기 와이어프레임 | 탐색과 지원 준비를 분리했다. 아래 여섯 화면은 초기 설계 기록이며, 오른쪽에는 최종 구현에서 달라진 탐색 방식과 정보 배치를 정리했다. | [flows.md](flows.md) · [61-frontend-structure.md](61-frontend-structure.md) · [56-preparation.md](56-preparation.md) · [59-guide-library.md](59-guide-library.md) · [103-wire-home.jpg](screens/103-wire-home.jpg) · [104-wire-search.jpg](screens/104-wire-search.jpg) · [105-wire-company.jpg](screens/105-wire-company.jpg) · [106-wire-login.jpg](screens/106-wire-login.jpg) · [107-wire-input.jpg](screens/107-wire-input.jpg) · [108-wire-result.jpg](screens/108-wire-result.jpg) |

## 시스템 설계

| 쪽 | 항목 | 검토 내용 | 근거 |
| --- | --- | --- | --- |
| 14 | 시스템 구성과 데이터 흐름 | Vue에서 보낸 요청은 Spring Boot 서버가 처리한다. 서버는 공개 공시와 사용자 자료를 구분해 저장하고 분석 목적에 맞는 외부 서비스에 연결한다. | [architecture.puml](diagrams/architecture.puml) · [build.gradle](../backend/build.gradle) · [package.json](../frontend/package.json) · [70-disclosure-batch.md](70-disclosure-batch.md) · [architecture.png](diagrams/architecture.png) |
| 15 | 업무 데이터 ERD와 지원 버전 관리 | SQL 013까지 업무 테이블 24개와 외래 키 27개를 구축했다. 공통 기업 자료를 여러 회원이 참조하고, 지원 문서와 분석 이력은 소유자별로 구분한다. | [63-erd.md](63-erd.md) · [erd-team-jj.svg](../backend/docs/company-data/erd-team-jj.svg) · [schema.sql](../backend/db/schema.sql) |
| 16 | 배치 이력과 기업 대기열 ERD | 배치가 실행된 기록과 다음에 비교할 기업을 별도로 보관한다. 진행 중 실패한 날짜와 기업을 식별해 다음 실행에서 다시 처리하기 위해서다. | [70-disclosure-batch.md](70-disclosure-batch.md) · [erd-disclosure-batch.svg](../backend/docs/company-data/erd-disclosure-batch.svg) · [015-disclosure-company-queue.sql](../backend/db/015-disclosure-company-queue.sql) |
| 17 | 클래스 다이어그램 1. 정기보고서 대조와 저장 | 요청을 받은 컨트롤러가 비교 기간을 정하고 저장본을 확인한다. 입력이나 규칙 버전이 다를 때만 원문을 추출해 다시 비교하고 결과를 저장한다. | [disclosure-comparison.puml](diagrams/disclosure-comparison.puml) · [62-report-periods.md](62-report-periods.md) · [63-erd.md](63-erd.md) · [disclosure-comparison.png](diagrams/disclosure-comparison.png) |
| 18 | 클래스 다이어그램 2. 개인 가이드 생성과 검증 | 저장한 지원 건을 기준으로 회원과 문서를 확인하고 기업 발췌를 구성한다. 재사용할 결과가 없을 때 모델을 호출하고 검증을 통과한 회차만 저장한다. | [guide-generation.puml](diagrams/guide-generation.puml) · [guide-contract.md](../backend/docs/guide-contract.md) · [72-issue-guide.md](72-issue-guide.md) · [guide-generation.png](diagrams/guide-generation.png) |
| 19 | API 명세서와 화면 연결 현황 | HTTP 메서드와 경로를 한 쌍으로 집계했다. 57개 중 42개가 사용자 화면에 연결된다. 여러 화면이 같은 API를 요청해도 한 번만 집계했다. | [50-api-coverage.md](50-api-coverage.md) · [api-spec.md](../backend/docs/api-spec.md) |
| 20 | 주요 API의 입력 조건과 반환 범위 | 기업 데이터는 법인과 접수 연도를 기준으로 조회한다. 개인 자료를 다루는 경로에서는 토큰과 해당 자원의 소유자를 함께 확인한다. | [50-api-coverage.md](50-api-coverage.md) · [application-api.md](../backend/docs/application-api.md) · [44-sol-guide.md](44-sol-guide.md) |
| 21 | 프론트엔드 모듈과 상태 관리 | 여러 화면에서 같은 기업과 지원 기록을 다루므로 페이지 구성, 상호작용, 데이터 변환과 서버 통신을 분리했다. 공통 UI는 같은 규칙을 공유한다. | [61-frontend-structure.md](61-frontend-structure.md) · [64-skeleton.md](64-skeleton.md) · [55-my-documents.md](55-my-documents.md) · [56-preparation.md](56-preparation.md) |

## 기능 구현과 운영

| 쪽 | 항목 | 검토 내용 | 근거 |
| --- | --- | --- | --- |
| 22 | 기업 탐색과 JOB초의 집계 단위 | 기업 탐색은 오늘을 포함한 최근 365일, 기업 상세는 한 법인의 선택 연도를 기준으로 표시한다. 두 곳 모두 지분공시를 제외한다. | [52-weekdays.md](52-weekdays.md) · [60-favorites-page.md](60-favorites-page.md) · [50-api-coverage.md](50-api-coverage.md) · [job-grass-explore.png](screens/job-grass-explore.png) |
| 23 | 조회와 수동 갱신, 정기 수집의 경계 | 사용자가 누른 버튼마다 갱신하는 데이터가 다르다. 이미 확인한 자료를 재사용해도 이후의 정기 점검 일정은 유지된다. | [66-disclosure-archive.md](66-disclosure-archive.md) · [62-report-periods.md](62-report-periods.md) · [70-disclosure-batch.md](70-disclosure-batch.md) |
| 24 | 정기보고서 선정과 비교 기간 확대 | 접수일과 보고 대상 기간을 분리한다. 같은 기간에 여러 보고서가 있으면 첨부 정정을 제외하고 접수일과 접수번호가 가장 늦은 유효 본문을 선택한다. | [62-report-periods.md](62-report-periods.md) · [66-disclosure-archive.md](66-disclosure-archive.md) · [67-common-career-evidence.md](67-common-career-evidence.md) |
| 25 | 보고서 발췌와 직무 관련성 판단 | 보고서의 항목과 문장을 대조해 변화를 찾는 단계와 사용자의 관심사에 따라 발췌를 정렬하는 단계를 나눴다. | [67-common-career-evidence.md](67-common-career-evidence.md) · [62-report-periods.md](62-report-periods.md) · [317-shinyoung-evidence.jpg](screens/317-shinyoung-evidence.jpg) |
| 26 | 정기보고서 비교 결과의 영구 저장과 재사용 | 동일한 보고서와 알고리즘으로 수행한 일반 비교는 회원별로 반복할 필요가 없다. 완료 결과는 DB에 보존하고 빠른 조회에 서버 메모리를 쓴다. | [63-erd.md](63-erd.md) · [66-disclosure-archive.md](66-disclosure-archive.md) · [68-ai-disclosures.md](68-ai-disclosures.md) |
| 27 | Spring Batch의 수집 일정과 중단 복구 | 정기 수집은 기본값이 꺼져 있다. 담당 서버에서 활성화하면 한국 시간에 맞춰 전용 스레드에서 실행하며 개인 PDF와 GMS를 사용하지 않는다. | [70-disclosure-batch.md](70-disclosure-batch.md) · [51-batch.md](51-batch.md) |
| 28 | 로그인 세션과 회원별 접근 제어 | 공시 조회는 비회원에게 열어 두고 개인 문서, 지원 기록과 가이드에는 회원 인증과 데이터 소유권 검사를 적용했다. | [46-account.md](46-account.md) · [53-google.md](53-google.md) · [44-sol-guide.md](44-sol-guide.md) · [208-google-icon.jpg](screens/208-google-icon.jpg) |
| 29 | 문서 보관함과 PDF 검증 | 사용자가 한 번 올린 문서를 여러 지원에 선택할 수 있다. 원본을 보관하는 위치와 다른 지원에서 참조하는 연결 정보를 분리했다. | [55-my-documents.md](55-my-documents.md) · [56-preparation.md](56-preparation.md) · [44-sol-guide.md](44-sol-guide.md) · [219-documents.jpg](screens/219-documents.jpg) |
| 30 | 지원 준비에 반영하는 공시와 문서 선택 | 지원 직무, 채용공고 본문, 공시 선택과 개인 자료를 한 지원 건에 연결한다. 사용자가 편집한 항목과 자동 추천 항목을 구분한다. | [56-preparation.md](56-preparation.md) · [73-kakaobank-demo.md](73-kakaobank-demo.md) · [guide-contract.md](../backend/docs/guide-contract.md) · [392-kakao-application.jpg](screens/392-kakao-application.jpg) |
| 31 | 지원 건과 분석 회차의 변경 이력 | 지원 준비의 현재 입력과 모델이 응답을 생성할 당시의 입력을 분리했다. 같은 기업에 대한 재분석 결과도 회차별로 조회할 수 있다. | [59-guide-library.md](59-guide-library.md) · [55-my-documents.md](55-my-documents.md) · [57-guide-sources.md](57-guide-sources.md) · [256-guide-versions.jpg](screens/256-guide-versions.jpg) |
| 32 | 구현 기술과 선택 근거 | 화면 반응, 공개 데이터 수집, 문서 인용과 권한 검사에 필요한 책임을 나눴다. 각 도구의 역할은 같은 자료를 어느 단계에서 처리하는지로 구분했다. | [build.gradle](../backend/build.gradle) · [package.json](../frontend/package.json) · [70-disclosure-batch.md](70-disclosure-batch.md) · [72-issue-guide.md](72-issue-guide.md) |
| 33 | 목록 조회 최적화와 화면 일관성 | 공시 응답이 늦거나 화면을 빠르게 전환하는 상황에서 잘못된 기업이나 날짜의 자료를 보여 주지 않는 것을 먼저 검토했다. | [54-day-prefetch.md](54-day-prefetch.md) · [64-skeleton.md](64-skeleton.md) · [optimization.md](optimization.md) |
| 34 | 실행 환경과 검토 절차 | TEAM-JJ 브랜치의 backend와 frontend를 각각 실행한다. 정적 화면 확인과 DB 저장, 외부 공시 조회, AI 생성은 실행 조건이 서로 다르다. | [quickstart.md](quickstart.md) · [README.md](../frontend/README.md) · [70-disclosure-batch.md](70-disclosure-batch.md) · [53-google.md](53-google.md) |

## AI 분석과 지원 가이드

| 쪽 | 항목 | 검토 내용 | 근거 |
| --- | --- | --- | --- |
| 35 | 공개 AI 분석의 입력 범위와 실행 조건 | 자동 비교는 코드로 처리한다. 로그인한 회원이 해석이나 추가 감지, 공시 분석을 직접 요청하면 서버가 목적에 맞게 발췌를 선별한다. | [68-ai-disclosures.md](68-ai-disclosures.md) · [63-erd.md](63-erd.md) |
| 36 | 정기보고서가 부족한 기업의 분석 사례 | 보고서 두 건이 있어야 시점 간 변화를 검토할 수 있다. 그 조건을 채우지 못할 때도 원문에서 확인한 사실로 면접을 준비할 수 있다. | [68-ai-disclosures.md](68-ai-disclosures.md) · [331-other-brief.jpg](screens/331-other-brief.jpg) |
| 37 | 지원 자료를 결합하는 개인 가이드 생성 절차 | 기관 공시로 확인되는 사실과 회원이 직접 수행한 경험을 구분한다. 지원 건에 저장한 입력 버전과 문서를 먼저 검증한 뒤 필요한 경우에만 생성한다. | [guide-contract.md](../backend/docs/guide-contract.md) · [44-sol-guide.md](44-sol-guide.md) · [72-issue-guide.md](72-issue-guide.md) |
| 38 | 면접 질문과 문장 첨삭의 근거 검증 | 가이드가 일반적인 조언에 머무르는 문제를 줄이기 위해 기업 발췌, 선택 경험, 문서 인용이 서로 연결되는지 서버가 검사한다. | [guide-contract.md](../backend/docs/guide-contract.md) · [72-issue-guide.md](72-issue-guide.md) · [WritingSuggestionVerifier.java](../backend/src/main/java/com/ssafy/enterprise/guide/ai/WritingSuggestionVerifier.java) · [350-guide-v5-writing.jpg](screens/350-guide-v5-writing.jpg) |
| 39 | 실증 사례와 추가 시연의 검증 범위 | 삼성전자 IT 백엔드 사례로 실제 생성 결과를 검증했다. 카카오뱅크 데이터센터 운영 사례는 다른 직무로 확장해 볼 수 있도록 입력 자료를 준비했다. | [72-issue-guide.md](72-issue-guide.md) · [73-kakaobank-demo.md](73-kakaobank-demo.md) · [360-samsung-strategy.jpg](screens/360-samsung-strategy.jpg) |

## 트러블슈팅

| 쪽 | 항목 | 검토 내용 | 근거 |
| --- | --- | --- | --- |
| 40 | 과거 공시 141일 누락과 페이지 이동 실패 | 외부 연결이 한 번 끊기자 남은 날짜의 조회까지 멈췄다. 집계 건수만 남은 날짜에서는 다음 페이지를 누르면 첫 목록도 사라졌다. | [flows.md](flows.md) · [66-disclosure-archive.md](66-disclosure-archive.md) |
| 41 | 보고서 XML 해석 실패의 원인과 복구 범위 | 아주스틸의 2025년 공시 목록은 열렸지만 보고서 비교는 두 번 모두 502를 반환했다. 목록 조회와 원문 해석을 분리해 조사했다. | [67-common-career-evidence.md](67-common-career-evidence.md) · [68-ai-disclosures.md](68-ai-disclosures.md) |
| 42 | 신영증권에서 비교한 보고서가 한 쌍만 보인 이유 | 추가 비교까지 끝났어도 채택한 변화가 없으면 첫 번째 비교 대상만 남았다. 실제로 대조한 보고서 목록을 변화 목록과 분리했다. | [62-report-periods.md](62-report-periods.md) · [66-disclosure-archive.md](66-disclosure-archive.md) |
| 43 | 한글 검색 지연과 JOB초 달력의 높이 변화 | 검색창과 공시 달력에서 데이터가 도착할 때 화면이 움직였다. 입력 대기 시간과 서버 응답 시간, 달력 높이를 따로 측정했다. | [flows.md](flows.md) · [64-skeleton.md](64-skeleton.md) |
| 44 | 기업 근거가 빠진 질문과 가이드 생성 실패 | 기업 이슈를 연결해도 질문과 첨삭이 일반론에 그칠 수 있었다. 기업 원문과 개인 경험을 대조하는 검사를 추가하고 모의 지원 한 건을 확인했다. | [72-issue-guide.md](72-issue-guide.md) · [guide-contract.md](../backend/docs/guide-contract.md) |

## 검증 결과와 한계

| 쪽 | 항목 | 검토 내용 | 근거 |
| --- | --- | --- | --- |
| 45 | 자동 테스트 759건의 구성과 범위 | 2026년 12월 23일 백엔드 최종 Gradle 결과와 프론트엔드 테스트 결과를 집계했다. 759건이 통과했고 실패, 오류와 건너뜀은 없었다. | [verification.md](verification.md) · [72-issue-guide.md](72-issue-guide.md) · [2026-12-23.md](daily/2026-12-23.md) |
| 46 | 일별 공시 적재와 DB 정합성 검증 | 2024년 1월 1일부터 2026년 12월 21일까지 1,086일을 대상으로 지분공시를 제외한 52,990개 법인의 접수 자료를 검증했다. | [66-disclosure-archive.md](66-disclosure-archive.md) · [70-disclosure-batch.md](70-disclosure-batch.md) · [flows.md](flows.md) |
| 47 | 기업 22곳의 정기보고서 비교 결과 | 예스24와 AK홀딩스에 무작위로 고른 기업 20곳을 추가했다. API 응답과 기업 상세 화면을 확인하고 비교가 가능했던 19곳은 DB 결과도 대조했다. | [68-ai-disclosures.md](68-ai-disclosures.md) · [62-report-periods.md](62-report-periods.md) |
| 48 | 공개 AI 재사용과 개인 가이드 저장 검증 | 공개 공시 분석은 서버를 다시 시작한 뒤 다른 사용자도 같은 결과를 읽을 수 있는지, 개인 가이드는 이전 회차를 보존하는지 대조했다. | [68-ai-disclosures.md](68-ai-disclosures.md) · [72-issue-guide.md](72-issue-guide.md) |

## 기능별 화면 명세

49쪽은 찾기용 색인이다. 50~78쪽에는 대표 화면 80장을 실었다. [전체 화면 목록](74-view-catalog.md)에서 추가 자료를 함께 볼 수 있다. 자료 번호는 보고서 쪽수와 별개다.

| 쪽 | 기능 | 화면에서 확인할 내용 |
| --- | --- | --- |
| 50–52 | 홈과 기업 탐색 | 공시 합계와 테마, 동명 법인 구분, 날짜별 목록 이동 |
| 53–55 | 기업별 공시 | 유형과 제목별 검색, 원문 열람, 수동 비교와 갱신 |
| 56–58 | 정기보고서 비교 | 비교 기간 확대, 이전 업데이트, 변화 미검출과 자료 부족 |
| 59–61 | 공개 AI 분석 | 추가 감지, 기타공시 분석, 사업 내용과 면접 준비 |
| 62–65 | 계정과 관심 기업 | 회원가입, 로그인 연장, 회원 정보 변경, 관심 등록과 해제 |
| 66–67 | 개인 문서 | PDF 보관함, 페이지별 미리보기와 접근 권한 |
| 68–71 | 지원 준비 | 채용 공고, 참고 공시, 최근 이슈, 문서 선택과 모의 지원 |
| 72–76 | 개인 지원 가이드 | 재분석, 핵심 전략, 발췌 대조, 기업 이슈에 맞춘 면접 질문과 문장 첨삭 |
| 77–78 | 가이드 관리 | 지원 검색, 과거 분석 조회와 삭제 범위 |

| 쪽 | 분류 | 기능과 원본 | 화면 수 |
| --- | --- | --- | --- |
| 50 | 기업 탐색 | [첫 화면과 테마 전환](74-view-catalog.md#p50) | 2 |
| 51 | 기업 탐색 | [전체 기업 달력과 법인 검색](74-view-catalog.md#p51) | 2 |
| 52 | 기업 탐색 | [목록을 넘길 때 먼저 보여 주는 공시](74-view-catalog.md#p53) | 4 |
| 53 | 기업별 공시 | [카카오뱅크 공시 22건의 분류와 검색](74-view-catalog.md#p56) | 2 |
| 54 | 기업별 공시 | [공시 원문 열람과 두 건의 수동 비교](74-view-catalog.md#p58) | 2 |
| 55 | 기업별 공시 | [공시 목록과 정기보고서의 개별 갱신](74-view-catalog.md#p59) | 3 |
| 56 | 정기보고서 비교 | [비교 기준을 넓힌 카카오뱅크 사례](74-view-catalog.md#p60) | 2 |
| 57 | 정기보고서 비교 | [국민은행의 이번 변화와 이전 업데이트](74-view-catalog.md#p62) | 3 |
| 58 | 정기보고서 비교 | [변화 미검출과 비교 자료 부족](74-view-catalog.md#p65) | 3 |
| 59 | 공개 AI 분석 | [변화 해석과 추가 감지가 사용하는 근거](74-view-catalog.md#p67) | 2 |
| 60 | 공개 AI 분석 | [기타공시의 분석 조건과 중단 기준](74-view-catalog.md#p68) | 2 |
| 61 | 공개 AI 분석 | [사업 내용과 면접 준비의 차이](74-view-catalog.md#p69) | 3 |
| 62 | 계정과 관심 기업 | [이메일 가입과 Google 로그인](74-view-catalog.md#p71) | 2 |
| 63 | 계정과 관심 기업 | [세션 연장과 회원 정보 편집](74-view-catalog.md#p72) | 3 |
| 64 | 계정과 관심 기업 | [관심 기업의 등록과 모아보기](74-view-catalog.md#p74) | 3 |
| 65 | 계정과 관심 기업 | [관심 목록의 빈 상태와 해제](74-view-catalog.md#p75) | 4 |
| 66 | 개인 문서 | [마이페이지의 PDF 보관함](74-view-catalog.md#p77) | 2 |
| 67 | 개인 문서 | [페이지별 PDF 미리보기](74-view-catalog.md#p79) | 3 |
| 68 | 지원 준비 | [직무와 채용 공고 입력](74-view-catalog.md#p80) | 3 |
| 69 | 지원 준비 | [참고 공시와 최근 이슈 수정](74-view-catalog.md#p81) | 2 |
| 70 | 지원 준비 | [보관함 검색과 분석용 PDF 지정](74-view-catalog.md#p82) | 4 |
| 71 | 지원 준비 | [카카오뱅크 데이터센터 운영 관리자 시연 자료](74-view-catalog.md#p83) | 3 |
| 72 | 개인 지원 가이드 | [분석 대기와 재분석 확인](74-view-catalog.md#p86) | 3 |
| 73 | 개인 지원 가이드 | [가이드 첫 화면과 분석 자료](74-view-catalog.md#p87) | 3 |
| 74 | 개인 지원 가이드 | [공시 접수 정보와 보고서 발췌](74-view-catalog.md#p89) | 3 |
| 75 | 개인 지원 가이드 | [삼성전자 모의 지원에서 확인한 기업 이슈](74-view-catalog.md#p90) | 3 |
| 76 | 개인 지원 가이드 | [면접 연습 질문과 지원서 문장 피드백](74-view-catalog.md#p91) | 2 |
| 77 | 가이드 검색과 관리 | [지원 목록에서 필요한 분석 찾기](74-view-catalog.md#p92) | 3 |
| 78 | 가이드 검색과 관리 | [분석 한 건 삭제와 지원 전체 삭제](74-view-catalog.md#p94) | 4 |

## 09 v2 개선 계획

| 쪽 | 항목 | 검토 내용 | 근거 |
| --- | --- | --- | --- |
| 79 | v2 개선 계획 1. 공시 품질과 수집 안정성 | 매일 자료를 확인하는 사용자가 조회 실패와 정상적인 변화 없음의 차이를 알 수 있어야 한다. 먼저 장애를 발견하고 재현할 수 있는 기록을 보강한다. | [68-ai-disclosures.md](68-ai-disclosures.md) · [70-disclosure-batch.md](70-disclosure-batch.md) · [66-disclosure-archive.md](66-disclosure-archive.md) |
| 80 | v2 개선 계획 2. 지원자별 경험 연결과 효과 검증 | 다음 버전은 여러 기기에서 같은 지원 준비를 이어 갈 수 있는지, 기업 이슈에 맞춘 피드백이 실제로 유용한지를 검증하는 데 초점을 둔다. | [50-api-coverage.md](50-api-coverage.md) · [72-issue-guide.md](72-issue-guide.md) · [73-kakaobank-demo.md](73-kakaobank-demo.md) |
