# 기업 검색에서 다음 결과 이어보기

페이지 번호만으로 이동하면 첫 화면을 읽은 뒤 앞쪽에 새 회사가 들어왔을 때 같은 법인을 두 번 볼 수 있다. 다음 결과를 요청하는 화면에는 마지막 회사의 **이름과 내부 기업 ID**를 기준으로 이어 읽는 API를 추가했다. 기존 페이지 번호 검색은 전체 건수와 임의 페이지 이동에 사용할 수 있다.

## 화면에서 어떤 API를 쓰나

| 화면 동작 | 요청 | 응답에서 읽을 값 |
| --- | --- | --- |
| 전체 건수 표시, N페이지로 이동 | `GET /api/v1/companies`에 `page`, `size` 전달 | `items`, `page`, `size`, `totalElements` |
| 목록 첫 화면, 다음 결과 추가 | `GET /api/v1/companies/scroll`에 검색 조건과 `size` 전달 | `items`, `hasNext`, `nextCursor` |

1. 첫 조회에는 `cursor`를 생략한다. 예를 들어 `GET /api/v1/companies/scroll?keyword=가상산업&size=1`로 조회한다. Swagger에서 **기업 → scrollCompanies**에 해당하는 GET 경로를 열어 **Try it out**으로 실행할 수 있다.
2. `hasNext=true`이면 받은 `nextCursor` 문자열을 그대로 다음 요청의 `cursor`에 넣는다. 검색어·지역·자료 유형·페이지 크기는 그대로 보낸다. 화면은 새 `items`를 이어 붙이고 새 커서로 교체한다.
3. `hasNext=false`, `nextCursor=null`이면 ‘다음 결과’ 버튼을 종료한다. 새로 고침하거나 검색 조건을 바꾸면 목록과 커서를 함께 초기화한다. 잘못된 커서로 `400`과 `field=cursor`가 오면 해당 토큰의 재시도를 멈추고 첫 화면을 다시 불러온다.

QuickStart 샘플은 회사가 한 곳이어서 첫 응답에서 마지막에 도달한다. 아래 캡처는 순서 변화를 확인하려고 임시 MySQL에 가상 회사를 추가한 시험이다.

## 왜 이름과 ID를 함께 쓰나

MySQL은 두 API 모두 이름, 기업 ID 순으로 정렬한다. 이름이 같을 때 ID가 다음 회사를 구분한다. 새 API는 **마지막 이름보다 뒤에 있거나, 같은 이름이고 더 큰 ID인 회사**를 읽는다. 크기보다 한 행 더 가져와 다음 결과가 남았는지 판별한다. 앞선 페이지의 행 수와 전체 건수를 매번 셀 필요가 없다.

필터 없는 회사명 검색은 이름·ID 인덱스에서 이번 묶음을 먼저 정하고 기업의 상세 열을 읽는다. 지역·자료 유형 조건이 있거나 검색어가 비어 있으면 필터를 적용하는 단일 조회를 사용한다. SQL 로그에서 첫 검색·다음 검색·지역·자료 유형·빈 검색어 경로를 확인했다. [최종 JAR에서 실행한 MyBatis SQL](company-scroll-sql.json) · [실제 조회 시간과 깊은 페이지 이동 비용](company-scroll-performance.md)

화면에서 회사를 선택할 때도 이름 대신 `companyId`로 상세를 연다. 컬렉션 앞에 새로 추가된 법인은 새 검색에서 볼 수 있다. 읽는 사이에 이름·지역·자료 유형이 바뀌면 순서나 포함 여부도 바뀐다. 이 방식은 실시간 목록을 이어 읽는 기능이며, 특정 시점의 모든 결과를 고정해야 하는 내보내기에는 별도 스냅샷이 필요하다.

커서는 서버가 발급한 URL용 문자열이다. 검색어의 앞뒤 공백을 정리한 뒤 조건·페이지 크기와 함께 서명을 검증한다. QuickStart의 임시 서명 키가 재시작 때 바뀌면 기존 커서는 첫 조회부터 다시 발급받는다. [API 명세](../company-data/companies.openapi.yaml)

