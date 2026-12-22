# 취업할지도 — 가이드 기반 AI 경험 인터뷰 API (2026-12-22)

## 흐름과 보안

기존 `POST /api/v1/applications/{id}/guides/from-saved`는 변경 없이 먼저 1차 가이드를 제공한다. 저장된 가이드의 recommendedExperiences 중 DOCUMENT 인용이 있는 항목에서 후보를 추출한다. AI가 보고한 PDF 인용(MODEL_REPORTED)은 실제 원문과 완전히 일치한다는 보장이 없으므로 후보 자료일 뿐이며 STAR에 자동 기입하지 않는다. 질문은 행동 → 상황 → 과제 → 결과 순으로 한 항목씩 진행하며, 사용자에게 STAR 용어를 모르더라도 자연스러운 질문만 보여주면 된다. 동의하면 GMS가 직무, 근거, 추천 이유, 기존 면접 질문, 사용자 답변을 사용해 다음 한 문장 질문을 생성한다. 미동의/모델 실패에는 기본 질문으로 대체한다.

모든 경로는 JWT 인증 필수. 저장된 가이드 및 세션은 소유자만 접근한다. 다른 회원 또는 없는 ID는 404. 질문·답변·skipped 목록과 현재 version은 DB에 저장되며, 새로고침/재로그인 후 이어볼 수 있다. 답변/확정에는 expectedVersion을 보내야 하고 충돌 시 409(최신 세션 재조회). 사용자 입력은 최대 4000자, 질문은 최대 4회(건너뛸 수 있음). 최초에는 어떤 사용자 답변도 지어내지 않는다. 모델이 STAR 사실 본문을 직접 생성하는 대신 서버가 사용자가 제공한 답변을 해당 항목에 그대로 보관한다.

Base URL: http://127.0.0.1:18196
공통 prefix: /api/v1/experiences/guide-interviews
Content-Type: application/json, Authorization: Bearer <accessToken>

## 1. 후보 조회 (GET /candidates?guideId=310)

200 배열:
```json
[
  {
    "experienceRef": "E1",
    "title": "API 응답 명세 조율",
    "reason": "공고의 API 연동 요건과 관련",
    "targetRole": "백엔드 개발자",
    "evidence": [
      {"type":"DOCUMENT","quote":"Swagger를 이용해 응답 명세를 정리했다.","documentId":21,"page":3,"validationStatus":"MODEL_REPORTED"},
      {"type":"POSTING","quote":"API 연동 경험 우대","documentId":null,"page":null,"validationStatus":"INPUT_MATCHED"}
    ],
    "relatedQuestions": ["명세 작성 과정에서 어떤 역할을 맡았나요?"],
    "companyContext": ["기업 이슈 제목 / 요약 / 직무 관련성"],
    "essayQuestion": "협업 경험을 작성해 주세요."
  }
]
```
후보가 없으면 빈 배열. 인터뷰를 생성하지 않아도 기존 가이드 열람 가능.

## 2. 세션 시작 (POST prefix)

```json
{"guideId":310,"experienceRef":"E1","aiConsent":true}
```
experienceRef 생략 시 첫 후보. aiConsent는 각 질문 호출 때 명시적으로 선택하며 기본 false. 성공 201:
```json
{
  "sessionId": 7,
  "guideId": 310,
  "version": 1,
  "state": {
    "candidate": {"experienceRef":"E1","title":"API 응답 명세 조율","reason":"공고와 관련","targetRole":"백엔드 개발자","evidence":[],"relatedQuestions":[]},
    "history": [],
    "starSummary": {},
    "skipped": [],
    "question": {"field":"action","question":"이 경험에서 직접 수행한 행동은 무엇인가요?","aiGenerated":true},
    "confirmedExperienceId": null
  },
  "missingFields": ["action","situation","task","result"],
  "suggestedTitle": "API 응답 명세 조율",
  "suggestedTags": [],
  "completed": false
}
```
예시의 evidence 빈 배열은 응답 형태 설명을 위해 축약; 실제 후보는 DOCUMENT 인용 포함.

## 3. 답변/건너뛰기/조기 종료 (POST /7/answer)

답변:
```json
{"expectedVersion":1,"answer":"Swagger로 응답 명세를 정리했어요.","aiConsent":true}
```
건너뛰기:
```json
{"expectedVersion":2,"skip":true,"aiConsent":true}
```
조기 종료(모르는 나머지 항목도 미작성):
```json
{"expectedVersion":3,"finish":true}
```

answer, skip, finish 중 하나만 사용. 응답 200, version 증가, 동일 Session 구조. 완료 시 completed=true, state.question=null. state.starSummary에는 실제로 답한 키만 들어가며 missingFields를 기준으로 미작성 표시. history에는 질문/답변/건너뜀과 aiGenerated가 기록된다. 모두 건너뛰면 경험 저장 불가. 초기 가이드는 그대로 유지.

