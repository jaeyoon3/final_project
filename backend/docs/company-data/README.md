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

팀 브랜치는 Java 21, Spring Boot 4.2.0, Gradle Wrapper 9.9.3, MyBatis와 MySQL을 사용한다. 프로젝트 전용 DB 스크립트는 macOS/Linux, Python 3, PATH에서 실행 가능한 MySQL 9.7 `mysqld`·`mysql`을 전제로 한다. 명령은 저장소 루트에서 시작한다.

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

DB 스크립트가 이 체크아웃의 `backend/.local/` 아래에 전용 데이터와 접속 정보를 만들고 001–007 마이그레이션을 적용한다. 기본 DB는 `127.0.0.1:33317/career_dev`다. 같은 컴퓨터에 다른 체크아웃의 전용 DB가 이미 이 포트를 사용 중이면 실행 중인 DB를 확인한다.

| backend/.env.local 설정 | 필요한 작업 |
|---|---|
| `OPENDART_API_KEY` | 법인 목록·정기공시·재무 실자료 수집 |
| `FSC_API_KEY` | 공공데이터포털 ‘금융위원회 기업기본정보’ 일반 인증키의 Decoding 값. 법인번호 매칭 |
| `GMS_API_KEY` | SSAFY GMS에서 기업 분석 생성, 변경된 공시의 근거 비교 |
| `AI_MODEL` | 기본 `gpt-6-luna` |

새 DB에는 법인 목록을 **한 번 먼저 적재**한다. 아래 명령이 입력 건수를 출력하고 끝나면 서버를 시작한다. 키를 바꾸면 서버를 재시작한다.

```sh
./dev/run java -jar build/libs/enterprise-0.0.1-SNAPSHOT.jar \
  --spring.main.web-application-type=none --company.import-source=dart
SERVER_PORT=8187 ./dev/run java -jar build/libs/enterprise-0.0.1-SNAPSHOT.jar
```

자기 컴퓨터에서 [Swagger UI](http://localhost:8187/swagger-ui/index.html)를 열어 **Try it out → Execute**로 호출한다. 이미 저장된 결과만 조회할 때는 외부 API를 호출하지 않는다. DB와 키가 없어도 아래의 실제 응답 파일로 화면과 가이드 입력을 먼저 개발할 수 있다.

## 삼성전자로 따라 하기

1. **검색** · `GET /api/v1/companies?keyword=삼성전자`. 첫 적재 직후에는 `infoType`을 비운다. `corpCode="00126380"`인 결과의 `companyId`를 복사한다. 아래 경로에서 `{id}`는 그 값이다.
2. **선택** · `POST /api/v1/companies/{id}/select`를 본문 없이 호출한다. `comparison.current`는 최신 요약, `previous`는 직전 성공 요약, `issues[]`는 양쪽 공시에서 확인한 변경과 인용이다. 첫 저장에는 이전 요약이 비어 있다. 다시 선택해 접수번호가 같으면 `comparisonStatus=CACHED`다.
3. **상세·원문** · `GET /api/v1/companies/{id}`의 `disclosures[]`를 읽는다. `sourceUrl`은 DART 공개 뷰어, `originalUrl`은 우리 서버의 저장 XML이다. `originalUrl` 뒤에 `?download=false`를 붙이면 브라우저에서 텍스트로 읽는다.
4. **기업 분석 준비** · 새 DB에서 법인개황과 두 해의 재무까지 필요하면 먼저 `POST /api/v1/companies/{id}/profile/refresh`, `POST /api/v1/companies/{id}/financials/refresh`를 호출한다. 이어서 `POST /api/v1/companies/{id}/analyses`로 기업 분석을 생성한다. 새 버전은 201, 같은 입력의 기존 버전은 200이다.
5. **가이드 인계** · `GET /api/v1/companies/{id}/analyses/{version}`의 `summary`, `sources[]`, `financialMetrics[]`를 읽는다. 가이드 담당은 `companyAnalysisId`와 `version`을 고정해 저장한다. 지원자 PDF는 B가 관리하는 원본 파일이고, D가 소유권을 확인해 채용공고·기업 분석과 함께 모델에 첨부하는 계약이다.

**두 결과의 ID는 구별한다.** ‘이전 대비 무슨 일이 달라졌나’는 `comparisonId`로 저장한 공시 비교에서, ‘개인 가이드가 어떤 기업 데이터를 사용했나’는 고정한 기업 분석 버전에서 확인한다. `refreshStatus=FAILED` 또는 `comparisonStatus=FAILED/SKIPPED`이면 이번 시도가 실패한 것이다. 본문에 이전 성공 결과가 있으면 마지막 확인 시각 및 오류와 함께 표시한다.

### 개인 가이드에 공시 여러 건 넘기기

저장된 보고서 목록은 기업 상세의 `disclosures[]`에 있다. 보고서마다 `sourceId`, `rceptNo`, `sourceUrl`이 있다. 최신 변화를 설명하려면 기업 선택 응답의 `comparison` 또는 저장된 비교 상세를 함께 사용한다. `previous`와 `current`는 각 보고서의 요약·URL을, `issues[]`는 두 보고서 사이에서 확인한 변화와 양쪽 인용 근거를 담는다.

삼성전자 비교 2번에는 사업보고서와 분기보고서 URL 2개, 검증된 이슈 3개가 있다. 첫 공시는 `assessment=BASELINE`, `previous=null`, `issues=[]`이며 현재 보고서 링크는 남는다. 두 공시를 비교해도 발췌 범위에서 변화를 확인하지 못하면 `NO_VERIFIED_CHANGE`와 빈 이슈 배열을 반환한다. AI에 전달할 때는 URL과 요약·인용문을 함께 넘긴다. 표시용 변경 문장은 `issues[].description`을 사용하면 된다.

## API 목록

공통 접두사는 `/api/v1/companies`다. 행의 괄호는 개별 HTTP 요청 수다.

| 용도 | 경로 |
|---|---|
| 기업 목록·상세 (2) | `GET /api/v1/companies`, `GET /{id}` |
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
