# 개인 PDF 보관 및 삭제 API

## 정책

- 회원별 활성 PDF 최대 10개, 파일당 기존 10MB 제한 유지. 다른 회원의 개수와 별개다.
- 10개를 이미 저장한 상태에서 업로드하면 409. 기존 파일을 자동 삭제하지 않는다.
- 사용자가 직접 선택한 PDF만 원본 파일을 삭제한다. 삭제 이후 다시 한 자리를 사용할 수 있다.
- 기존 지원 건, 저장된 가이드, 경험 보관함 및 사용 이력은 유지한다. 원본 열람은 불가능하며 삭제한 PDF는 새 가이드 생성에 사용할 수 없다.
- 기존에 10개를 초과한 회원도 자동 삭제하지 않는다. 9개 이하가 될 때까지 신규 업로드가 제한된다.
- 서버 설정 `DOCUMENT_MAX_PER_USER`의 기본값은 10이다.

## 공통

기본 서버: http://127.0.0.1:18196. 모든 요청은 로그인 후 `Authorization: Bearer <accessToken>` 헤더 필요.

| 메서드 | 경로 | 성공 |
|---|---|---|
| GET | /api/documents | 200, 활성 문서 배열 |
| GET | /api/documents/quota | 200, 사용량 |
| POST | /api/documents | 201, multipart/form-data의 file 필드 |
| GET | /api/documents/{documentId} | 200, 문서 상세 |
| GET | /api/documents/{documentId}/file | 200, PDF 원본 |
| DELETE | /api/documents/{documentId} | 204, 응답 본문 없음 |

### 사용량 조회

```json
{"count": 10, "maxDocuments": 10, "remaining": 0}
```

### 업로드 한도 초과

HTTP 409

```json
{"code":"DOCUMENT_LIMIT_REACHED","message":"PDF는 최대 10개까지 보관할 수 있습니다. 기존 문서를 삭제한 후 등록해 주세요."}
```

### 선택 삭제

`DELETE /api/documents/21` (본문 없음). 소유자 JWT를 확인한다. 동일한 문서를 소유자가 다시 삭제해도 204다. 삭제된 문서는 일반 목록에서 제외되며 상세 및 원본 요청은 404다.

| 오류 | 코드 | 처리 |
|---|---|---|
| 401 | 인증 오류 | 재로그인 |
| 404 | DOCUMENT_NOT_FOUND | 없는 문서 또는 타인 문서 |
| 409 | DOCUMENT_LIMIT_REACHED | 목록에서 문서 선택 삭제 후 업로드 |
| 503 | DOCUMENT_DELETE_FAILED | 파일 삭제 실패, 잠시 후 재시도 |

## 기존 기록과 출처

지원 건 조회의 연결 문서 목록은 기존 문서 ID와 이름 및 `sourceStatus`(AVAILABLE/UNAVAILABLE)를 표시한다. 삭제한 문서는 새 분석 대상으로 사용할 수 없으므로 필요 시 지원 건 PATCH의 documentIds를 활성 문서 ID로 교체한다. 기존 가이드 본문과 이력은 유지하고, 저장 가이드 조회의 DOCUMENT 근거 및 확정 경험 스냅샷에서 `currentSourceStatus`, 경험 보관함에서 `sourceStatus`로 원본 열람 가능 여부를 확인한다.

## 프론트 연동 방법

1. 문서 관리 화면에서 목록과 quota를 호출해 '10 / 10'처럼 표시한다.
2. 각 문서에 삭제 버튼을 두고, 원본 삭제 및 기존 가이드 유지 안내와 사용자 확인을 받는다.
3. DELETE가 204이면 목록과 quota를 갱신한다. 삭제 문서가 현재 업로드 선택에 있다면 해제한다.
4. remaining이 0이면 업로드 불가를 안내하고, 서버의 409도 별도 처리한다.
5. 출처 상태가 UNAVAILABLE이면 원본 열람 버튼을 비활성화하고 '삭제되었거나 열람할 수 없는 원본'을 표시한다.

## DB 및 실행

기존 career_dev에서는 서버를 종료하고 backend 디렉터리에서 미적용 012를 한 번 실행한다.

```cmd
apply-career-dev-012.cmd
start-career-dev.cmd
```

012는 document_deletions 테이블만 추가한다. 기존 documents 행은 참조 보존을 위한 메타데이터로 남기고 실제 PDF 파일만 삭제한다. 사용자 행 잠금으로 동시 업로드/삭제의 한도 검사를 직렬화한다. 파일 삭제 오류 발생 시 DB 트랜잭션은 롤백한다. 파일 시스템과 MySQL은 하나의 원자적 트랜잭션을 공유하지 않으므로 파일 삭제 후 DB 커밋 자체가 실패하면 동일 문서 삭제를 재시도해야 한다.

검증용 페이지: http://127.0.0.1:18196/guide-test.html
