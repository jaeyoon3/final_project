# JOB초투성이 백엔드 최적화 기록

**기업 검색은 연속 탐색과 페이지 이동을 분리했다. 공시는 집계와 원문 조회를 나눴고, 지원 가이드는 저장한 결과를 다시 열 때 모델을 호출하지 않는다.** 각 화면에서 필요한 데이터와 갱신 시점을 기준으로 API를 선택한다.

아래 **실측**은 기존 브랜치에 보존된 실험 결과다. **현재 구현**은 이 저장소의 코드와 테스트를 기준으로 설명한다. 캐시 유효 시간과 동시 처리 한도는 설정값이며, 통합 후 운영 환경의 응답시간이나 처리량은 아직 측정하지 않았다.

## 1. A · 기업 검색

### 화면 요구에 따라 조회 방법을 나눈 이유

| 사용 목적 | 호출 방법 | 서버 처리 |
| --- | --- | --- |
| 전체 건수 표시, 특정 페이지 이동 | `GET /api/v1/companies?page=0&size=20` | 정렬 후 `LIMIT/OFFSET`으로 목록을 읽고 같은 조건으로 `COUNT(*)`를 실행한다. |
| 다음 결과 이어보기 | `GET /api/v1/companies/scroll?keyword=삼성전자&size=20` | `size + 1`행으로 다음 결과 유무를 판단한다. 화면에 반환한 마지막 행으로 커서를 만든다. |

두 경로 모두 기업명, 기업 ID 순으로 정렬한다. 이어보기는 앞서 읽은 이름보다 뒤에 있거나 같은 이름에서 ID가 더 큰 행을 읽는다. 검색어·지역·자료 유형·크기가 달라지면 커서를 버리고 처음부터 조회한다. [조회 서비스](../backend/src/main/java/com/ssafy/enterprise/company/CompanySearchService.java) · [커서 검증](../backend/src/main/java/com/ssafy/enterprise/company/CompanySearchCursor.java)

동명 법인 71·72·73 중 71을 읽은 직후 앞에 정렬되는 74를 추가한 실험에서, 번호 조회는 71을 다시 반환했고 이어보기는 72와 73을 차례로 반환했다. 새로 추가된 74는 검색을 다시 시작해야 보인다. 조회 중 기업명이나 필터 대상 속성이 변하면 결과 범위도 달라질 수 있다. [재현 절차와 화면](../backend/docs/integration/company-search-cursor.md)

### 원래 브랜치에서 어떤 후보를 채택했나

| 단계 | 비교 대상과 실측 결과 | 설계에 반영한 판단 |
| --- | --- | --- |
| [초기 SQL 실험 기록](../backend/docs/integration/company-search-benchmark.md) · `3cf291c` | `1d9af4a` 기준으로 검색어별 25회 측정했다. ‘삼성전자’ 목록 SQL p95가 139.67 → 44.51ms였다. ‘전’은 0.57 → 0.93ms였고 별도 전체 건수 쿼리가 41.17ms였다. | 이름과 ID로 페이지를 먼저 정한 뒤 상세 열을 조회하면 일치 항목이 적을 때 유리했다. 흔한 검색어에서는 건수 계산도 큰 비용이었다. |
| [시험용 매퍼 HTTP 비교](../backend/docs/integration/company-search-http-comparison.md) · `a66f5df` | 같은 JAR에서 매퍼만 바꿨다. 8개 조건, 두 차례 본측정 2,560건의 오류·응답 불일치가 0건이었다. ‘삼성전자’ 단일 요청 p95는 179.22 → 84.92ms, 재측정은 181.90 → 88.88ms였다. | 공시 필터에서는 두 번 모두 느려졌다. 동시 작업자 4명 재측정은 5.01 → 6.71ms였다. 후보를 모든 검색에 적용하는 방안은 보류했다. |
| [커서 API 도입](../backend/docs/integration/company-scroll-performance.md) · `b685eca` | 같은 서버에서 페이지 번호와 이어보기 API를 비교했다. 전체 건수 계산 여부와 조회 SQL이 함께 달라졌다. | 필터 없는 키워드 이어보기에서 이름·ID를 먼저 조회하고 기본 키로 상세 정보를 가져온다. 지역·자료 유형 필터가 있거나 키워드가 비면 직접 조회한다. |

