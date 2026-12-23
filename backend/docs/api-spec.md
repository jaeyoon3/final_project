# AI 가이드 생성·저장

C 담당 지원 건 생성·수정·지원 기록·저장 입력 기반 생성 API는 [지원 건·지원 기록 API](application-api.md)를 참고한다.

`guide-api` 프로필에서 B가 발급한 로그인 토큰으로 가이드를 생성하고 조회한다. 두 HTTP 요청에 `Authorization: Bearer <accessToken>` 헤더를 보낸다. 통합 검증 서버 주소는 `http://127.0.0.1:18195`다. [실행 방법과 실제 HTTP 검증 결과](integration/guide-http.md)

## 가이드 생성과 저장

### 지원 건의 개인 가이드 생성

`POST /api/v1/applications/{application_id}/guides`

`Content-Type`은 `application/json`이다. 로그인 회원이 소유한 지원 건을 대상으로 한다. 본문에서 `application_id`, `target_role`, `user_document`, `company_report`, `posting_text`를 받는다. `application_id`는 양의 정수이며 저장할 지원 건이 `applications`에 존재해야 한다. `target_role`은 비어 있지 않은 지원 직무다. 경로와 본문의 `application_id`가 다르면 `400 ERR_INVALID_INPUT`으로 처리한다. 입력과 ID를 검증한 뒤 생성·저장 서비스를 호출한다.

`company_report` 안에는 `summary`, `change_summary` 두 텍스트만 받는다. 각각 `company_sources.summary`, `company_sources.change_summary`에 저장된 자료다. 기업명·출처 ID·보고서 제목·URL 같은 추가 회사 필드는 요구하지 않는다. 두 텍스트 중 하나만 있어도 사용하며, 둘 다 없으면 `companyDataStatus=NO_DATA`, `companyIssues=[]`로 반환한다. `change_summary`가 없다는 이유로 변경 사항이 없다고 단정하지 않는다.

`posting_text`에는 채용공고 본문을 넣는다. 본문이 있으면 `recommendationBasis=POSTING`, 생략하거나 공백이면 `ROLE_ONLY`다. URL만 전달하면 `400 ERR_POSTING_TEXT_REQUIRED`다. 요청 필드 이름은 snake_case이며 HTTP 수신 파서가 알 수 없는 필드·중복 키·잘못된 타입·뒤에 붙은 JSON을 거부한다. 잘못된 요청은 DB 조회와 AI 호출 전에 실패한다.

`201`은 생성·검증·MySQL 저장이 모두 끝난 결과다. `guideId`, `applicationId`, `targetRole`, `recommendationBasis`, `companyDataStatus`, `companyIssues[]`, `recommendedExperiences[]`, `interviewQuestions[]`, `warnings[]`, `generatedAt`, `generation`을 받는다. 응답은 현재 코드의 camelCase 형식을 유지한다. 별도의 `data` 래퍼는 두지 않는 설계다. 같은 입력의 성공본을 재사용하는 `200` 응답은 아직 구현하지 않았다.

### 사용자 PDF 전달

`user_document.document_id`는 지원 건에 연결한 PDF의 양의 정수 ID다. `file_ref`는 현재 단일 첨부를 뜻하는 `F1`이다. 선택 항목 `page`는 1부터 시작하며 생략하거나 `null`이면 전체 PDF를 분석한다. 표시 파일명과 보관 경로는 서버가 B의 문서 레코드에서 찾는다. 기존 호출자가 보낸 `file_name`, `local_file_path` 값은 사용하지 않는다.

PDF는 최대 10 MiB다. 서버는 파일을 읽고 PDF 구조·전체 페이지 수·선택 범위를 검사한다. 손상되어 읽을 수 없거나 암호화된 파일, 페이지 없는 파일, 범위 밖 선택 페이지는 `400 ERR_INVALID_INPUT`이다. 서버에서 텍스트를 추출하지 않고 PDF 원본을 GMS에 첨부한다. `page`를 지정해도 원본 전체를 보내고 해당 페이지만 분석하도록 지시한다.

PDF는 B의 업로드 API에 먼저 등록한다. 지원 건과 문서의 소유자가 로그인한 회원과 일치하고 `application_documents`에 연결된 경우에만 읽는다. 서버가 생성 시각과 가이드 ID를 정하고 PDF에서 페이지 수를 확인한다.

## 저장된 가이드 조회

### 가이드 ID로 상세 조회

`GET /api/v1/guides/{guide_id}`

생성 응답에서 받은 `guideId`를 경로의 `guide_id`에 넣는다. 양의 정수만 허용하며 요청 본문은 없다. 예를 들어 `GET /api/v1/guides/1001`로 저장된 가이드 하나를 조회한다.

