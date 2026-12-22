# AI 경험 정리 인터뷰·경험 보관함·자기소개서 작성 가이드 — 백엔드 API 및 프론트 연결 명세

작성: 2026-12-22  
대상: 기존 커리어숲 백엔드 (Spring Boot / MySQL / GMS). 프론트엔드는 별도로 구현하며 기존 Vue 소스는 변경하지 않는다.

## 1. 기능과 정책

- 기존 기업 공시·채용공고·PDF 기반 가이드(F04~F06)를 유지한다.
- AI 경험 정리 인터뷰는 선택 사항. 사용자가 입력한 사건을 STAR 항목으로 보완한다. 이미 작성한 항목과 건너뛴 항목은 다시 묻지 않는다. 모르는 결과는 빈 문자열로 남긴다.
- AI는 질문을 생성할 뿐 사용자의 성과·숫자를 생성하지 않는다. 제목 후보는 실제 입력 문구의 앞 60자, 태그 후보는 입력 키워드 규칙으로 생성한다. 저장 전 사용자가 직접 수정한다.
- 경험 보관함에는 직접 작성하거나 기존 가이드의 추천 문구를 가져와 **사용자가 저장 버튼으로 확정한 경험만** 저장한다. 인터뷰 요청 자체는 DB에 저장되지 않는다.
- 가이드 생성 시 저장된 경험 ID를 선택적으로 최대 5개 전달한다. 기존 PDF 1~3개 연결 및 분석 대상 PDF 1개 선택 조건은 그대로다.
- 자소서 문항은 선택 사항. 기존 PDF 추천 경험의 AI 추천 근거와 자소서 문항을 활용해 작성 방향과 STAR 서술 순서를 제공한다. 완성 답변을 자동 생성하지 않는다. 확정 경험에는 공고·직무·공시의 태그 일치 여부와 실제 STAR 내용을 제공한다. 일치가 없으면 사용자 확인이 필요하다고 표시한다.
- 경험 원본이 수정·삭제되어도 이전 가이드 JSON의 STAR 스냅샷은 바뀌지 않는다. 가이드 생성 중 경험 버전이 바뀌면 409로 저장을 중단한다.
- 출처 PDF 삭제·원본 파일 누락 시 경험 및 기존 가이드 재조회에서 열람 불가 상태를 반환한다. 실제 파일이나 문서 삭제 API 자체는 이번 작업 범위가 아니다.

## 2. DB 마이그레이션 (기존 career_dev)

추가 SQL: `backend/db/010-user-experiences.sql`. users·applications가 이미 존재하는 기존 DB에 적용한다. 기존 테이블을 삭제하거나 다시 생성하지 않는다. 009 공시 해석 마이그레이션도 별도로 적용했는지 확인한다.

Windows CMD:

```cmd
cd /d C:\Users\SSAFY\Downloads\final_project-master\backend
apply-career-dev-010.cmd
start-career-dev.cmd
```

MySQL 비밀번호는 로컬 설정의 값으로 입력한다. 010은 최초 1회 적용한다. 중간에 실패했다면 두 테이블의 SHOW CREATE TABLE 결과를 확인한 뒤 누락된 DDL만 적용한다. 기존 데이터를 삭제하지 않는다. 팀 초기화 및 Linux 통합 실행기는 회원·지원 건 테이블 설치 이후 010을 적용하도록 연결했다.

| 테이블 | 역할 |
| --- | --- |
| user_experiences | 소유자, 제목, 태그, STAR 각 항목, 출처 문서 ID/쪽, version, 생성·수정 시각 |
| application_experience_uses | experience_id + application_id 복합 PK; 실제 가이드에 선택된 경험의 지원 건 사용 기록 |
| guides (기존) | result_json의 confirmedExperienceSnapshots, coverLetterGuidance, essayQuestion에 가이드 생성 당시 값을 보관 |