현재 [MyBatis 매퍼](../backend/src/main/resources/mapper/CompanyMapper.xml)는 8자리 숫자를 법인 고유번호로 정확히 조회하고, 기업명에는 부분 일치 조건인 `LOCATE`를 쓴다. [기업명·ID 복합 인덱스](../backend/db/001-company-directory.sql)는 정렬과 선조회에 쓰인다. 초기 ‘삼성전자’ 실험에서는 두 SQL 모두 인덱스 항목 120,258개를 확인했다. 선조회는 상세 열을 읽는 범위를 줄여도 부분 문자열 탐색 비용을 없애지는 못한다.

### 커서 API의 HTTP 실측

법인 120,258곳을 적재한 로컬 MySQL 9.7.4와 Java 21 환경에서 같은 JAR로 비교했다. 조건 7개, 작업자 1명·4명, API 2개에 대해 각 3회 준비 후 40회 측정했다. 두 실험을 합쳐 본측정 2,240건과 준비 168건 모두 HTTP 200이었고 기업 필드·순서와 마지막 묶음 판단이 일치했다. p95는 40개 응답시간을 정렬한 38번째 값이다.

| 검색 조건 · 20건씩 | 동시 작업자 | 1차 p95, 번호 → 커서 (ms) | 재측정 p95, 번호 → 커서 (ms) |
| --- | ---: | ---: | ---: |
| 삼성전자 · 첫 화면 | 1 | 181.63 → 46.52 | 209.39 → 46.32 |
| 삼성전자 · 공시 필터 | 1 | 2.90 → 2.56 | 2.97 → 2.46 |
| 전 · 201번째 묶음 | 1 | 104.98 → 2.83 | 108.66 → 2.89 |
| 전 · 첫 화면, 혼합 요청 | 4 | 50.23 → 3.08 | 51.98 → 66.94 |

**201번째 묶음은 직전 커서를 가진 상태**에서 측정했다. 커서를 얻기 위해 앞선 200번의 요청으로 법인 4,000곳을 읽는 데 각각 705.01ms와 692.46ms가 걸렸다. 이는 회차당 한 번 관찰한 총 경과 시간이다. 처음부터 201페이지로 바로 이동할 때는 번호 조회 한 번으로 충분하다.

‘전’ 첫 화면은 혼합 부하 재측정에서 커서가 더 느렸다. 두 번의 결과만으로 원인을 특정할 수 없다. 측정 구간은 로컬 HTTP 연결 시작부터 응답 본문 수신 완료까지이며 브라우저 렌더링은 포함하지 않는다. 가상 포트폴리오의 ‘180 → 72ms’는 프로젝트 벤치마크에서 제외한다.

[조건별 그래프](../backend/docs/integration/test-captures/company-scroll-http-p95.png) · [1차 원자료](../backend/docs/integration/company-scroll-http-evidence.json) · [재측정 원자료](../backend/docs/integration/company-scroll-http-repeat.json) · [실행 SQL](../backend/docs/integration/company-scroll-sql.json)

## 2. A · OpenDART 수집과 재사용

[법인 목록 적재](../backend/src/main/java/com/ssafy/enterprise/company/CorpDirectory.java)는 ZIP에서 XML을 스트림으로 읽고 최대 500행씩 한 SQL로 삽입·갱신한다. 압축본은 40MiB, XML은 160MiB로 제한하고 무결성 검사 실패 시 전체 트랜잭션을 되돌린다. 500행은 SQL 묶음 크기이며 커밋 단위는 파일 하나다.

아래 경로는 `/api/v1` 기준이다. **캐시 만료 후 다음 요청이 들어올 때** 다시 조회한다. 만료 시간마다 모든 기업을 자동 수집하지 않는다.

