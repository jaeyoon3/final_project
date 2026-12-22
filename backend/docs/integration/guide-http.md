# 지원 가이드 생성·조회 API 상세본

지원자가 올린 PDF와 지원 직무, 채용공고, 기업 공시 요약을 받아 가이드를 생성한다. 회사 이슈, 지원자 경험과 연결되는 근거, 면접 질문을 저장하고, 지원자가 같은 가이드를 다시 열면 MySQL에 저장된 결과를 반환한다. 기능별 캡처와 Swagger 사용 순서는 [팀 공유용 요약본](guide-http-summary.md)에 있다.

**검증 기준**은 2026년 12월 14일 `integration/abd@1b16d8c`다. 이 커밋은 D의 `partDai@7764c0a` 생성·조회 API에 B의 회원 인증·문서 소유권 검사와 A의 공시 데이터를 연결한다.

| 기능 | HTTP 경로 | 입력과 성공 조건 |
| --- | --- | --- |
| 내 가이드 생성 | `POST /api/v1/applications/{application_id}/guides` | 본인 지원 건과 연결한 PDF로 생성·검증·저장까지 마치면 `201`과 `guideId` 반환 |
| 내 가이드 조회 | `GET /api/v1/guides/{guide_id}` | 같은 회원의 토큰으로 요청하면 `200`과 저장된 가이드 JSON 반환 |

![통합 서버 Swagger의 지원 가이드 생성·조회 경로](guide-http-swagger.png)

## 요청에 필요한 데이터와 담당 범위

| 출처 | 확보하는 데이터 | 통합 검증에서 확인한 경계 |
| --- | --- | --- |
| B 회원·문서 | 로그인 응답의 `accessToken`, 업로드 응답의 `documentId`, 로컬 보관함의 원본 PDF | 본인 지원 건에 연결된 문서여야 한다. 서버가 DB에서 파일명과 저장 경로를 찾고 PDF 원본을 읽는다. |
| A 기업·공시 | 선택 기업의 현재 공시 `company_sources.summary`와 직전 공시 대비 `change_summary` | 검증 스크립트가 저장값을 A의 공시 비교 API 결과와 대조해 D 요청에 담았다. 원문 URL과 접수번호는 A에서 조회한다. |
| C 지원 건 | `applications`의 지원 건·직무·공고, `application_documents`의 문서 연결 | 이 검증에서는 테스트 SQL로 지원 건과 문서 연결을 만들었다. C의 사용자 화면이나 지원 건 생성 API는 별도 연동 대상이다. |
| D 가이드 | 생성 결과, PDF·공시·공고 인용 근거, `guideId` | D는 요청으로 받은 공시 요약과 공고를 사용한다. 이후 공시가 갱신돼도 이 가이드의 GET은 생성 당시 저장한 내용을 반환한다. |

## 생성 요청과 저장 흐름