출처 문서 ID에는 의도적으로 FK를 걸지 않아 문서 삭제 후에도 과거 근거의 ID와 열람 불가 상태를 표시할 수 있다. 사용 경험 연결은 경험 또는 지원 건 삭제 시 삭제되지만, 삭제한 경험의 이전 가이드 스냅샷은 유지한다.

## 3. API 공통 규칙

- Base URL: http://localhost:18196 (프론트 Vite proxy 사용 시 상대 경로 /api/...)
- 모든 신규 API는 Authorization: Bearer <accessToken> 필요. 회원 ID를 요청 본문에서 받지 않고 JWT subject를 사용한다.
- Content-Type: application/json (POST/PUT).
- 숫자 ID는 Java long이므로 기존 wire.js의 numericId/parseWireJson과 같은 안전한 64비트 처리 권장.
- 본인의 저장된 경험만 조회·수정·삭제·선택할 수 있다. 타인/미존재는 404.
- 공통 응답: 400 ERR_INVALID_INPUT, 401 인증 실패, 404 ERR_NOT_FOUND (미존재/소유권 없음), 409 ERR_EXPERIENCE_CONFLICT (경험 수정 충돌), 503 ERR_DB_UNAVAILABLE (DB 문제). 기존 지원 건 revision 충돌은 ERR_REVISION_CONFLICT. SQL 및 개인 답변 원문을 오류 메시지에 노출하지 않는다.
- 기존 가이드 응답 스키마 guide-response-v4는 유지하며 신규 속성은 추가만 한다. 기존 저장본에는 새 속성이 없을 수 있다.

## 4. AI 경험 정리 인터뷰

### POST /api/v1/experiences/interview/next

요청 (최초 사건 설명):

```json
{
  "situation": "팀 프로젝트에서 프론트와 API 응답 형식이 달랐어요.",
  "task": "",
  "action": "",
  "result": "",
  "skipped": [],
  "aiConsent": true
}
```

- 각 STAR 문자열 0~4000자. 비어 있으면 해당 항목의 질문을 생성한다.
- skipped는 situation, task, action, result 중 건너뛴 항목 배열(최대 4개). 건너뛴 항목은 자동으로 채우지 않는다.
- aiConsent=true로 보낼 때만 GMS에 입력된 STAR 텍스트를 전달하여 다음 질문을 생성한다. 프론트에서 전송·비용 안내 및 동의 UI 필요. false/누락이면 기본 질문으로 진행한다. GMS 연결 실패 시에도 기본 질문을 반환한다.
- 각 요청은 지금까지 입력한 STAR 전체와 skipped를 전달한다. 서버 세션이나 임시 초안 저장은 없다.
- 최초 사건 설명 자체는 situation에 배치하되 사용자 검토 화면에서 STAR 분류를 수정할 수 있도록 한다.

응답 200 예시:

```json
{
  "field": "task",
  "question": "그 상황에서 본인이 맡은 역할과 과제는 무엇인가요?",
  "suggestedTitle": "팀 프로젝트에서 프론트와 API 응답 형식이 달랐어요.",
  "starSummary": {
    "situation": "팀 프로젝트에서 프론트와 API 응답 형식이 달랐어요.",
    "task": "", "action": "", "result": ""
  },
  "suggestedTags": ["협업", "개발"],
  "missingFields": ["task", "action", "result"],
  "completed": false,
  "aiGenerated": true
}
```

질문에 답하면 해당 field 키에 답변을 넣고 다시 요청한다. 모르면 해당 field를 skipped에 추가하고 재요청한다. 모든 항목이 작성되었거나 건너뛰었으면 completed=true, field/question=null. missingFields에 기억나지 않는 항목이 남는다. 최종 화면에서 title, tags, STAR를 수정하고 별도 저장 API를 호출한다.

## 5. 경험 보관함 API

