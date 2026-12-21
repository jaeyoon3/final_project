# 지원 건·지원 기록 API (C)

## 1. API 계약

기준은 팀 역할표의 F05·F07과 S04·S06이다. 모든 요청은 `Authorization: Bearer <accessToken>`을 사용한다. 사용자 ID는 JWT에서 얻는다. 없는 기업·지원 건·문서 또는 다른 회원 소유 자료는 404를 반환한다.

| 메서드 | 경로 | 성공 |
|---|---|---|
| GET | `/api/documents/{documentId}/content` | 200, 소유자의 PDF 원본 · 캐시 저장 금지 |
| POST | `/api/v1/applications` | 201, 지원 건 상세 |
| GET | `/api/v1/applications` | 200, 페이지 목록 |
| GET | `/api/v1/applications/{id}` | 200, 지원 건 상세 |
| PATCH | `/api/v1/applications/{id}` | 200, 수정된 상세 |
| DELETE | `/api/v1/applications/{id}` | 204 |
| GET | `/api/v1/guides/{id}` | 200, 기존 저장본 |
| DELETE | `/api/v1/guides/{id}` | 204 |
| POST | `/api/v1/applications/{id}/guides/from-saved` | 201, 저장된 입력으로 생성한 가이드 (`guide-api` 프로필) |

### 지원 건 생성 및 수정

```json
{
  "companyId": 10,
  "roleName": "백엔드 개발자",
  "postingText": "외부 시스템 연동 경험 우대",
  "documentIds": [21],
  "disclosures": [],
  "keywords": ["멱등성", "분산 처리"],
  "recentIssues": ["응답 유실 때 중복 처리를 막는 방법을 설명하고 싶습니다."]
}
```

기업 ID와 직무명(1~200자), 본인 PDF 1~3개가 필요하다. 중복 문서 ID는 400이다. 공고 본문은 선택이며 공백·null은 직무명 기준(ROLE_ONLY)이다. URL만 있으면 400이다. 같은 기업·직무로 여러 지원 건을 만들 수 있다.

공고와 별도로 `disclosures`에는 `{"rceptNo":"20261116000001","publishedOn":"2026-11-16","title":"분기보고서 (예시)"}` 형식의 객체를 최대 20개 보낸다. 접수번호는 14자리, 제목은 300자까지다. `keywords`는 50자 이내 최대 12개, `recentIssues`는 450자 이내 최대 6개다. 생성 시 생략한 배열은 비어 있다. 수정 시 생략하면 유지하고 빈 배열을 보내면 해당 목록을 지운다. 배열 자체가 null인 수정은 거부한다. [지원 버전 테이블](../db/c-application-revisions.sql) 다음에 [참고 자료 테이블](../db/c-application-context.sql)을 적용한다.

PATCH는 `expectedRevision`(필수)과 변경할 `roleName`, `postingText`, `documentIds`를 받는다. 빠진 필드는 유지하고 명시적 null 공고는 삭제한다. 회사 변경은 새 지원 건으로 처리한다. 버전 불일치는 409이다. 입력이 달라질 때만 지원 건 revision이 증가하며 공고 내용이 바뀔 때만 postingVersion이 증가한다. 생성·수정·문서 연결 및 버전 저장은 단일 트랜잭션이다.

상세 응답에는 applicationId, companyId, companyName, roleName, postingText, status, revision, postingVersion, recommendationBasis, documents, createdAt, updatedAt, guides, latestGuideId, changeReasons가 포함된다. 목록은 page=0, size=20 기본값 및 최대 100으로 최신 수정일·ID 내림차순이며 items, page, size, totalElements를 반환한다.

생성 응답 예시 [201]

```json
{
  "applicationId": 31,
  "companyId": 10,
  "companyName": "가상기업",
  "roleName": "백엔드 개발자",
  "postingText": "외부 시스템 연동 경험 우대",
  "status": "DRAFT",
  "createdAt": "2026-12-21T11:00:00",
  "updatedAt": "2026-12-21T11:00:00",
  "revision": 1,
  "postingVersion": 1,
  "recommendationBasis": "POSTING",
  "documents": [{"documentId":21,"fileName":"portfolio.pdf"}],
  "disclosures": [],
  "keywords": ["멱등성", "분산 처리"],
  "recentIssues": ["응답 유실 때 중복 처리를 막는 방법을 설명하고 싶습니다."],
  "guides": [],
  "latestGuideId": null,
  "changeReasons": []
}
```