## 수정 전후 Swagger 비교

같은 임시 MySQL에 수정 전 JAR와 수정 후 JAR를 각각 연결했다. 양쪽 Swagger에서 동일 조건을 실행하고 HTTP 상태와 JSON을 확인한 뒤 실제 응답 영역을 캡처했다. 번호 검색은 수정 후 JAR에서도 같은 요청으로 재검증했다. 첫 요청과 다음 요청 모두 구버전 번호 검색 응답과 일치했다. [응답 기록과 JAR 해시](company-scroll-evidence.json)

| 시점 | 구버전 · 번호 검색 | 수정본 · 이어보기 |
| --- | --- | --- |
| ‘가상산업’ 3곳 중 첫 번째 법인 조회 | ID **71**, 전체 3곳 ![번호 검색 첫 조회](test-captures/cursor-01-offset-first.png) | ID **71**, 다음 커서 발급 ![이어보기 첫 조회](test-captures/cursor-02-scroll-first.png) |
| 앞에 정렬되는 ID 74 ‘0가상산업’ 추가 후 다음 기업 조회 | 두 번째 화면에 ID **71**이 다시 나옴, 전체 4곳 ![번호 검색의 중복 응답](test-captures/cursor-03-offset-next.png) | 같은 위치에서 다음 동명 법인 ID **72**를 반환 ![이어보기의 다음 기업](test-captures/cursor-04-scroll-next.png) |

**수정본의 종료·오류 응답**

| 마지막 기업 | 빈 검색 |
| --- | --- |
| 마지막 기업 ID **73**, `nextCursor=null` ![마지막 기업에서 커서 종료](test-captures/cursor-05-scroll-end.png) | HTTP 200, 빈 배열과 `hasNext=false` ![이어보기 빈 결과](test-captures/cursor-08-scroll-empty.png) |

| 조건이 바뀐 커서 | 잘못된 문자열 |
| --- | --- |
| 지역을 바꾼 뒤 이전 커서를 보내면 HTTP 400, `field=cursor` ![조건 변경 후 커서 오류](test-captures/cursor-06-scroll-filter-change.png) | 잘못된 문자열도 HTTP 400, `retryable=false` ![잘못된 커서 오류](test-captures/cursor-07-scroll-invalid.png) |

별도 임시 DB에서도 동일 지역의 `Cafe`와 `café`에 공시를 넣고 검색했다. ID 71의 공시 두 건이 하나의 법인으로 나왔고, 이를 읽은 뒤 해당 법인과 공시를 삭제해도 기존 커서로 ID 72를 읽었다. 실제 `/v3/api-docs`의 필수 응답 필드와 마지막 커서의 null 허용 여부도 대조했다. Gradle 회귀 테스트는 커서 경계·조건·최대 길이 검사를 포함해 **154건 통과**, 실패·건너뜀 0건이다.

## 코드와 검증 기록

| 검토할 부분 | 코드에서 확인할 결정 |
| --- | --- |
| 요청과 오류 | [컨트롤러](../../src/main/java/com/ssafy/enterprise/company/CompanySearchController.java)가 기존 검색과 같은 조건을 받고 잘못된 커서는 400으로 돌려준다. [OpenAPI](../company-data/companies.openapi.yaml)에 응답 필드와 종료 조건을 기록했다. |
| 다음 묶음의 시작점 | [서비스](../../src/main/java/com/ssafy/enterprise/company/CompanySearchService.java)는 요청 크기보다 한 행 더 조회한다. 다음 행이 있으면 **사용자에게 실제로 돌려준 마지막 행**으로 커서를 만든다. |
| 같은 이름과 검색 조건 변경 | [커서 구현](../../src/main/java/com/ssafy/enterprise/company/CompanySearchCursor.java)이 이름과 ID를 함께 보관한다. 서명에는 검색 조건과 페이지 크기가 들어간다. 경계 행이 삭제돼도 그 행을 다시 조회할 필요가 없다. |
| MyBatis가 실제로 실행한 쿼리 | [매퍼 SQL](../../src/main/resources/mapper/CompanyMapper.xml)의 `scroll`과 [JAR 실행 SQL 기록](company-scroll-sql.json)을 함께 본다. 이 변경에는 DB 마이그레이션이 없다. |

