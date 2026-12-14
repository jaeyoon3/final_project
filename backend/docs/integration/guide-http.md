# 가이드 HTTP 생성·조회 검증

`integration/abd`에 D의 `partDai@7764c0a`를 반영했다. 생성 요청 하나로 회원의 PDF와 삼성전자 공시 요약을 GMS에 전달하고, 발급된 가이드 ID로 저장 결과를 다시 조회한다.

| 요청 | 데이터 | 응답 |
| --- | --- | --- |
| `POST /api/v1/applications/{application_id}/guides` | 본인 지원 건, 연결한 문서의 ID, 지원 직무·공고, 공시 요약·변경 요약 | 저장 성공 시 `201`. 본문에 `guideId` 포함 |
| `GET /api/v1/guides/{guide_id}` | 같은 회원의 로그인 토큰과 가이드 ID | `200`. MySQL에서 읽은 가이드 JSON |

[로컬 Swagger](http://127.0.0.1:18195/swagger-ui/index.html)의 **지원 가이드**에서 두 경로를 볼 수 있다. 로그인 응답의 `accessToken`을 **Authorize → memberJwt**에 입력하면 Swagger가 두 요청에 인증 헤더를 붙인다.

두 요청에 `Authorization: Bearer <accessToken>`을 보낸다. PDF는 B에서 등록한 `document_id`와 `file_ref: "F1"`로 지정한다. 서버가 지원 건·문서의 연결과 소유자를 확인한 뒤 보관 경로에서 원본을 읽는다. 조회는 DB에 저장된 근거와 생성 시각을 반환한다. 같은 가이드를 다시 열 때는 GET을 사용한다.

## 실제 실행 결과

| 확인 항목 | 관찰값 |
| --- | --- |
| 생성 | `201 POST /api/v1/applications/4268700422224/guides` |
| 같은 ID로 조회 | `GET /api/v1/guides/8990932505818914`에서 처음과 두 번째 모두 `200` |
| 사용한 데이터 | 테스트 회원 9, 합성 PDF 문서 5, 삼성전자 자료 2 → 7. [현재 공시](https://dart.fss.or.kr/dsaf001/main.do?rcpNo=20261116001482) |
| 모델과 결과 | `gpt-6-luna` · 기업 이슈 1개, 추천 경험 1개, 면접 질문 3개 |
| MySQL | 해당 지원 건의 가이드 1행. `guide_id`와 `result_json`을 각각 응답의 ID·본문과 대조해 일치 확인 |
| 조회 권한 | 미로그인 401, 다른 회원 404 |

생성 응답과 두 조회 응답의 JSON 객체가 같았다. 키를 정렬해 계산한 응답 SHA-256은 `e5e724f27ef352d5d74b4bec2dd2110777b89df5fd65e4dc71a5b0f29baa3711`이다. 가이드가 제시한 면접 질문 한 가지를 발췌했다.

> 재시도 요청으로 중복 주문이 생기는 문제를 어떤 방식으로 발견하고, 멱등성 키를 적용해 어떻게 방지했나요?

![HTTP 생성·조회 및 MySQL 대조 결과에서 발췌한 검증 화면](guide-http-result.png)

![통합 서버 Swagger의 가이드 생성·조회 경로](guide-http-swagger.png)

단위 69개와 통합 81개, 전체 Gradle 테스트 **150개가 통과**했고 실패·건너뜀은 각각 0개였다. 이 가운데 5개는 모의 모델을 사용해 실제 HTTP, JWT 인증과 MySQL 저장 경로를 검사한다.

![통합 브랜치에서 실행한 Gradle 테스트 150개 결과](guide-http-tests.png)

## 로컬 재현

1. `backend`에서 Java 21과 MySQL 서버·클라이언트를 준비한다. 테스트 전용 MySQL은 33318, 가이드 HTTP 서버는 18195를 사용한다. 생성에 쓸 키는 서버 환경의 `GMS_KEY` 또는 기존 개인 `.env.local`의 `GMS_API_KEY`에 둔다.
2. 아래 명령으로 서버를 시작한다. 삼성전자 공시 표본을 처음 준비하는 경우 [기존 DB에서 표본을 복사하는 방법](README.md#재실행)을 따른다.

```sh
./dev/integration-db start
./gradlew bootJar
./dev/integration-run guide-api
```

3. 서버를 켜 둔 상태에서 다른 터미널의 `backend`에서 다음 명령을 실행한다. 이 검사는 합성 회원·PDF와 지원 건을 만들고 모델에 실제 가이드 생성을 요청한다. 새 실행은 별도의 가이드와 모델 사용량을 발생시킨다.

```sh
python3 tests/integration_abd_http.py --port 18195
```

4. 실행이 출력한 디렉터리의 `created.json`, `retrieved.json`, `evidence.json`에서 생성 응답·조회 응답과 DB 대조 결과를 확인한다. 팀원의 검토에는 [요청 예시](../examples/guide-api-request.json)와 [필드·오류 명세](../api-spec.md)를 사용할 수 있다.

C의 지원 건 생성·문서 연결은 테스트 SQL이 맡는다. 요청에 넣는 직무·공고·A의 공시 요약을 준비하는 일도 검증 스크립트에서 수행한다. 이 검증 범위는 B의 로그인·PDF 업로드, A의 저장된 공시 조회, D의 HTTP 생성·조회 및 MySQL 저장이다.