GET /7 → 200 세션 조회. GET prefix?guideId=310 → 최근 최신순 최대 30개 Session 목록. DELETE /7 → 204 세션 삭제(이미 확정한 경험이나 가이드는 유지). 원본 가이드 삭제 시 FK CASCADE로 세션 삭제.

## 4. 경험 확정 (POST /7/confirm)

```json
{"expectedVersion":4,"title":"API 명세 조율","tags":["협업","개발"]}
```
title/tags 생략 가능. 완료된 인터뷰에서 적어도 하나의 답변이 있는 경우만 저장. 트랜잭션으로 경험과 세션 확정을 저장하며 동일 버전 재확정은 409. 응답 200 세션 + 증가한 version + state.confirmedExperienceId(예:42). 근거 PDF가 실제 본인 소유이고 열람 가능하면 문서/페이지 연결; 불가능하면 새 경험에 열람 가능한 출처로 표시하지 않으며 인터뷰 후보에는 원래 인용을 유지한다. 사용자는 기존 경험 PUT API로 확정 경험의 제목/STAR/태그 등을 수정할 수 있다. 결과의 빈 필드는 빈 문자열로 보관, 수치를 만들어 채우지 않는다.

## 5. 보완 가이드 저장 (POST /7/refine, guide-api 프로필)

```json
{"expectedVersion":5,"aiConsent":true}
```

201: 새 guideId와 기존 guide-response-v4 필드 + confirmedExperienceSnapshots, coverLetterGuidance, confirmedExperienceRecommendations, confirmedExperienceInterviewQuestions, refinement, experienceAnalysis.
```json
{
  "guideId": 311,
  "applicationId": 100,
  "refinement": {
    "baseGuideId": 310,
    "interviewSessionId": 7,
    "experienceId": 42,
    "mode": "AI_CONFIRMED_EXPERIENCES",
    "aiRecalled": true,
    "originalGeneratedAt": "2026-12-22T00:00:00Z"
  },
  "confirmedExperienceRecommendations": [
    {
      "experienceId":42,"title":"API 명세 조율","sourceType":"USER_CONFIRMED",
      "targetRole":"백엔드 개발자","writingFocus":"Swagger를 선택하고 조율한 과정에서 본인의 역할과 API 연동 역량을 설명한다.","analysisSource":"GMS",
      "contextEvidence":{"type":"POSTING","quote":"API 연동 경험 우대"},"outline":["API 불일치의 배경 확인","명세 선택과 본인 행동","실제 검증 결과만 기재"],"additionalChecks":["팀이 명세를 합의한 방법 확인"],
      "missingFields":["situation","task","result"],
      "confirmedFacts":{"situation":"","task":"","action":"Swagger로 응답 명세를 정리했어요.","result":""}
    }
  ],
  "confirmedExperienceInterviewQuestions": [
    {"experienceId":42,"questionType":"TECHNICAL","question":"Swagger로 응답 명세를 정리할 때 어떤 필드를 기준으로 합의했나요?","intent":"API 계약과 협업 방식 검증","answerDirection":"실제로 정리한 필드와 검증한 내용을 설명하고 모르는 결과는 인정한다.","followUpQuestion":"명세 변경에 대응하는 절차를 어떻게 정했나요?","evidenceField":"action","evidenceQuote":"Swagger로 응답 명세를 정리했어요.","sourceType":"USER_CONFIRMED","analysisSource":"GMS"}
  ]
}
```
응답 축약. 기존 coverLetterGuidance의 VAULT 행에도 confirmedFacts가 추가된다. 초기 AI의 기업 이슈·PDF 추천·질문을 대체하지 않고, 추가 확정 경험의 추천과 면접 질문을 별도 필드로 제공한다. generation 메타데이터는 최초 AI 실행 정보이며 refinement가 이번 보완 방식과 원래 생성 시각을 구분한다. 보완은 gpt-6-luna를 사용한 별도 GMS 구조화 요청 1회로 수행한다. aiConsent=true 필수. 기존 PDF 분석의 추천·면접 질문, 회사 이슈 및 저장된 공고(최대 20,000자), 기업 요약·변경 요약(각 최대 16,000자), 직무, 자소서 문항, 확정 STAR를 보낸다. PDF 원본은 다시 보내지 않는다. 모델은 경험별 2~3개 구체적인 질문, 의도, 답변 방향, 꼬리 질문, 자소서 개요, 추가 확인 사항을 작성한다. 모델 반환 경험 ID, 질문 수, 유형, 실제 답변의 연속 인용과 직무/공고/기업 근거의 연속 인용을 검증한다. STAR 원본·이전 AI 결과는 그대로 보존한다. 502 ERR_AI_INVALID_RESULT 또는 503 ERR_AI_UNAVAILABLE이면 새 가이드를 저장하지 않으며 저장된 경험은 유지된다. experienceAnalysis에 modelId, providerResponseId, elapsedMillis, promptVersion을 기록한다. 모델 텍스트 자체의 사실성을 완전히 보장하지는 않으므로 작성 방향은 사용자 확인 필요. 최초 가이드 및 과거 확정 경험 스냅샷은 수정하지 않는다. 보완 가이드 사용 기록은 본인 경험·버전 확인 후 같은 저장 트랜잭션에서 기록한다. 기존 가이드에 이미 확정 경험이 있으면 최대 5개까지 유지, 기존 경험이 수정되었으면 409. 원래 지원 입력 revision 또는 기업 자료가 달라지거나 문서가 제거되면 보완 막고 최신 입력으로 from-saved 호출 안내. 반복 refine 호출은 각각 새 가이드를 저장할 수 있다. 저장본 GET /api/v1/guides/311로 재조회.