로그인 응답의 `accessToken`을 로컬 Swagger의 **Authorize → memberJwt**에 입력한다. HTTP 클라이언트를 사용하는 경우 두 요청 모두 `Authorization: Bearer <accessToken>` 헤더를 보내고 POST에는 `Content-Type: application/json`도 지정한다. [로컬 Swagger](http://127.0.0.1:18195/swagger-ui/index.html)

다음은 가상 회사와 지원 건을 사용한 **형식 예시**다. 실제 호출에서는 본인의 지원 건 ID, 그 지원 건에 연결한 문서 ID, 선택한 기업의 실제 공시 요약 및 공고로 바꾼다. 예시에서 POST 경로는 `/api/v1/applications/31/guides`이며 본문의 `application_id`도 31이다.

```json
{
  "application_id": 31,
  "target_role": "백엔드 개발자",
  "user_document": {
    "document_id": 17,
    "file_ref": "F1"
  },
  "company_report": {
    "summary": "가상 기업이 주문 처리 시스템을 운영한다.",
    "change_summary": "이번 공시에 주문 서비스 증설 계획이 추가됐다."
  },
  "posting_text": "Java와 MySQL을 사용해 주문 API를 개발합니다."
}
```

- 필수 입력은 양의 정수 `application_id`, 비어 있지 않은 `target_role`, 양의 정수 `document_id`, 단일 첨부를 가리키는 `file_ref` 값 `F1`이다. PDF의 특정 쪽에 집중하려면 `user_document.page`에 1부터 시작하는 쪽 번호를 넣는다. 서버는 전체 PDF를 첨부하고 쪽 범위를 검사한다.
- `company_report`의 요약 두 필드는 각각 선택 사항이다. 양쪽 모두 비어 있으면 성공 응답의 `companyDataStatus`는 `NO_DATA`, `companyIssues`는 빈 배열이다. 변경 요약이 비어 있으면 비교 근거도 생략한다.
- 공고 본문이 있으면 `recommendationBasis`는 `POSTING`, 생략하면 `ROLE_ONLY`다. 공고 URL만 넣으면 본문을 요청하는 오류가 발생한다. 요청 필드명은 snake_case이고 응답 필드명은 camelCase다.

**서버 처리 순서**

1. 로그인 회원을 확인하고 경로·본문의 지원 건 ID, 문서 참조, 입력 필드를 검증한다.
2. 지원 건 존재 여부, 지원 건과 PDF의 연결, 로그인 회원과 각 소유자의 일치를 확인한다. B가 보관한 원본 PDF의 구조·크기·쪽 수를 확인하고 PDF와 공시·직무·공고 정보를 GMS에 보낸다. 모델 응답을 기다리는 동안 DB 행 잠금을 유지하지 않는다.
3. 결과 JSON의 필드·타입과 인용 근거·쪽 범위·질문 연결을 검사한다. 공시 근거에는 전달한 필드와 인용문이, PDF 근거에는 문서 ID·파일명·쪽·모델 인용문이 들어간다. PDF 인용문의 실제 문장 일치는 수동 검토 대상으로 남는다.
4. 저장 트랜잭션에서 지원 건·회원·문서 연결을 다시 조회해 공유 잠금(`FOR SHARE`)을 획득하고 `guides`에 한 행을 추가한다. 검증이나 저장이 실패하면 생성 성공 응답을 보내지 않는다. 정상 저장 시 응답의 `generation.savedToDatabase`는 `true`다.

반복해서 POST하면 새 모델 호출과 별도 가이드가 생길 수 있다. 프론트엔드는 생성 응답의 `guideId`를 보관하고, 기존 결과를 표시할 때 GET을 사용한다. [요청 예시 파일](../examples/guide-api-request.json) · [전체 필드 및 오류 명세](../api-spec.md)

## 조회 응답과 MySQL 대조

`GET /api/v1/guides/{guide_id}`는 본문 없이 호출한다. 서버가 `guides`와 `applications`를 연결해 가이드 ID와 로그인 회원을 함께 조회한다. 소유자가 일치하면 저장된 JSON을 읽고 행의 `guide_id`, `application_id`, `created_at`으로 `guideId`, `applicationId`, `generatedAt`을 채운다. 조회는 PDF나 GMS를 다시 호출하지 않는다.

화면은 `companyIssues[]`, `recommendedExperiences[]`, `interviewQuestions[]`를 표시하고 각 항목의 `evidence[]`에서 공시 인용문이나 PDF 쪽을 꺼낼 수 있다. 공시 근거는 `C1_SUMMARY`와 `C1_CHANGE_SUMMARY`, 문서 근거는 `documentId`와 `page`로 연결한다. [응답 JSON 예시](../examples/guide-api-response.json)

검증용 MySQL `career_integration`에서 아래 읽기 쿼리를 실행하면 실제 검증에 사용한 행과 항목 수를 볼 수 있다. 다른 환경에서는 방금 생성한 가이드 ID로 바꾼다.

```sql
SELECT guide_id, application_id, created_at,
       JSON_LENGTH(result_json, '$.companyIssues') AS company_issues,
       JSON_LENGTH(result_json, '$.recommendedExperiences') AS experiences,
       JSON_LENGTH(result_json, '$.interviewQuestions') AS questions
FROM guides
WHERE guide_id = 8990932505818914;
```

이 실행의 결과는 지원 건 `4268700422224`, 기업 이슈 1개, 추천 경험 1개, 면접 질문 3개다. 전체 응답 비교에서는 기본키 `guide_id`와 응답의 `guideId`를 먼저 맞추고, 응답에서 `guideId`를 제외한 본문을 `result_json`과 JSON 객체 단위로 대조한다. [MyBatis 조회·저장 매핑](../../src/main/resources/mappers/GuideMapper.xml)

## 실제 생성과 재조회 결과

| 확인 항목 | 12월 14일 관찰값 |
| --- | --- |
| 생성 | `POST /api/v1/applications/4268700422224/guides` → **201** |
| 같은 가이드 두 번 열기 | `GET /api/v1/guides/8990932505818914` → **200, 200** |
| 입력 | 테스트 회원 9, 합성 PDF 문서 5의 1쪽, 삼성전자 이전 자료 2와 현재 자료 7의 비교 결과. [공시 원문](https://dart.fss.or.kr/dsaf001/main.do?rcpNo=20261116001482) |
| 모델과 결과 | 실제 `gpt-6-luna`로 기업 이슈 1개, 추천 경험 1개, 면접 질문 3개 생성. 공시 요약과 변경 요약을 모두 인용 |
| 저장·권한 | 해당 지원 건의 가이드 1행. 생성·조회·DB 대조 일치. 미로그인 조회 401, 다른 회원 조회 404 |

생성 응답과 두 번의 조회 응답은 같은 JSON 객체였다. 키를 정렬해 계산한 응답 SHA-256은 `e5e724f27ef352d5d74b4bec2dd2110777b89df5fd65e4dc71a5b0f29baa3711`이다. 실제 면접 질문 중 하나는 다음과 같다.

> 재시도 요청으로 중복 주문이 생기는 문제를 어떤 방식으로 발견하고, 멱등성 키를 적용해 어떻게 방지했나요?

![HTTP 생성·조회와 MySQL 재조회 결과를 대조한 실행 기록](guide-http-result.png)

단위 69개와 통합 81개, 전체 Gradle 테스트 **150개가 통과**했다. 실패와 건너뜀은 모두 0개였다. 이 가운데 5개는 모의 모델과 실제 HTTP, 서명된 JWT, MySQL을 사용한 가이드 API 통합 테스트다.

![통합 브랜치에서 실행한 Gradle 테스트 150개 결과](guide-http-tests.png)

## 팀원 재현 절차

### 외부 모델 키 없이 자동 테스트

`backend`에서 JDK 21과 로컬 MySQL 서버·클라이언트, Python 3.9 이상을 준비한다. 프로젝트 DB 도구는 macOS·Linux에서 실행한다. 아래 명령은 분리된 MySQL에 테스트 스키마를 준비하고, 외부 모델 구간은 모의 응답으로 검사한다.

```sh
./dev/integration-db start
./dev/integration-db prepare-guide-test
./dev/integration-run test
```

단위 테스트만 실행하려면 `./gradlew unitTest`, 실제 MySQL을 포함한 통합 테스트만 실행하려면 위 준비 후 `./dev/integration-run integrationTest`를 사용한다.

### 실제 모델로 생성하고 같은 가이드 조회

1. `backend`에서 `GMS_KEY`를 서버 환경에 설정하거나 개인 `.env.local`의 `GMS_API_KEY`에 값을 넣는다. 검증용 DB 주소는 `127.0.0.1:33318`, 가이드 서버 포트는 `18195`다. 삼성전자 표본을 처음 준비하는 팀원은 [공시 표본 복사 방법](README.md#재실행)을 참조한다.
2. 서버를 기동한다.

```sh
./dev/integration-db start
./gradlew bootJar
./dev/integration-run guide-api
```

3. 다른 터미널에서 같은 `backend` 폴더로 이동해 아래 명령을 실행한다. 스크립트가 테스트 회원 가입·로그인, 합성 PDF 업로드, 삼성전자 공시 비교, C의 연결 데이터 준비, 가이드 POST 1회와 GET 2회, 저장값·권한 대조까지 수행한다.

```sh
python3 tests/integration_abd_http.py --port 18195
```

4. 삼성전자 표본 없이 같은 HTTP 흐름을 확인하려면 위 명령에 `--fixture`를 붙인다. 이 옵션은 공시를 가상 회사 자료로 바꾼다. 실제 GMS에 연결된 서버에서는 두 명령 모두 호출할 때마다 모델 사용량과 새 가이드가 발생한다.
5. 실행이 출력한 디렉터리의 `request.json`, `created.json`, `retrieved.json`, `evidence.json`을 확인한다. 다른 회원으로 로그인해 예전 검증의 가이드 ID를 조회하면 404를 받는다. 수동 확인에는 자신이 만든 지원 건·문서와 본인 토큰을 사용한다. [HTTP 재현 스크립트](../../tests/integration_abd_http.py)

## 오류를 받았을 때

| 상태 | 의미 | 확인 방법 |
| --- | --- | --- |
| 400 | `ERR_INVALID_INPUT` 또는 `ERR_POSTING_TEXT_REQUIRED` | 경로·본문의 지원 건 ID, 문서 ID와 `F1`, 양의 페이지 값, JSON 필드 이름·타입, 공고 본문을 확인한다. |
| 401 | 인증 실패 | 같은 서버에서 로그인한 뒤 Swagger에 유효한 토큰을 다시 입력한다. |
| 404 | `ERR_NOT_FOUND` | 본인 지원 건·문서 연결을 확인하고, 조회에는 생성 응답의 `guideId`를 사용한다. 타인 소유인 경우도 404다. |
| 415 | `ERR_UNSUPPORTED_MEDIA_TYPE` | POST의 요청 헤더를 `Content-Type: application/json`으로 보낸다. |
| 422 | `ERR_DOCUMENT_UNREADABLE` | 문서에서 해당 직무의 가이드에 활용할 경험을 찾을 수 있는지 확인한다. |
| 502 | `ERR_AI_INVALID_RESULT` | 모델 출력이 JSON 스키마·근거·쪽 범위 검증을 통과했는지 확인한다. |
| 503 | `ERR_AI_UNAVAILABLE` 또는 `ERR_DB_UNAVAILABLE` | 오류 코드로 GMS 키·모델 연결 문제와 DB 연결·저장 문제를 구분한다. |
| 500 | `ERR_INTERNAL_ERROR` | 저장 행의 메타데이터와 JSON 객체 형식을 확인한다. |

가이드 서비스 오류는 `code`와 `message`를 읽어 처리한다. 인증 단계의 401은 Spring Security가 응답한다. [오류 응답 매핑](../../src/main/java/com/ssafy/enterprise/guide/api/GuideApiExceptionHandler.java)