`200` 응답은 생성 성공 응답과 같은 JSON 객체다. `guideId`, `applicationId`, `targetRole`, `companyIssues[]`, `recommendedExperiences[]`, `interviewQuestions[]`, `warnings[]`, `generatedAt`, `generation` 등을 읽는다. DB의 `result_json` 문자열을 JSON 객체로 파싱하므로 프론트에서 `result_json`을 다시 `JSON.parse`할 필요가 없다. 별도의 `data` 래퍼를 두지 않는다.

가이드 내용과 근거는 저장 당시 결과를 반환한다. `guideId`, `applicationId`, `generatedAt`은 각각 행의 `guide_id`, `application_id`, `created_at`을 기준으로 반환하며 시각은 UTC ISO 8601이다. 조회 시 AI를 다시 호출하거나 PDF를 읽거나 DB 내용을 수정하지 않는다.

잘못된 ID는 `400 ERR_INVALID_INPUT`, 없는 가이드는 `404 ERR_NOT_FOUND`, DB 조회 실패는 `503 ERR_DB_UNAVAILABLE`다. TEXT 컬럼의 저장 내용이 유효한 JSON 객체가 아니면 `500 ERR_INTERNAL_ERROR`이며 잘못된 저장 원문은 노출하지 않는다. 가이드를 소유한 지원자에게만 결과를 반환한다.

## 생성 결과와 근거

모델 출력은 `guide-result-v5`, 화면 응답은 `guide-response-v4`다. 아래 규칙은 새로 생성한 결과에 적용한다. 과거 분석은 저장한 내용 그대로 열리며 새 필드가 없을 수 있다. [생성 및 검증 상세 계약](guide-contract.md)

### 직무 관련 회사 이슈

`companyIssues[]`는 최대 3개다. 각 항목에는 `id`, `title`, `summary`, `roleRelevance`, `sourcePhrase`, `companyCitationIds[]`, `evidence[]`가 있다. `sourcePhrase`는 참조한 자료에서 연속해서 인용한 구절이다. 선택 공시에는 접수 목록을 제외한 보고서 발췌만 허용한다. 확인된 이슈가 없으면 `warnings[]`에 사유를 적고 질문과 첨삭의 `companyIssueRef`를 빈 문자열로 둔다.

요약 근거는 `C1_SUMMARY`, 변경 요약 근거는 `C1_CHANGE_SUMMARY`다. 기업 근거에는 `type=COMPANY`, `sourceField`, 원래 입력 텍스트인 `quote`, `validationStatus=INPUT_MATCHED`가 있다. 저장 지원에서 선택 공시를 썼다면 `source=OpenDART`, 일반 요약은 `sourceTable=company_sources`를 사용한다. 서버가 가이드 생성 중 보고서 전체를 다시 비교하지는 않는다.

### 추천 경험과 근거 원문

`recommendedExperiences[]`는 성공 결과에서 1~3개다. 각 항목에 `id`, `title`, `reason`, `companyIssueIds[]`, `documentCitationIds[]`, `postingCitationIds[]`, `evidence[]`가 있다. 추천한 경험마다 PDF 근거를 최소 하나 연결한다. `POSTING`이면 공고 근거 `P1`을 연결하고, `ROLE_ONLY`이면 `postingCitationIds=[]`다.

문서 근거에는 `id`, `type=DOCUMENT`, `fileRef`, `documentId`, `fileName`, `page`, `quote`가 있다. 서버가 해당 PDF 페이지에서 대조한 인용은 `PDF_TEXT_MATCHED`, 나머지는 `MODEL_REPORTED`다. 공고 근거에는 `id=P1`, `type=POSTING`, `applicationId`, `quote`, `validationStatus=INPUT_MATCHED`가 담긴다. 응답에 로컬 파일 경로나 API 키를 넣지 않는다.

### 면접 질문

`interviewQuestions[]`는 1~3개다. 각 항목에 `id`, `experienceRef`, `companyIssueRef`, `question`, `intent`, `answerGuide`, `answerCitationIds[]`, `evidence[]`가 있다. 이슈가 있으면 질문에 해당 경험과 연결된 기업 인용 구절을 포함한다. 답변에서 쓸 근거 ID는 그 경험의 문서 인용만 참조한다.

### 자기소개서와 이력서

`writingSuggestions[]`는 문서 종류 `kind`, `experienceRef`, `documentCitationId`, `companyIssueRef`, 강조할 점 `focus`, 수정 이유 `reason`, 보완할 점 `nextStep`과 추천 문장 `suggestion`을 담는다. 이슈가 있다면 수정 이유에 연결된 이슈의 인용 구절이 필요하다. PDF 대조를 통과하지 못한 문장은 제외한다.

### 생성 시각과 실행 정보

`generatedAt`은 생성 완료 시각이며 UTC ISO 8601, 초 단위다. `generation`에는 `modelId`, `promptVersion`, `providerResponseId`, `pdfSha256`, `pdfPageCount`, `elapsedMillis`, `inputTokens`, `outputTokens`, `totalTokens`, `savedToDatabase`가 담긴다. 저장 성공 응답의 `savedToDatabase`는 `true`다. 분석 한계는 `warnings[]`로 표시한다.