| 경로 | 현재 구현 | 비용과 한계 |
| --- | --- | --- |
| [GET /disclosures/activity](../backend/src/main/java/com/ssafy/enterprise/company/MarketActivityController.java) | 오늘 포함 365일 중 한 요청에 1~28일의 지분 제외 건수를 반환한다. 겹치는 날짜는 진행 중인 작업도 공유한다. | 작업자 3개, 대기·진행 합계 최대 56일이다. 오늘은 10분, 지난날은 24시간 재사용하며 자정을 넘긴 당일 집계는 다시 받는다. |
| [GET /disclosures/market](../backend/src/main/java/com/ssafy/enterprise/company/MarketDisclosureController.java) | 최근 28일의 건수와 날짜별 최신 10건을 제공한다. 전체와 지분 제외 결과를 따로 보관한다. | 기본 요청의 수집 제한은 25초, 지분 제외는 50초다. 지분을 뺀 뒤 미리보기 10건을 채우려면 추가 페이지가 필요할 수 있다. |
| [GET /disclosures/day](../backend/src/main/java/com/ssafy/enterprise/company/DisclosureDayController.java) | 선택한 날짜의 전체 목록을 검증하고 지분을 제외한 후 10건씩 잘라 반환한다. | 최초 요청은 전체 페이지를 읽는다. 필터 적용 전 최대 10,000건, 날짜별 캐시 16개, 동시 수집 2개다. |
| [GET /companies/{id}/disclosures/calendar](../backend/src/main/java/com/ssafy/enterprise/company/DisclosureCalendarController.java) | 올해와 직전 두 해의 목록을 기업·연도·지분 제외 조건별로 24시간 보관한다. 같은 조건의 수집을 공유한다. | 최대 32개 결과와 동시 수집 4개로 제한한다. `POST …/calendar/check`는 수동 확인 성공본을 60초간 재사용하고 실패 시 이전 성공본을 유지하며 15초간 재시도를 제한한다. |
| [POST /companies/{id}/refresh](../backend/src/main/java/com/ssafy/enterprise/company/CompanyRefreshService.java) | 최근 2년의 정기보고서와 본문 정정을 확인한다. 성공 후 기본 24시간은 저장본을 쓰고 같은 기업의 진행 중인 수집에는 합류한다. | 기업별 작업 소유권을 DB에서 확보하고 네트워크 대기 중에는 행 잠금을 풀어 둔다. 직전 수집이 실패한 경우 재확인한다. |

**지분 제외 건수의 계산**은 전체 첫 페이지의 `total_count`에서 지분공시 D와 거래소 지분공시 I004의 접수번호 합집합 크기를 뺀 값이다. [실제 페이지 파서](../backend/src/main/java/com/ssafy/enterprise/company/DartCalendarClient.java)를 사용한 [모의 응답 테스트](../backend/src/test/java/com/ssafy/enterprise/company/MarketActivityTests.java)에서는 과거 하루 10,000건 중 D 101건, I004 2건, 중복 1건을 반영해 9,898건을 반환한다. 요청은 전체 첫 페이지 1회와 두 분류 3회로 총 4회다. 오늘은 마지막에 전체 건수를 한 번 더 대조한다. 집계 중 값이 달라지거나 일부 날짜 수집이 실패하면 502를 반환하며 0건으로 채우지 않는다.

**호출량 추정**으로 365일을 28일씩 순서대로 읽으면 클라이언트 요청은 14회다. 외부 호출은 캐시가 없는 과거 하루에 공시가 없으면 1회, 공시가 있고 두 제외 분류가 각각 한 페이지에 들어가면 3회다. 지분공시가 많으면 페이지 수만큼 늘어난다. [공시 클라이언트](../backend/src/main/java/com/ssafy/enterprise/company/DartCalendarClient.java)는 법인 코드가 없는 시장 요청 사이에 최소 150ms의 간격을 둔다. 이 값은 요청 간격이며 외부 서비스의 가용성을 보장하지 않는다. 세 시장 API의 메모리 캐시는 각각 독립적이며 서버 재시작이나 여러 인스턴스 간에는 공유되지 않는다.

