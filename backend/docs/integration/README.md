# 기업 데이터 · 인증/PDF · AI 가이드 통합 검증

가이드 생성과 조회를 처음 사용하는 팀원은 [팀 공유 요약본](guide-http-summary.md)에서 각 기능의 화면, 통과 결과, 사용 순서를 확인할 수 있다. 구현과 저장 결과를 검토할 때는 [팀 공유 상세본](guide-http.md)을 참고한다. 아래는 HTTP API를 연결하기 전의 CLI 검증 기록이다.

2026년 12월 14일, 삼성전자 공시 두 건과 합성 포트폴리오 PDF 한 장으로 실제 GMS 가이드를 만들었다. MySQL에서 다시 읽은 결과 JSON이 생성 시 반환한 JSON 본문과 일치했다. 반환 객체에 추가되는 `guideId`는 테이블의 기본키로 대조했다.

| 구간 | 실행 경로 | 확인한 결과 |
| --- | --- | --- |
| B 회원·문서 | 가입 → 로그인 → PDF 업로드 | 소유자 조회 성공, 미로그인 401, 다른 회원 404. 업로드 및 가이드 입력 PDF의 SHA-256 일치 |
| A 기업·공시 | 삼성전자 검색 → 공시 비교 상세 | 회사 111371, 이전 자료 2 → 현재 자료 7, 비교 2. 현재 공시 요약 및 변경 항목 3개가 DB와 일치 |
| C 지원 건 | 테스트 SQL로 지원 건과 문서 연결 | 지원 건 4133598763794, 문서 2, 회사 111371 |
| D 생성·저장 | Spring Boot의 `GuideDemoRunner` → GMS → MySQL | 실제 `gpt-6-luna` 호출 1회. 기업 이슈 2개, 추천 경험 1개, 면접 질문 2개. 가이드 7304309302730791 |
| 회귀 검증 | Gradle 87개 및 A의 별도 시나리오 6개 | 전부 통과. A 실패·정정 시나리오는 모의 공급자와 실행마다 새로 만든 MySQL에서 검증 |

