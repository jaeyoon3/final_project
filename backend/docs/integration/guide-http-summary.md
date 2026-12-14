# 지원 가이드 생성·조회 · 팀 공유 요약

지원자가 올린 PDF에서 지원 직무와 관련 있는 경험을 골라, 기업 이슈와 면접 질문을 함께 보여주는 기능이다. B가 회원 인증과 PDF 원본을 관리하고, A에서 가져온 공시 요약과 직전 공시 대비 변경 사항을 D의 가이드 생성에 쓴다. 지원자는 한 번 생성한 결과를 다시 열 수 있다.

아래는 `integration/abd`의 `1b16d8c`에서 삼성전자 공시와 합성 포트폴리오 PDF 1쪽으로 확인한 결과다. 예시 ID는 검증 계정에 속한다. 직접 호출할 때는 본인 계정의 지원 건·문서·가이드 ID를 사용한다.

## 내 지원 건의 가이드 생성

**기능** — `POST /api/v1/applications/{application_id}/guides`는 지원 직무·공고, 기업 공시 요약, 지원 건에 연결한 PDF를 모아 가이드를 만든다. 서버는 로그인한 회원의 문서를 찾아 원본 PDF를 GMS에 보내고, 결과를 MySQL에 저장한 뒤 `guideId`를 반환한다.

![가이드 생성 검증에서 받은 POST 응답과 결과 항목 발췌](guide-http-create.png)

**통과 결과** — 테스트 회원의 지원 건 `4268700422224`에 문서 `5`를 연결하고 실제 `gpt-6-luna`로 생성했다. 응답은 **201 Created**, 발급된 가이드 ID는 **`8990932505818914`**였다. 기업 이슈 1개, 추천 경험 1개, 면접 질문 3개가 담겼고 공시 요약·변경 요약과 PDF 1쪽이 근거로 표시됐다.

**사용 방법**

1. B의 `POST /api/auth/login`으로 로그인한다. 로컬 Swagger의 **Authorize → memberJwt**에 응답의 `accessToken`을 입력한다. [Swagger 열기](http://127.0.0.1:18195/swagger-ui/index.html)
2. **지원 가이드 → POST → Try it out**에서 본인의 지원 건 ID를 입력한다. 요청 본문의 `application_id`에도 같은 값을 쓴다. `user_document.document_id`에는 이 지원 건에 연결한 문서 ID를, `file_ref`에는 `"F1"`을 넣는다. [요청 본문 예시](../examples/guide-api-request.json)
3. `target_role`에 지원 직무, `posting_text`에 공고 본문, `company_report`에 A의 `summary`와 `change_summary`를 넣고 **Execute**를 누른다. `201` 응답의 `guideId`를 복사해 둔다.

## 저장한 가이드 다시 열기

**기능** — `GET /api/v1/guides/{guide_id}`는 로그인한 회원이 소유한 가이드를 MySQL에서 읽는다. 화면에서 지원 기록을 다시 열 때 쓰는 요청이다. 생성 당시의 추천 경험, 면접 질문, 인용 근거를 그대로 돌려준다.

![같은 가이드의 두 GET 응답과 DB·조회 권한 검증 기록 발췌](guide-http-read.png)

**통과 결과** — 생성한 ID로 두 번 조회해 모두 **200 OK**를 받았다. 생성 응답과 두 조회 응답의 JSON이 같았고, MySQL에서도 같은 지원 건에 가이드가 **1행**만 저장돼 있음을 확인했다. 미로그인 요청은 **401**, 다른 회원의 요청은 **404**였다.

**사용 방법**

1. 생성할 때 사용한 계정으로 인증한 상태에서 **지원 가이드 → GET → Try it out**을 연다.
2. 조금 전 받은 `guideId`를 경로의 `guide_id`에 붙여 넣고 **Execute**를 누른다. `200` 응답의 `recommendedExperiences`에서 추천 경험을, `interviewQuestions`에서 면접 질문을 확인한다.
3. `401`이면 토큰을 확인하고, `404`이면 가이드 ID와 로그인 계정을 확인한다. 결과를 다시 열 때는 GET을 쓴다. POST를 다시 보내면 새 가이드가 생성될 수 있다.

## 팀원이 처음 재현할 때

Java 21과 로컬 MySQL 서버·클라이언트를 준비한 뒤 `backend` 폴더에서 실행한다. 실제 모델을 쓸 때는 서버 환경의 `GMS_KEY` 또는 `.env.local`의 `GMS_API_KEY`를 설정한다.

```sh
./dev/integration-db start
./gradlew bootJar
./dev/integration-run guide-api
```

서버를 켜 둔 상태에서 다른 터미널의 같은 폴더에서 아래 명령을 실행한다. 처음 받은 저장소에서도 합성 회원·PDF·기업 공시를 준비해 로그인부터 생성·재조회까지 확인할 수 있다. `--fixture`는 가상 공시를 준비하는 옵션이며, 가이드 생성에는 실제 GMS가 1회 호출된다. 저장된 삼성전자 표본으로 실행하려면 이 옵션을 뺀다.

```sh
python3 tests/integration_abd_http.py --port 18195 --fixture
```

C의 지원 건 생성과 문서 연결은 이 시나리오에서 테스트 SQL로 준비한다. 외부 API 키 없이 확인할 때는 DB를 시작하고 `./dev/integration-db prepare-guide-test`, `./dev/integration-run test`를 차례로 실행한다. 검증한 커밋에서는 단위 69개와 통합 81개, 총 **150개**가 모두 통과했다. [상세본 · API 계약, 권한 검사와 MySQL 대조 방법](guide-http.md)