## 6. 적용 및 테스트

backend/db/011-guide-experience-interviews.sql: guide_experience_interviews (owner, guide, version, state_json, timestamp), 기존 DB에는 010 설치 후 apply-career-dev-011.cmd. teamStart 및 integration-db 신규/기존 DB 단계에 등록.
정적 테스트 페이지 /guide-test.html은 가이드 아래 추천 경험 선택, 인터뷰 시작/이어보기, 답변/건너뛰기, 보관함 저장, 가이드 보완을 제공한다. 별도 Vue 프론트는 수정하지 않았다.

Java 컴파일 및 bootJar는 성공. 실제 MySQL 마이그레이션, 외부 GMS 질문, 브라우저 종단간 검증은 별도 수행한다. 새 기능은 회귀 테스트를 추가한다. Node.js HTML 문법 검사, Java 직접 스모크(후보, 첫 질문, 건너뛰기, 결과 미작성, 확정 사실, 세션 JSON 왕복) 통과. Gradle JUnit 실행은 오프라인 캐시에 spring-boot-starter-webmvc-test:4.2.0이 없어 테스트 컴파일 전에 중단되었다. 기존 직접 STAR 인터뷰 및 보관함 API 계약은 [기존 명세](experience-interview-vault-api.md).


## 2026-12-22 보완 가이드 HTTP 409 수정

사용자 테스트에서 경험 목록 GET 200 뒤 refine API가 ERR_REVISION_CONFLICT(409)를 반환했다. 저장된 가이드 JSON 역직렬화 시 작은 BIGINT ID는 IntNode가 될 수 있지만 생성 중 스냅샷은 LongNode가 포함될 수 있어 기존 ObjectNode.equals 비교가 동일 숫자도 다르게 판정하는 문제를 직접 재현했다.

- ApplicationService.sameInputSnapshot: 모든 기존 필드/배열 구조를 유지하며 정수 타입 차이만 정확한 정수 값으로 비교한다.
- 사전 refine 검사 및 저장 직전 재검사에 같은 비교 사용. 실제 버전, 문서 ID, 기업 요약 해시, 필드 누락은 계속 차단한다.
- 세션 버전, 지원 입력, 이전 확정 경험 변경의 오류 메시지를 구분한다.
- compileJava 및 bootJar 성공, 직접 스모크에서 이전 오검출과 정상/실제 변경 거절 확인. ApplicationInputSnapshotTest 회귀 테스트 추가. 실제 MySQL/HTTP 재시도는 사용자가 백엔드 재기동 후 검증할 항목이다.

새 DB 마이그레이션은 없다. 기존 가이드 ID 재조회 → 최근 인터뷰 이어보기 → 보완 가이드 생성으로 재시도 가능. 이미 확인해 저장한 경험을 중복으로 생성할 필요 없다. 실제 가이드 입력이 달라진 경우 기존 경험 ID를 선택하고 최신 입력으로 새 가이드를 생성한다.

## 2026-12-22 맞춤 GMS 보완 분석

질문의 범용 문구를 GMS가 생성한 경험별 맞춤 질문과 꼬리 질문·의도·답변 방향으로 대체했다. 현재 모델 설정은 AI_MODEL/GMS_MODEL 모두 gpt-6-luna이며 테스트 HTML에서 보완 분석 동의 후 호출한다. 011 이후 추가 DB 마이그레이션은 필요 없다. Java 컴파일·bootJar, 스키마 생성, 모의 구조화 답변의 정확 인용 및 잘못된 인용 거부 스모크 테스트 성공. 실제 GMS의 luna PDF/구조화 응답 지원과 HTTP 종단간 생성은 실행 후 확인해야 한다.