공고를 삭제하려면 `PATCH /api/v1/applications/31`에 `{"expectedRevision":1,"postingText":null}`을 보낸다. 응답 revision 및 postingVersion은 2이고 recommendationBasis는 ROLE_ONLY이다. 기존 공고 원문은 application_revisions에 보존된다.

### 지원 기록과 삭제

가이드 상세는 기존 D API의 저장 JSON을 사용한다. 가이드 목록은 ID, 생성일, 변경 이유를 제공한다. 가이드 입력 스냅샷과 현재 직무·공고·문서·기업 근거를 비교한다. 기존 가이드에 스냅샷이 없는 경우 UNKNOWN_INPUT을 표시한다. 지원 건 삭제는 해당 가이드와 문서 연결, 지원 버전 이력을 같은 트랜잭션에서 제거한다. 원본 PDF와 공개 기업 정보는 각각의 기존 API에서 관리한다.

오류 본문은 `code`, `message`이다. 400 ERR_INVALID_INPUT 또는 ERR_POSTING_TEXT_REQUIRED, 404 ERR_NOT_FOUND, 409 ERR_REVISION_CONFLICT, 503 ERR_DB_UNAVAILABLE를 사용한다.

목록의 `guides[]`는 `guideId`, `createdAt`, `changeReasons`와 함께 `selectedDocumentId`, `applicationRevision`, `modelId`를 제공한다. 오래된 기록에는 이 값이 없을 수 있다. 참고 공시·키워드·이슈가 다르면 `PREPARATION_CONTEXT_CHANGED`를 반환한다. 저장된 가이드 단건을 읽으면 해당 지원 버전의 공고를 `applicationInput.postingText`에 채운다.

### 저장 입력으로 가이드 생성 (D 연동)

- 기본 동작은 같은 사용자의 같은 지원 버전·입력·PDF·모델·프롬프트에 저장된 결과를 재사용한다. 새 생성과 재사용은 모두 201이며 `generation.reused`로 구분한다. 저장본 열람은 GET이며 모델을 호출하지 않는다.
- 재분석할 때만 요청에 `"forceRegenerate": true`를 추가한다. 비용이 발생할 수 있고 기존 결과를 남긴 채 새 가이드를 추가한다. 동일 서버에서 진행 중인 같은 분석은 한 번만 수행한다.
- 공시는 서버가 기업별 OpenDART 목록에서 재확인한다. `verifiedDisclosures`와 `unverifiedDisclosureCount`로 확인 범위를 밝힌다. 사용자 입력은 관심사로 전달하며 회사 근거로 인용하지 않는다.
- 문장 제안이 있는 응답의 `writingSuggestions[]`는 `kind`, `experienceRef`, `documentCitationId`, `suggestion`, `reason`을 포함한다. 지정한 경험의 PDF 인용을 찾아 원문과 제안을 함께 표시한다. 과거 결과에는 이 항목이 없을 수 있다.

`POST /api/v1/applications/{id}/guides/from-saved` 에 `{"expectedRevision":1,"documentId":21}`을 전달한다. D의 기존 PDF 단일 분석 계약 때문에 문서를 여러 개 연결했다면 생성에 사용할 문서 하나를 선택한다. 한 개만 연결된 경우 documentId를 생략할 수 있다. 서버가 저장된 직무·공고·문서·기업 보고서를 조립하고 기존 D 생성·검증·저장 서비스를 사용한다. 생성 완료 직전에 입력 스냅샷을 다시 비교하고 변경된 입력은 409로 거절한다. 성공한 가이드에 `applicationInput` 메타데이터를 저장한다. 기존 snake_case 생성 API도 사용할 수 있다. 기존 API로 생성한 가이드는 스냅샷 정보가 없어 UNKNOWN_INPUT으로 표시될 수 있다.