## 저장과 실패 처리

### guides 저장

`guides.guide_id`에는 서버 발급 고유 ID, `application_id`에는 받은 지원 건 ID, `result_json`에는 검증된 가이드 내용·근거·생성 메타데이터, `created_at`에는 `generatedAt`과 같은 UTC 시각을 저장한다. 테이블은 이 네 컬럼을 사용하며 `AUTO_INCREMENT`를 요구하지 않는다.

지원 건 존재 여부는 AI 호출 전과 저장 직전에 확인한다. 외부 AI 호출 동안 DB 트랜잭션이나 행 잠금을 유지하지 않는다. 저장에 실패하면 성공으로 반환하지 않는다. `result_json`에는 `guideId`를 넣지 않고 저장 후 반환 객체에 실제 ID를 붙인다. 저장본은 GET 상세 조회 API로 다시 읽는다.

### 입력·생성·저장 실패

서비스 오류와 요청 본문·ID 검증 오류는 `code`, `message`를 반환한다. GuideApiExceptionHandler가 서비스 오류를 HTTP 상태와 JSON 본문으로 변환한다. 현재 오류 메시지는 영어이며, 내부 예외의 원문이나 SQL·요청 내용을 노출하지 않는다.

필수값·ID·파일·선택 페이지 오류는 `400 ERR_INVALID_INPUT`, 공고 URL만 입력하면 `400 ERR_POSTING_TEXT_REQUIRED`다. 본문 JSON 파싱 오류와 경로·본문 ID 불일치도 `400`으로 처리한다. 지원 건이 없거나 생성 중 삭제되면 `404 ERR_NOT_FOUND`다.

문서에서 활용할 경험이 없으면 `422 ERR_DOCUMENT_UNREADABLE`이다. 잘못되거나 불완전한 JSON, 필드·타입·근거·페이지·경험/질문 연결 검증 실패는 `502 ERR_AI_INVALID_RESULT`다. GMS 장애·시간 초과는 `503 ERR_AI_UNAVAILABLE`, DB 연결·저장·조회·트랜잭션 실패는 `503 ERR_DB_UNAVAILABLE`다. 알 수 없는 내부 오류는 `500 ERR_INTERNAL_ERROR`와 고정 메시지로 반환한다. 생성 API에서 `application/json`이 아닌 요청은 `415`, 각 경로에 지원하지 않는 메서드는 `405`, 지원하지 않는 응답 미디어 타입은 `406`이다. 오류에 SQL·생성 원문·인증 키 등 내부 정보를 노출하지 않는다.

### 처리 시간과 미구현 항목

가이드의 모델 응답 대기 기본값은 `GUIDE_RESPONSE_TIMEOUT=120s`다. `guide-api`, `gms-guide-demo`와 이를 포함하는 `gms-guide-save`에 적용한다. 출력은 최대 6,000토큰이며 자동 재시도는 0회다. 공통 `gms`의 기본 제한은 20초다. 전체 HTTP 요청에는 자료 조회와 저장 시간도 들어간다.

인증 정보가 없거나 유효하지 않으면 401이다. 본인에게 속하지 않은 지원 건이나 가이드, 지원 건에 연결되지 않은 문서는 `404 ERR_NOT_FOUND`로 응답한다. 같은 입력으로 POST를 반복하면 가이드가 새로 생성될 수 있다. 기존 결과를 다시 보려면 반환받은 ID로 GET을 호출한다.

## 예시와 구현 문서

[요청 JSON](examples/guide-api-request.json)과 [응답 JSON](examples/guide-api-response.json)은 모두 설명용 더미다. 실제 생성 결과나 실행 통계가 아니다.

조회 HTTP 진입점은 [GuideQueryController](../src/main/java/com/ssafy/enterprise/guide/api/GuideQueryController.java), 조회 서비스는 [GuideQueryService](../src/main/java/com/ssafy/enterprise/guide/persistence/GuideQueryService.java)다.

HTTP 진입점은 [GuideController](../src/main/java/com/ssafy/enterprise/guide/api/GuideController.java), 오류 처리는 [GuideApiExceptionHandler](../src/main/java/com/ssafy/enterprise/guide/api/GuideApiExceptionHandler.java)다. Java 진입점은 [GuideCreationService.create](../src/main/java/com/ssafy/enterprise/guide/ai/GuideCreationService.java)다. [수신 DTO](../src/main/java/com/ssafy/enterprise/guide/dto/GuideGenerationInput.java), [입력·출력 상세 계약](guide-contract.md), [DB 연결·실행 안내](guide-storage.md), [MyBatis 매핑](../src/main/resources/mappers/GuideMapper.xml)에서 세부 구현을 확인할 수 있다.
