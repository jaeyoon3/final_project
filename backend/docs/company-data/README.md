# 기업 데이터 API · 팀 사용 가이드

담당 전승현 · 기업 검색 화면과 개인 가이드에서 쓰는 기업 데이터 백엔드. 기업 검색·선택·공시 비교·법인 매칭·재무 비교·기업 분석 버전까지 구현했다. 이 문서의 검증 범위는 백엔드 API다. Vue 화면과 개인 PDF 가이드의 통합 검수는 서비스 연결 단계에서 진행한다.

## 주요 기능

| 기능 | 팀에서 쓰는 방법 |
|---|---|
| 기업 검색·법인 선택 | 기업명을 부분 검색하고 8자리 DART 고유번호로 동명 법인을 구별한다. 이후 요청은 검색 결과의 내부 `companyId`를 쓴다. |
| 정기공시 요약·이슈 비교 | 검색 결과에서 회사를 선택할 때마다 최신 사업·반기·분기보고서와 본문 정정을 확인한다. 첫 공시는 요약을 저장한다. 이후 새 접수번호가 생기면 마지막 성공 요약과 비교하고, 양쪽 인용문과 출처를 남긴다. |
| 원문 조회·장애 처리 | DART 공개 뷰어와 DB에 저장한 XML 원문을 모두 열 수 있다. 다음 수집이나 모델의 인용 검증이 실패해도 직전 성공본을 다시 읽을 수 있다. |
| 법인개황·재무 | OpenDART와 금융위의 13자리 법인등록번호를 대조한다. 재무는 최근 두 사업연도의 매출·영업이익을 같은 연결/별도 기준·기간·통화에서 비교하고 금액과 출처를 반환한다. |
| 기업 분석 버전 | 공시의 사업 문단에서 GMS가 고른 인용을 원문과 대조하고 재무 근거와 함께 저장한다. 같은 입력·모델의 결과는 재사용한다. 생성한 버전은 다시 모델을 호출하지 않고 조회할 수 있다. |

## 로컬 실행

팀 브랜치는 Java 21, Spring Boot 4.2.0, Spring Batch 6.1.0, Gradle Wrapper 9.9.3, MyBatis와 MySQL을 사용한다. 프로젝트 전용 DB 스크립트는 macOS/Linux, Python 3, PATH에서 실행 가능한 MySQL 9.7 `mysqld`·`mysql`을 전제로 한다. 명령은 저장소 루트에서 시작한다.

MySQL JDBC 드라이버는 팀 스타터처럼 Spring Boot가 버전을 관리한다. Boot 4.2.0으로 만든 실행 JAR에는 Connector/J 26.10.0이 포함되며, MySQL 9.7.4에서 기업 데이터 시나리오 6종을 검증했다.

```sh
cd backend
# macOS에서 Java 21 선택. Linux에서는 설치한 JDK 21의 JAVA_HOME을 지정한다.
export JAVA_HOME="$(/usr/libexec/java_home -v 21)"
export PATH="$JAVA_HOME/bin:$PATH"
./gradlew build
./dev/db start
(umask 077 && cp -n .env.example .env.local)
```

DB 스크립트가 이 체크아웃의 `backend/.local/` 아래에 전용 데이터와 접속 정보를 만들고 001–015 마이그레이션을 적용한다. 008은 저장된 성공 비교본을 사용해 기존 공시의 가이드용 요약 두 열을 채운다. 기본 DB는 `127.0.0.1:33317/career_dev`다. 같은 컴퓨터에 다른 체크아웃의 전용 DB가 이미 이 포트를 사용 중이면 실행 중인 DB를 확인한다.

| backend/.env.local 설정 | 필요한 작업 |
|---|---|
| `OPENDART_API_KEY` | 법인 목록·정기공시·재무 실자료 수집 |
| `FSC_API_KEY` | 공공데이터포털 ‘금융위원회 기업기본정보’ 일반 인증키의 Decoding 값. 법인번호 매칭 |
| `GMS_API_KEY` | SSAFY GMS에서 기업 분석 생성, 변경된 공시의 근거 비교 |
| `AI_MODEL` | 기본 `gpt-6.1-sol` |

새 DB에는 법인 목록을 **한 번 먼저 적재**한다. 아래 명령이 입력 건수를 출력하고 끝나면 서버를 시작한다. 키를 바꾸면 서버를 재시작한다.