**원문과 분석 결과도 구분한다.** [기업 선택](../backend/src/main/java/com/ssafy/enterprise/company/DartReportClient.java)에서는 최신 접수번호가 저장본과 같으면 원문 다운로드를 생략할 수 있다. [보고서 변경점](../backend/src/main/java/com/ssafy/enterprise/company/DisclosureChangeController.java)은 비교 대상이 있는 경우 같은 기업·연도·보고서 조합의 정상 결과를 24시간, 근거 부족 결과를 5분 재사용한다. [기업 분석](../backend/src/main/java/com/ssafy/enterprise/company/CompanyAnalysisService.java)은 자료·모델·프롬프트 버전 등을 포함한 입력 해시로 완료된 분석을 재사용하고 저장 직전 입력 변경을 확인한다.

## 3. B · PDF 업로드와 원본 재사용

- [업로드 서비스](../backend/src/main/java/com/ssafy/enterprise/document/PdfUploadService.java)는 입력 스트림을 파일로 옮기고 PDFBox로 연다. 검증한 파일을 그대로 보관하며 검증이나 [DB 등록](../backend/src/main/java/com/ssafy/enterprise/document/DocumentController.java)에 실패하면 방금 만든 파일을 정리한다. [업로드 설정](../backend/src/main/resources/application.properties)은 파일당 10MB, 요청당 11MB다.
- [문서 조회](../backend/src/main/java/com/ssafy/enterprise/document/DocumentMapper.java)는 목록에 ID와 파일명만 반환한다. 가이드 생성 시 지원 건과 소유자가 일치하는 문서만 [원본 보관함](../backend/src/main/java/com/ssafy/enterprise/document/DocumentFileService.java)에서 읽는다.
- [기존 통합 검증](../backend/docs/integration/pdf-storage.md)은 기본·지정 보관함 두 환경에서 각각 원본 바이트와 해시, 생성 응답과 연속 두 번의 조회, DB 저장값을 대조했다. 이 기록은 원본 재사용의 정합성을 확인한 것이다. [AI 입력 준비](../backend/src/main/java/com/ssafy/enterprise/guide/ai/LocalPdfLoader.java)에서는 PDF를 최대 10MiB까지 메모리에 읽으므로 동시 생성 시 최대 메모리는 별도 측정이 필요하다.

## 4. C · 지원 기록과 버전 관리

[지원 건 서비스](../backend/src/main/java/com/ssafy/enterprise/application/ApplicationService.java)는 수정할 때 본인 소유 행을 잠그고 `expectedRevision`을 비교한다. 불일치는 409로 처리한다. 직무·공고·문서 구성이 같으면 새 버전을 쓰지 않는다. 공고가 바뀔 때만 `postingVersion`을 올리고 문서가 바뀔 때만 연결을 교체한다. [버전 테이블](../backend/db/c-application-revisions.sql)은 지원 건 삭제 시 함께 정리된다.

저장한 JSON을 다시 읽으면 작은 문서 ID가 다른 정수 타입으로 복원될 수 있다. 이때 변경이 없어도 `DOCUMENTS_CHANGED`가 붙던 문제를 정렬된 ID의 정숫값 비교로 수정했다. [통합 테스트](../backend/src/test/java/com/ssafy/enterprise/application/ApplicationApiTest.java)는 작은 ID와 40억을 함께 사용해 순서만 바뀐 경우, 실제 문서 교체, 공고만 수정한 경우, 다른 회원의 접근을 구분한다.

**남은 조회 비용의 추정**은 페이지에 지원 건이 N개일 때 [매퍼](../backend/src/main/java/com/ssafy/enterprise/application/ApplicationMapper.java) 호출이 목록·건수 2회와 각 건의 문서·버전·기업 근거·가이드 4회씩으로 `2 + 4N`회다. 20건이면 82회다. 이는 코드상 호출 횟수이며 MyBatis 캐시를 거친 실제 DB 왕복 횟수와는 차이가 날 수 있다.

## 5. D · AI 생성과 저장본 조회