| 메서드 | 경로 | 요청/응답 |
| --- | --- | --- |
| GET | /api/v1/experiences?keyword=API&company=가온테크 | 검색 결과 배열, 최신 수정순 최대 100건. keyword는 제목 또는 태그, company는 사용 기업 이름의 부분 문자열. 둘 다 선택 |
| GET | /api/v1/experiences/{experienceId} | 단일 경험 |
| POST | /api/v1/experiences | 사용자 확정 경험 저장, 201 |
| PUT | /api/v1/experiences/{experienceId} | 수정 전체 값 + expectedVersion, 200 |
| DELETE | /api/v1/experiences/{experienceId} | 204. 과거 가이드 스냅샷 유지 |

### POST 예시 (사용자 확인 후에만 호출)

```json
{
  "title": "API 명세 조율",
  "tags": ["협업", "문제 해결"],
  "situation": "프론트와 백엔드 응답이 달랐음",
  "task": "API 연동 문제 해결",
  "action": "Swagger로 응답 명세를 정리함",
  "result": "",
  "sourceDocumentId": 21,
  "sourcePage": 3
}
```

title 필수, 최대 200자; tags 최대 10개 각 40자; STAR 각 4000자 중 최소 한 항목 작성; 나머지 빈 문자열 허용. 출처 문서/쪽은 선택. 쪽은 양의 정수이며 문서 ID가 필요하다. 신규 연결 시 소유자의 원본 PDF 확인. 페이지는 사용자 기재 번호이며 실제 인용/쪽 내용 일치 검증을 보장하지 않는다. 기존에 삭제된 출처의 연결은 유지하거나 제거할 수 있다.

응답 201/200 예시:

```json
{
  "experienceId": 42, "version": 1,
  "title": "API 명세 조율", "tags": ["협업", "문제 해결"],
  "situation": "프론트와 백엔드 응답이 달랐음",
  "task": "API 연동 문제 해결",
  "action": "Swagger로 응답 명세를 정리함",
  "result": "",
  "sourceDocumentId": 21, "sourcePage": 3, "sourceStatus": "AVAILABLE",
  "usage": []
}
```

수정 시 동일한 입력 필드 전체와 조회한 version을 expectedVersion으로 전달한다. 서버가 version을 1 증가시킨다. 경쟁 수정 409. sourceStatus 값: NONE, AVAILABLE, UNAVAILABLE. usage 배열 원소: {applicationId, companyName, roleName}. 사용 기록은 지원 가이드 저장 성공 이후 추가된다.

기존 추천 경험 가져오기: GET /api/v1/guides/{guideId}의 recommendedExperiences[n].title과 evidence 중 type=DOCUMENT의 quote/documentId/page를 검토 폼에 표시한다. 모델이 추출한 quote를 그대로 확정된 사실로 처리하지 않는다. 사용자가 STAR 필드에 올바르게 배치하고 확인 후 POST한다. 별도 자동 가져오기용 API는 필요하지 않다.

## 6. 기존 지원 가이드 생성 API 확장 (중요)

### POST /api/v1/applications/{applicationId}/guides/from-saved

지원 건 생성/수정 API는 기존과 동일하다. 저장된 지원 건의 revision과 연결 PDF ID를 기준으로 요청한다.

기존 요청도 계속 동작한다:
```json
{"expectedRevision":1,"documentId":21}
```

확장 요청:
```json
{
  "expectedRevision": 1,
  "documentId": 21,
  "experienceIds": [42, 43],
  "experienceAiConsent": true,
  "essayQuestion": "팀 프로젝트에서 문제를 해결한 경험과 역할을 서술해 주세요."
}
```

- experienceIds는 선택(최대 5개, 중복 금지). 반드시 본인 보관함에서 저장 확정한 항목만 선택한다. 없는 경우 PDF 기반만으로 동일하게 생성한다.
- essayQuestion은 선택, 최대 2000자. 제공하면 해당 문항을 기존 GMS PDF 추천의 관련성 판단에 참고한다. 자소서 완성문 생성이 아니다.
- 외부 AI 전달 범위: 기존 PDF 원본, 기업 및 공고 자료, 직무, 선택한 자소서 문항. 보관함 경험을 선택하면 experienceAiConsent=true가 필수이며, 추가 GMS 요청 1회로 확정 STAR와 기존 PDF 분석 결과·직무·공고·기업 요약을 분석한다. 선택 경험이 없으면 추가 호출 없이 기존 가이드를 생성한다.
- 체크된 경험 내용의 버전과 지원 정보 revision을 저장 직전에 재검사한다. 변경되면 409.