2026년 12월 14일 `a66f5df`에서 분기한 기능 커밋 `b685eca`를 다시 검증했다. 결과를 확인하는 순서는 다음과 같다.

1. **Gradle 회귀** — JUnit XML 20개 스위트에서 154건 통과, 실패·오류·건너뜀 각 0건이었다. 기존 150건에 [커서 단위 테스트 4건](../../src/test/java/com/ssafy/enterprise/company/CompanySearchScrollTests.java)이 추가됐다. 네 건은 마지막 표시 행에서 이어 읽기, 정확히 찬 마지막 묶음과 빈 결과 종료, 회사명 최대 길이 왕복, 검색 조건 또는 크기가 달라지면 SQL 실행 전 거절하는 경우다.
2. **HTTP 재현** — 별도 임시 MySQL과 구·신 JAR로 8개 화면 시나리오를 재실행했다. ID 74 삽입 후 실제 DB 순서는 `74, 71, 72, 73`이었다. 응답 상태·내용, 기존 번호 검색과의 일치 여부, 두 JAR의 SHA-256이 [캡처 당시의 기록](company-scroll-evidence.json)과 모두 같았다. 이미지를 다시 찍지는 않았으며 위 8장은 첫 검증 때의 실제 Swagger 화면이다.
3. **성능 원자료 대조** — 예비 1회와 최종 2회의 HTTP 표본에서 중앙값과 p95를 다시 계산해 기록값과 대조했다. 최종 두 회차의 본측정은 2,240건, 준비 요청은 168건이다. 기업 목록과 순서, JAR 해시를 함께 확인했다. [조건별 시간·재현 명령·측정 한계](company-scroll-performance.md)

화면 연결 전에는 팀원이 아래 명령과 Swagger로 API를 시험할 수 있다. 연속 탐색 중 앞에 새로 들어온 법인은 목록을 새로 고칠 때 보인다. 사용자가 처음부터 특정 페이지로 건너뛰어야 하면 기존 번호 검색에서 한 번에 읽는다. Vue 화면에서의 렌더링 시간과 실제 사용자 행동은 이번 측정 범위 밖이다.

## 다시 실행하기

macOS에서 JDK 21, 네이티브 MySQL 서버·클라이언트와 Python을 준비한다. `backend`에서 다음 명령을 실행하면 임시 DB에 가상 기업을 만들고 검증 후 정리한다. 설치된 Docker나 외부 서비스 API 키는 필요하지 않다.

```sh
./gradlew bootJar
python3 tests/verify_company_scroll.py --out build/company-scroll-evidence.json
```

수정 전 JAR를 보관했다면 `--before-jar /path/to/before.jar`를 추가해 예전 앱의 Swagger와 새 앱을 비교한다. 이전 JAR 없이 실행할 때는 현재 앱의 두 경로를 비교한다. 실제 Swagger 캡처가 필요하면 Node에서 `playwright`와 Chromium을 사용할 수 있게 준비하고 `--screenshots build/cursor-captures`를 추가한다. 시스템 Chrome을 사용할 때는 `CHROME_EXECUTABLE`에 실행 파일 경로를 지정할 수 있다. [시나리오 코드](../../tests/verify_company_scroll.py) · [브라우저 캡처 코드](../../tests/capture_company_scroll.cjs)

수정 전 JAR가 없는 팀원은 **저장소 루트**에서 기준 커밋을 별도 작업 폴더에 열 수 있다. 아래는 macOS 터미널에서 같은 두 버전의 응답을 비교하는 명령이다.

```sh
git worktree add --detach ../final_project-before-scroll a66f5df42f3e2c838f011485dea9b8ff4235edc7
(cd ../final_project-before-scroll/backend && ./gradlew bootJar)
cd backend
./gradlew bootJar
python3 tests/verify_company_scroll.py \
  --before-jar ../../final_project-before-scroll/backend/build/libs/enterprise-0.0.1-SNAPSHOT.jar \
  --out build/company-scroll-evidence.json
```