## 2. 구현 순서와 기록

1. 지원 건 및 문서 연결 저장, 소유권 검증
2. 목록·상세, 지원 건 수정, 공고 버전
3. 삭제, 가이드 저장본과 입력 변경 이유
4. 통합 검증 및 실제 API 계약 갱신

1~2단계 구현은 `application` 패키지와 `c-application-revisions.sql`에 반영했다. 기존 지원 행은 최초 수정 시 revision 1의 현재 상태를 보존한다. API는 본인 소유 자료만 저장·조회하고 동일 요청의 무변경 PATCH에서는 버전을 올리지 않는다. QuickStart는 기존 초기화 SQL의 체크섬을 유지하면서 새 마이그레이션을 뒤에 실행한다. 검증 결과는 4단계에서 기록한다.

3단계 구현은 지원 건과 가이드 삭제, 지원 기록의 변경 이유, 저장 입력 기반 가이드 생성으로 구성했다. 변경 이유 코드는 ROLE_CHANGED, POSTING_CHANGED, DOCUMENTS_CHANGED, COMPANY_DATA_CHANGED, UNKNOWN_INPUT이다. 가이드 조회는 GMS 활성화 없이 사용할 수 있다. 기존 DB를 수동으로 관리하는 경우 `schema.sql` 또는 통합 DB의 기본 테이블을 먼저 준비하고 `c-application-revisions.sql`을 적용한다. 회사 분석 및 출처 테이블은 A의 001~008 마이그레이션을 사용한다.

S04에서 지원 건을 저장한 후 받은 applicationId와 revision을 이용해 저장 입력 기반 생성 API를 호출한다. S06은 목록과 상세에서 latestGuideId 또는 guides의 ID를 선택해 저장본을 조회한다. 저장 입력 기반 생성 결과의 상세 조회는 최신 변경 이유를 함께 반환한다. legacy 결과는 내용 그대로 반환하며 지원 기록 목록에서 UNKNOWN_INPUT을 제공한다. 중복 AI 요청 병합과 모델 실패 재시도는 D의 책임이며 현재 새 생성 경로에서도 자동 병합되지 않는다.

### 커밋 구성

1. `feat: 지원 이력 DB 마이그레이션 등록` — revision 테이블과 QuickStart·통합 DB 초기화 연결
2. `feat: 지원 건·가이드 API 추가` — 지원 건 CRUD, 저장 가이드 조회·삭제, 변경 이유, 저장 입력 기반 생성 및 API 테스트
3. `docs: 지원 건 API 계약 및 검증 기록 추가` — 이 문서와 기존 API 명세의 관련 문서 연결

## 3. 검증 결과 (2026-12-21)

Java 21에서 다음 명령을 수행했다.

```powershell
cd backend
.\gradlew.bat test compileTeamDevJava --console=plain
```

전체 153개 테스트 중 141개 성공, 실패·오류 0개, MySQL 전용 환경 변수가 필요한 12개 건너뜀. Team QuickStart 코드도 컴파일에 성공했다.

| 검증 내용 | 결과 |
|---|---|
| JWT 미인증 요청 401, 다른 회원의 문서·지원·가이드 404 | 통과 |
| 지원 건 생성 201, 목록 소유자 분리, 문서 연결 | 통과 |
| URL만 입력 시 400, 공고 삭제 후 ROLE_ONLY | 통과 |
| revision 충돌 409, 동일 입력의 무변경 수정, 기존 공고 보존 | 통과 |
| 가이드 상세 조회, 공고 수정 후 변경 이유 | 통과 |
| 지원 건·가이드 삭제, 원본 문서 유지 | 통과 |
| 저장 입력 생성의 호출 순서 및 생성 중 입력 변경 시 저장 방지 | 통과 |

`ApplicationApiTest`는 H2 기반 실제 Spring MVC·JWT·MyBatis 통합 테스트다. `ApplicationGuideControllerTest`는 모델과 저장소를 모의 객체로 대체한 생성 연동 테스트다. 실제 MySQL 마이그레이션 실행과 실제 GMS 생성은 이번 검증 환경에서 수행하지 않았다.