응답 201: 기존 companyIssues/recommendedExperiences/interviewQuestions/warnings/generation/applicationInput 등을 그대로 반환하고 아래 런타임 속성이 추가된다 (예시 일부):

```json
{
  "guideId": 310,
  "applicationId": 100,
  "essayQuestion": "협업 경험을 설명해 주세요.",
  "coverLetterGuidance": [
    {
      "sourceType": "PDF",
      "title": "API 연동 경험",
      "experienceRef": "E1",
      "writingFocus": "기존 AI 추천 근거를 활용하는 방향",
      "outline": ["실제 상황과 과제", "본인의 행동과 선택 이유", "확인한 결과만 사용"],
      "evidence": []
    },
    {
      "sourceType": "VAULT",
      "title": "API 명세 조율",
      "experienceId": 42,
      "writingFocus": "사용자 선택 경험과 직무 연결점 확인",
      "missingFields": ["result"],
      "outline": ["실제 상황과 과제", "본인 행동", "확인한 결과만 사용"]
    }
  ],
  "confirmedExperienceSnapshots": [
    {
      "experienceId": 42, "version": 1, "title": "API 명세 조율",
      "tags": ["협업"], "situation": "응답 불일치", "task": "연동",
      "action": "Swagger로 명세 정리", "result": "",
      "sourceDocumentId": 21, "sourcePage": 3, "sourceStatus": "AVAILABLE"
    }
  ]
}
```