[공시 원문](https://dart.fss.or.kr/dsaf001/main.do?rcpNo=20261116001482) · [가이드 대조 결과](guide-evidence.json) · [A 회귀 결과](a-regression.json)

![Swagger로 삼성전자 검색 후 받은 HTTP 200 응답](swagger.png)

![Gradle에서 실행한 테스트 결과](gradle.png)

![실제 GMS 응답과 MySQL 대조 기록에서 발췌한 결과](journey.png)

## 팀 코드와 통합본의 차이

첫 검증 커밋은 `integration/abd-local@83692b0`이며, 팀 공유용 브랜치는 `integration/abd`다. 기준 커밋은 A `feat/company-data@10a02ba`, B `feat/auth-pdf@c7d9c71`, D `partDai@dc2d81f`다.

- A·B의 웹 API와 D의 생성 작업이 같은 Spring Boot에서 동작하도록 MyBatis 매퍼 경로, 데이터소스와 실행 프로필을 정리했다.
- B가 저장하는 파일은 임의 이름을 사용한다. D의 통합 모드에서는 `application_documents` 연결과 지원 건·문서의 소유자 일치를 확인한 뒤 B의 파일 서비스를 통해 PDF를 연다. GMS에는 업로드 당시의 파일명을 전달한다. 스키마 및 실행 도구는 통합 브랜치에만 있다.
- 테스트 스크립트가 A의 저장된 `summary`와 `change_summary`를 꺼내 공시 비교 API와 대조하고 D에 전달한다. 공시 출처 URL·접수번호와 이전/현재 자료 ID는 A에서 조회할 수 있다. D의 저장된 회사 근거에는 테이블·필드·인용문만 들어간다.
- 당시 CLI에서 준비하던 가이드 생성·조회와 지원 건 소유권 검사는 이후 HTTP API에 연결했다. C의 지원 건 생성·문서 연결과 A의 근거를 선택해 요청을 만드는 부분은 테스트에서 준비한다.

## 팀원용 테스트

HTTP API 반영 전 공유용 커밋 `4416d54`에서 단위 55개와 통합 35개가 모두 통과했다. 통합 35개에는 실제 MySQL 저장 테스트 7개가 포함된다. 위의 87개는 공시 XML 단위 테스트 3개를 추가하기 전 첫 검증 기록이다.

프로젝트의 `backend`에서 실행한다. Java 21과 Gradle Wrapper를 사용한다.

| 확인할 내용 | 실행 명령 | 준비 사항 |
| --- | --- | --- |
| 공시 XML 파싱·원문 보존, 가이드 입력·결과 검증 | `./gradlew unitTest` | JDK 21 |
| Spring 설정, 인증·문서 API, 모의 HTTP 및 MyBatis 연동 | `./gradlew integrationTest` | JDK 21. MySQL 전용 테스트는 접속 설정이 있을 때 실행 |
| 위 통합 테스트와 실제 MySQL 저장까지 | `./dev/integration-db start` → `./dev/integration-db prepare-guide-test` → `./dev/integration-run integrationTest` | 로컬 MySQL 서버·클라이언트, Python 3.9 이상, macOS 또는 Linux |
| 단위·통합 테스트 전체와 MySQL 저장까지 | `./dev/integration-run test` | 위와 같은 테스트 DB |

새 JUnit 테스트는 `src/test/java`에 둔다. Spring 컨텍스트, HTTP 서버 또는 DB와의 연동을 검사하는 클래스에는 `@Tag("integration")`을 붙인다.

공시 파서의 단위 테스트는 [DartReportXmlTests.java](../../src/test/java/com/ssafy/enterprise/company/DartReportXmlTests.java), 지원 건과 문서 연결 검사는 [LinkedGuideDocumentTests.java](../../src/test/java/com/ssafy/enterprise/guide/ai/LinkedGuideDocumentTests.java), 서비스 간 시나리오는 [integration_abd.py](../../tests/integration_abd.py)에 있다. HTML 결과는 `build/reports/tests/unitTest/index.html`과 `build/reports/tests/integrationTest/index.html`에서 확인한다.

## 재실행

통합 폴더의 `backend`에서 실행한다. 웹 서버는 18194, 검증용 MySQL은 33318을 쓴다. `career_integration`에는 삼성전자 표본과 검증 기록이 있고, `career_guide_test`는 반복 실행 때 초기화하는 D 저장 테스트 전용 DB다.

```sh
export JAVA_HOME="$(/usr/libexec/java_home -v 21)"
./dev/integration-db start
./dev/integration-db prepare-guide-test
./dev/integration-run test
./gradlew bootJar
./dev/integration-run web
```

공유용 브랜치를 처음 받은 팀원은 위 웹 서버를 켜 둔 채 다른 터미널의 `backend`에서 아래 명령을 실행한다. 실행마다 가상 기업과 공시 두 건을 넣고, 회원가입·PDF 업로드·공시 비교 조회·모의 모델 호출·가이드 저장 및 재조회를 검증한다. 공시 수집 단계는 미리 저장해 둔 합성 자료로 대신한다. 개인 DB와 외부 API 키는 필요하지 않다. 합성 회원·문서·가이드는 결과를 확인할 수 있도록 전용 통합 DB에 남긴다.

```sh
python3 tests/integration_abd.py --fixture --storage .local/verification/documents
```

실제 삼성전자 표본으로 검증하려면 삼성전자 자료가 들어 있는 기존 A 개발 DB를 띄우고, `./dev/integration-db seed-samsung <기존-A-backend-절대경로>`로 표본을 한 번 복사한다. 기존 표본이 있으면 보존한다.

[로컬 Swagger](http://127.0.0.1:18194/swagger-ui/index.html)에서 `GET /api/v1/companies`에 `삼성전자`를 입력한다. `companyId=111371`로 상세를 열고 `comparisonId=2`로 공시 비교를 조회할 수 있다.

삼성전자 표본을 준비한 뒤에는 아래 명령으로 합성 회원·PDF와 저장된 공시를 사용해 모의 모델 경로를 재검증한다. 결과와 반환 JSON은 `.local/abd-runs/` 아래에 저장된다.

```sh
python3 tests/integration_abd.py --storage .local/verification/documents
```

실제 GMS 호출까지 재검증하려면 위 명령에 `--live-key-file <개인-env-파일>`을 추가한다. 모의 호출이 성공하면 같은 입력으로 실제 모델을 한 번 호출한다. 웹·DB 인증 정보와 업로드 원본은 각자의 로컬 보관함에 둔다.

```sql
SELECT guide_id, application_id,
       JSON_LENGTH(result_json, '$.companyIssues') AS company_issues,
       JSON_LENGTH(result_json, '$.recommendedExperiences') AS experiences,
       JSON_LENGTH(result_json, '$.interviewQuestions') AS questions
FROM guides WHERE guide_id = 7304309302730791;
```