```sh
./dev/run java -jar build/libs/enterprise-0.0.1-SNAPSHOT.jar \
  --spring.main.web-application-type=none --company.import-source=dart
SERVER_PORT=8187 ./dev/run java -jar build/libs/enterprise-0.0.1-SNAPSHOT.jar
```

자기 컴퓨터에서 [Swagger UI](http://localhost:8187/swagger-ui/index.html)를 열어 **Try it out → Execute**로 호출한다. 이미 저장된 결과만 조회할 때는 외부 API를 호출하지 않는다. DB와 키가 없어도 아래의 실제 응답 파일로 기업 상세와 공시 비교 화면을 개발할 수 있다.

## 삼성전자로 따라 하기

1. **검색** · `GET /api/v1/companies?keyword=삼성전자`. 첫 적재 직후에는 `infoType`을 비운다. `corpCode="00126380"`인 결과의 `companyId`를 복사한다. 아래 경로에서 `{id}`는 그 값이다.
2. **선택** · `POST /api/v1/companies/{id}/select`를 본문 없이 호출한다. `comparison.current`는 최신 요약, `previous`는 직전 성공 요약, `issues[]`는 양쪽 공시에서 확인한 변경과 인용이다. 첫 저장에는 이전 요약이 비어 있다. 다시 선택해 접수번호가 같으면 `comparisonStatus=CACHED`다.
3. **상세·원문** · `GET /api/v1/companies/{id}`의 `disclosures[]`를 읽는다. `sourceUrl`은 DART 공개 뷰어, `originalUrl`은 우리 서버의 저장 XML이다. `originalUrl` 뒤에 `?download=false`를 붙이면 브라우저에서 텍스트로 읽는다.
4. **기업 분석 준비** · 새 DB에서 법인개황과 두 해의 재무까지 필요하면 먼저 `POST /api/v1/companies/{id}/profile/refresh`, `POST /api/v1/companies/{id}/financials/refresh`를 호출한다. 이어서 `POST /api/v1/companies/{id}/analyses`로 기업 분석을 생성한다. 새 버전은 201, 같은 입력의 기존 버전은 200이다.
5. **가이드 인계** · 기업 분석 고정 버전은 화면에서 재무와 인용을 조회할 때 사용한다. D의 가이드 입력은 마지막 성공한 비교의 현재 공시에 저장된 `company_sources.summary`와 `change_summary`다. B가 관리하는 지원자 PDF는 원본 파일로 전달한다. [D 입력 계약](https://github.com/jaeyoon3/final_project/blob/dc2d81f577/backend/docs/guide-contract.md)

### 공시 비교와 D 가이드 입력

기업 상세의 `disclosures[]`는 보고서마다 접수번호와 원문 URL을 제공한다. 기업 선택의 `comparison.previous`·`current`에서 직전·최신 보고서를, `issues[]`에서 각 변경점의 양쪽 인용과 출처를 확인한다.

`POST /{id}/select`에서 비교에 성공하면 결과와 두 요약을 한 번에 저장한다. 공시 원문만 갱신하는 `POST /{id}/refresh` 다음에는 기업 선택 단계를 거쳐야 새 공시의 요약이 생긴다. `summary`는 현재 보고서 요약이고 `change_summary`는 검증된 이슈 설명을 순서대로 한 줄씩 이은 값이다. 기준 공시(`BASELINE`)와 검증된 변화가 없는 공시(`NO_VERIFIED_CHANGE`)는 `change_summary=NULL`이다. 새 비교가 실패한 경우 이전 성공본에서 읽는다. 성공본을 찾을 수 없으면 D 입력에서 `company_report`를 비운다. 마지막 성공본 조회 SQL은 [Workbench 예제](../../queries/기업과%20공시%20조회.sql)에 있다.

### 기업 상세의 AI 감지와 공시 분석

기업 상세의 [자동 비교](../../db/010-disclosure-changes.sql)는 모델을 호출하지 않는다. 사용자가 직접 요청하는 다음 두 기능은 신규 분석 시 `AI_MODEL`과 GMS 설정을 사용한다. 비로그인 GET도 공개 결과를 읽는다. 생성은 JWT 인증을 거친 POST만 허용한다. 같은 조건이면 0건을 포함한 기존 검토 결과를 반환한다.

- [012 AI 변화 감지](../../db/012-disclosure-deep-comparisons.sql)는 직전과 기준 정기보고서의 같은 절에서 최대 6쌍의 발췌를 대조한다. 자동 비교의 기존 문구를 제외한다. 비교할 추가 문구가 없으면 422다.
- [013 공시 분석](../../db/013-disclosure-briefs.sql)은 같은 기업·연도의 최신 정기보고서 최대 1건과 투자·계약·자산양도 등 주요 공시 최대 3건에서 검증한 발췌를 사용한다. 정기보고서가 없어도 분석할 수 있다. 대상이 없으면 `NO_SOURCE`다.

[실제 화면과 예스24 복구 기록](../../../docs/68-ai-disclosures.md) · [012·013 공개 결과 ERD](erd-disclosure-ai.svg)

### 시장 공시 저장과 비교 범위

[011 일별 집계·목록](../../db/011-disclosure-days.sql) · [실행 옵션과 API 검증](../../../docs/66-disclosure-archive.md) · [통합 ERD](erd-team-jj.svg)

오늘 접수 중인 시장 자료는 서버 메모리에서 최대 10분간 사용하고 한국 시간 자정을 넘겨 재사용하지 않는다. 과거 일별 자료는 011 DB를 먼저 읽고, 미보관·장애 시 메모리와 OpenDART를 이용한다. 과거 메모리 보관 시간은 24시간이다. 개별 기업 연간 공시의 일반 조회는 24시간이다. 기업 단위의 수동 갱신은 날짜 전체의 저장 여부에 영향을 주지 않는다.

기본·확대에서 뚜렷한 변화가 없으면 같은 절·법인·하위 제목의 문장과 두 열 표 항목을 기업명에 관계없이 대조한다. 날짜·분기 표기나 장식 문자만 바뀐 경우와 대응 관계가 모호한 경우를 제외한다. 자동 비교 규칙은 period-changes-v8이다. 업종명이 붙은 절 제목도 인식하고, ‘판매 진행중’과 ‘판매중’ 같은 표현 정리는 제외한다. checkedAgainst는 기준 보고서와 실제 대조를 마친 상대 문서만 담는다. 두 건 이상이면 원문과 접수일을 펼쳐 볼 수 있다. 미검출 시에는 기본으로 펼친다. 이전 업데이트용으로만 읽은 문서와 실패한 조회는 제외한다.

Vue 기업 상세에서는 `GET /{id}/disclosures/changes?year=2026`을 사용한다. 접수 목록에서 비교할 보고 기간을 정한 뒤 [010 저장소](../../db/010-disclosure-changes.sql)의 완료 결과를 재사용한다. 실제 참조한 보고서 후보와 이전 연도 사용 여부가 입력 해시에 들어간다. 기업 ID·선택 연도·입력 해시·규칙 버전이 같으면 첫 성공본을 유지한다. 직전 비교와 확대 비교, 이전 업데이트, 최신 주제가 한 응답에 함께 남는다.

지원자가 공시를 골랐다면 가이드 생성 시 기업의 접수 목록과 대조한다. 두 접수번호가 모두 선택·검증된 비교만 변화 근거로 전달한다. 기업 선택의 요약 이력은 007, 사용자가 요청한 공통 AI 해석은 009, 자동 비교는 010에 각각 보관한다.

### 정기 수집 · 2026년 12월 23일

- **실행 준비**　OpenDART 키와 MySQL을 설정하고 [014 Spring Batch 이력](../../db/014-disclosure-batch.sql)과 [015 기업 대기열](../../db/015-disclosure-company-queue.sql)을 적용한다. 기본값은 비활성이다. 수집 담당 서버를 시작할 때 `--disclosure.batch.enabled=true`를 전달한다. 과거 일별 목록을 한 번 채우는 `--disclosure.backfill.enabled=true`와 동시에 켜면 기동할 수 없다.
- **일정**　한국 시간 매일 01시에 전날 목록을 저장한다. 일요일 02시에 직전 9일을 대조하고 02시 30분부터 20분 간격으로 기업 6개 그룹을 처리한다. 04시 30분에는 미완료 작업을 확인한다. 서버 기동 후에는 누락 구간을 확인한다.
- **저장 범위**　시장 전체 접수일의 완료 여부는 011, 작업과 단계별 이력은 014, 새 정기보고서와 본문 정정의 처리 상태는 015에서 확인한다. 기존 010의 검증된 자동 비교 결과를 공유한다. 배치에는 개인 문서를 전달하지 않으며 GMS도 호출하지 않는다.

[수집 일정과 수동 갱신 범위](../../../docs/51-batch.md) · [실행과 장애 복구](../../../docs/70-disclosure-batch.md) · [배치 ERD](erd-disclosure-batch.svg)

[013까지의 업무 ERD](erd-team-jj.svg) · [자동 비교 상세 ERD](erd-disclosure-changes.svg) · [저장 구조와 검증](../../../docs/63-erd.md)

이전 설계 자료는 [당시 팀 공통 ERD](erd-team.svg)와 [당시 기업 데이터 ERD](erd-company.svg)에 보존했다.

## API 목록

공통 접두사는 `/api/v1/companies`다. 행의 괄호는 개별 HTTP 요청 수다.

| 용도 | 경로 |
|---|---|
| 기업 목록·상세 (2) | `GET /api/v1/companies`, `GET /{id}` |
| 연도별 공시 목록·수동 갱신 (2) | `GET /{id}/disclosures/calendar`, `POST /{id}/disclosures/calendar/check`. 선택 연도를 `year`로 보낸다. |
| 자동 비교 (1) | `GET /{id}/disclosures/changes?year=YYYY`. 저장한 결과가 유효하면 원문 XML을 다시 요청하지 않는다. |
| 공통 AI 해석 (2) | `GET /{id}/disclosures/changes/interpret`로 저장본을 읽고 로그인 후 `POST`로 생성을 요청한다. |
| AI 변화 감지 (2) | `GET`·`POST /{id}/disclosures/changes/deep`. `year`와 기본 비교의 두 접수번호(`previousRceptNo`, `currentRceptNo`)를 보낸다. |
| AI 공시 분석 (2) | `GET`·`POST /{id}/disclosures/brief`. `year`와 `focus`를 보낸다. 사업 내용은 `BUSINESS`, 면접 준비는 `INTERVIEW`를 쓴다. |
| 선택·원문 수집 (2) | `POST /{id}/select`, `POST /{id}/refresh`. select는 기업 선택 때마다 목록을 확인한다. refresh는 기본 24시간 캐시를 쓰는 별도 공시 갱신이다. |
| 공시 비교 이력·고정본 (2) | `GET /{id}/disclosure-comparisons`, `GET /{id}/disclosure-comparisons/{comparisonId}` |
| 저장 원문 (1) | `GET /{id}/disclosures/{sourceId}/original` |
| 법인개황 (2) | `POST /{id}/profile/refresh`, `GET /{id}/profile` |
| 재무 (2) | `POST /{id}/financials/refresh`, `GET /{id}/financials` |
| 기업 분석 (3) | `POST /{id}/analyses`, `GET /{id}/analyses`, `GET /{id}/analyses/{version}` |

[OpenAPI YAML](companies.openapi.yaml) · [삼성전자 공시 비교 JSON](삼성전자-공시비교.json) · [삼성전자 기업 분석 v1 JSON](삼성전자-기업분석-v1.json)

## 검증한 예시

- **가상 공시** · 첫 선택에서 생산 거점 1곳을 저장했다. 다음 선택 사이에 2곳과 3곳 공시가 접수되자 **1곳 → 3곳**을 비교했다. 잘못된 모델 인용과 공급처 오류 뒤에도 마지막 성공본이 유지됐다. 9회 선택 동안 목록 확인 9회, 원문 수집 4회, 모델 호출 3회였다.
- **삼성전자 실자료** · 2025년 12월 결산 사업보고서와 2026년 9월 분기보고서를 비교해 전체 종속기업 수 308개와 305개의 기재 문단을 연결했다. 각 개발 DB에서 내부 ID는 달라질 수 있다. [이전 공시](https://dart.fss.or.kr/dsaf001/main.do?rcpNo=20260310002820) · [최신 공시](https://dart.fss.or.kr/dsaf001/main.do?rcpNo=20261116001482)

다음 명령은 `backend`에서 실행한다. 격리 MySQL과 모의 공급처를 사용하므로 실서비스 키가 필요 없다.

```sh
python3 tests/disclosure_flow.py --jar build/libs/enterprise-0.0.1-SNAPSHOT.jar \
  --evidence /tmp/disclosure-flow.json
```