1. [저장 입력 기반 생성](../backend/src/main/java/com/ssafy/enterprise/application/ApplicationGuideController.java)은 `guide-api` 프로필에서 실행한다. 연결된 본인 PDF 1~3개 중 분석할 한 개를 정하고 저장된 직무·공고·기업 요약과 입력 버전을 읽는다.
2. [모델 호출](../backend/src/main/java/com/ssafy/enterprise/guide/ai/GuideGenerationService.java)은 DB 트랜잭션 밖에서 진행한다. 결과 검증 후 짧은 저장 트랜잭션 안에서 입력이 그대로인지, 해당 회원의 지원 건에 문서가 여전히 연결돼 있는지 [다시 확인](../backend/src/main/resources/mappers/GuideMapper.xml)한다. 생성 중 입력이 바뀌면 저장을 거절해도 이미 발생한 모델 호출 비용은 남는다.
3. 결과를 다시 열 때는 `GET /api/v1/guides/{id}`를 사용한다. [저장본 조회](../backend/src/main/java/com/ssafy/enterprise/guide/persistence/GuideQueryService.java)는 PDF를 읽거나 모델을 호출하지 않는다. 입력 스냅샷이 있으면 [조회 시점의 변경 사유](../backend/src/main/java/com/ssafy/enterprise/guide/api/GuideQueryController.java)를 다시 계산한다. 같은 생성 POST를 반복하면 모델 호출과 저장 행이 늘어날 수 있다.

[기존 A·B·D 검증](../backend/docs/integration/guide-http-summary.md)에서는 합성 PDF 1쪽으로 실제 모델을 호출해 기업 이슈 1개, 추천 경험 1개, 면접 질문 3개를 생성하고 저장본을 다시 조회했다. 당시 지원 건은 SQL로 준비했다. [C 연동 검증](../backend/docs/application-api.md)은 H2와 모의 생성기를 사용했다. 두 기록의 범위가 다르므로 새 생성 경로의 실제 모델 응답시간이나 비용 절감률은 별도 검증 대상이다.

## 다음 측정과 개선 제안

| 우선순위 | 먼저 측정할 항목 | 결과에 따라 검토할 변경 |
| --- | --- | --- |
| 1 | 지원 목록 1·20·100건에서 SQL 실행 횟수, 응답 크기, p95 | 문서·버전·가이드를 지원 ID 묶음으로 읽고 목록에서 불필요한 전체 가이드 JSON 조회를 줄인다. |
| 2 | 공시 API별 캐시 적중률, 날짜당 외부 요청 수, 429·502 비율 | 같은 날짜·필터의 총계 재사용 범위를 넓힌다. 자정 전후와 부분 실패 시 집계 일치도 함께 확인한다. |
| 3 | 검색어 빈도별 SQL 시간, 커넥션 대기, 브라우저 표시 시간 | 혼합 부하에서 느려진 조건을 분리한 뒤 인덱스와 조회 분기 변경 여부를 판단한다. |
| 4 | 동일 입력의 중복 생성 건수, 모델 대기 시간, 입력·출력 토큰 수 | 사용자·지원 건·입력 버전·선택 문서·모델 기준으로 중복 생성을 제어하고 명시적 재생성은 별도로 허용한다. |

검색을 다시 검증할 때는 [커서 재현 스크립트](../backend/tests/verify_company_scroll.py)로 결과 순서를 먼저 확인한 뒤 [측정 절차](../backend/docs/integration/company-scroll-performance.md)와 [벤치마크 코드](../backend/tests/benchmark_company_scroll.py)를 사용한다. ‘전’ 검색 결과가 4,000곳을 넘어야 201번째 묶음까지 비교할 수 있다. 실험 기록에는 데이터 규모·실행 버전·조건·준비 요청·본측정 횟수를 함께 남긴다.


## 결산일과 검색 지연 점검

[실측과 검증 화면](flows.md)에서 외부 연결 중단, 초기 5,000건 제한, 저장한 자료의 범위와 첫 클릭 처리를 확인한다. 완성된 한 글자에 적용하던 250ms 대기를 없앴다. 캐시에는 같은 검색어의 첫 페이지를 30초간 최대 24개 보관한다.