PDF 항목은 기존 AI의 경험 추천 이유 및 인용 근거를 재사용한다. 보관함 항목은 사용자 확정 내용의 스냅샷을 보존하고 GMS가 구체적 자소서 작성 방향, 예상 면접 질문·의도·꼬리 질문·답변 방향 및 추가 확인 사항을 분석한다. exact quote 검증, 결과 예시는 [보완 가이드 API](guide-experience-interview-api.md#5-보완-가이드-저장-post-7refine-guide-api-프로필) 참조. 이전 규칙 기반 저장본은 그대로 읽을 수 있다.

### GET /api/v1/guides/{guideId}

기존 저장된 JSON을 그대로 읽는다. 모델을 재호출하지 않는다. confirmedExperienceSnapshots 내 출처 원본이 연결된 항목에는 조회 시점 currentSourceStatus를 추가한다. 현재 열람 여부는 currentSourceStatus 우선, 없으면 저장 당시 sourceStatus를 사용한다. STAR/제목/태그/버전은 저장 당시 스냅샷 그대로다.

PDF 열람은 기존 GET /api/documents/{documentId}/file (JWT, application/pdf) 사용. UNAVAILABLE이면 열기 버튼 비활성화/안내.

## 7. 새 프론트에 추가할 화면과 연결 순서

1. **경험 보관함 페이지** (/experiences 권장): 검색, 경험 카드/테이블, 직접 작성·수정·삭제 모달/폼, 사용 기록, 출처 열람 불가 표시. GET/POST/PUT/DELETE 연결. PUT 요청에 expectedVersion 포함.
2. **AI 경험 인터뷰 화면**: 최초 사건 입력 → 동의 → next API 연속 호출. 답변 또는 건너뛰기 버튼, 질문 상태 및 로딩 표시. completed 이후 제목/태그/STAR 최종 검토 폼을 표시하고 확정 저장 POST 호출. 아직 확인되지 않은 결과를 미작성으로 표시. 사용자가 닫으면 저장하지 않는다.
3. **지원 준비 화면**: 기존 기업/직무/공고/PDF 선택은 유지. 보관함 조회 API로 선택형 체크박스 최대 5개, 선택적 자소서 문항 텍스트 영역 추가. 저장 API는 변경 없음; 생성할 때 experienceIds, essayQuestion 및 확정 경험 AI 전송 동의 experienceAiConsent를 전달한다.
4. **가이드 결과 화면**: 기존 기업 이슈·추천 경험·면접 질문 유지. coverLetterGuidance 섹션에서 title, writingFocus, outline, 미작성 항목, evidence 표시. confirmedExperienceSnapshots에서 사용한 확정 경험 내용과 버전 표시. 기존 가이드에는 속성이 없을 수 있으므로 null/빈 배열 처리. 자소서 작성 방향은 제출용 완성본과 구분한다.
5. **추천 경험 가져오기 버튼**: 가이드 recommendedExperiences에서 제목과 문서 근거를 보관함 검토 폼으로 넘긴다. 저장 전 사용자가 정리한다. URL, 로그, 로컬 스토리지에 개인 PDF 내용이나 JWT·키를 저장하지 않는다.
6. **지원 기록**: 기존 GET 가이드 응답만 호출해 동일한 결과를 재조회한다. 원본 경험 변경 후에도 해당 저장본은 유지된다는 안내를 표시한다.

기존 Vue 파일에 대응시키면 router.js/App.vue에 경험 페이지 진입, ExperienceView(신규), PreparationView와 applicationApi.js에 선택 필드, GuideView에 작성 가이드/스냅샷, GuideEvidence/PdfViewer에 출처 표시가 필요하다. 별도 프론트에서는 동일 API 계약만 구현하면 된다. 기존 Vue 코드는 수정하지 않는다.

## 8. 변경 코드 및 검증

- experience/ExperienceController.java: 인증된 경험 보관함·인터뷰 API
- experience/ExperienceService.java: 본인 CRUD/검색/버전/출처/사용 기록
- experience/ExperienceInterview.java: STAR 다음 질문, 건너뛰기, GMS 동의 기반 질문 및 기본 질문 fallback
- experience/CoverLetterGuidance.java: 기존 AI 경험 및 선택 확인 경험에서 작성 방향 도출
- application/ApplicationGuideController.java, guide/dto/GuideGenerationInput.java, guide/ai/GuideGenerationService.java, GuideInputValidator.java, resources/prompts/guide-system.txt: 기존 가이드에서 문항 및 확정 경험 입력 확장
- guide/api/GuideQueryController.java: 스냅샷의 현재 출처 상태 표시
- auth/SecurityConfig.java: 신규 API JWT 보호
- db/010-user-experiences.sql, apply-career-dev-010.cmd, dev/team/TeamDatabase.java, dev/integration-db: 마이그레이션
- ExperienceFeaturesTests, ExperienceApiTest, ApplicationGuideControllerTest: 인터뷰 skip/미작성·스냅샷·기존 경로 호환 검증용 테스트 코드
- Java 컴파일 및 bootJar 성공. 테스트 의존성 spring-boot-starter-webmvc-test:4.2.0의 오프라인 캐시 누락으로 JUnit 실행 미완료. JAR의 실제 클래스에서 인터뷰 질문·skip·미작성 상태·자소서 작성 방향·스냅샷 로직을 비과금 스모크 검사하여 통과했다. guide-api/gms/mysql/local-services 프로필 서버 기동 로그 확인 후 검증 서버 종료. MySQL 127.0.0.1:3306 연결 시간 초과로 010 적용 미완료. 실제 유료 GMS 질문 생성 및 HTTP/DB 통합 검증은 미완료.

## 신규 가이드 기반 대화형 흐름 (2026-12-22)
직접 STAR 작성은 선택 경로로 유지한다. 기본 사용자 흐름은 1차 가이드 이후 PDF 추천 경험 카드에서 AI 인터뷰를 시작하는 방식이다. 세션과 보완 가이드의 최신 API는 [가이드 기반 경험 인터뷰](guide-experience-interview-api.md) 참조.
