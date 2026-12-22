# 삼성전자 가이드 로컬 테스트 HTML

- 파일: `backend/src/main/resources/static/guide-test.html`
- 실행: backend에서 `start-career-dev.cmd`로 서버 기동 후 http://127.0.0.1:18196/guide-test.html 접속.
- 정식 Vue 프런트는 변경하지 않는다. 새 PDF 관리 기능에는 백엔드 012 마이그레이션과 서버 재시작이 필요하다.
- 테스트 계정으로 로그인 또는 가입 후 로그인한다. 삼성전자는 DART 고유번호 00126380으로 DB에서 조회한다.
- 10MB 이하 PDF, 지원 직무, 채용공고 본문 및 선택 자소서 문항 입력. 선택적으로 STAR 인터뷰 및 검토 경험 저장 후 체크(최대 5개).
- GMS 제공 범위를 확인해 동의한 뒤 생성. 실제 공시를 확인하지 못하면 생성 중단, HTTP/응답 상태 및 오류를 화면에 표시한다.
- 생성 성공 시 기업 이슈, 추천 경험, 면접 질문, 자소서 작성 방향, 확정 경험 스냅샷과 원본 JSON을 확인한다. guideId로 저장본 재조회 시 AI 미호출.
- 화면을 다시 열면 로그인 필요. 같은 화면에서 재시도 시 성공한 업로드/동일 지원 건은 재사용하며 재생성은 새 가이드가 저장될 수 있다. 데이터는 실제 로컬 DB와 원본 저장 폴더에 남는다.

## 호출 순서

| API | 목적 |
|---|---|
| POST /api/auth/signup | 선택 회원가입 |
| POST /api/auth/login, GET /api/users/me | 토큰 발급 및 본인 확인 |
| GET /api/v1/companies?keyword=00126380&size=10 | 삼성전자 내부 companyId 조회 |
| POST /api/v1/companies/{companyId}/select | 공시 수집 및 비교 저장 |
| GET /api/v1/companies/{companyId} | 공시 목록 확인 |
| POST /api/documents | multipart file PDF 저장 |
| POST /api/v1/applications | companyId, roleName, postingText, documentIds 저장 |
| POST /api/v1/applications/{id}/guides/from-saved | expectedRevision, documentId, experienceIds, essayQuestion |
| GET /api/v1/guides/{guideId} | 저장 가이드 조회 |
| POST /api/v1/experiences/interview/next | STAR 질문, 건너뛰기, AI 동의 |
| GET/POST /api/v1/experiences | 확인된 경험 목록 및 저장 |

신규 기능 전체 API 계약은 [경험 인터뷰·보관함 API 명세](experience-interview-vault-api.md) 참조.
실제 GMS 요청에는 비용이 발생할 수 있으므로 사용자가 명시적으로 버튼을 눌러 수행한다. 공시 API 키와 GMS 키는 서버 설정만 사용하고 HTML에 넣지 않는다.

## 검증

2026-12-22: 실제 Java Controller의 메서드·요청·응답을 대조하고 Node.js로 스크립트 문법 확인. 실행 환경에서 18196 HTTP 접속은 타임아웃되어 실제 브라우저, DB, GMS 요청은 확인하지 못했다. 사용자 제공 서버 기동 로그는 Tomcat 18196 시작 성공을 표시한다.

## 2026-12-22 추가
011 적용 후 가이드 결과 아래의 AI 경험 인터뷰에서 추천 경험을 선택해 질문에 답하거나 건너뛴다. 답변 확인 후 저장과 보완 가이드 생성이 가능하다. [API 명세](guide-experience-interview-api.md).

## 2026-12-22 GMS 맞춤 분석

보완 가이드 생성 버튼 위의 별도 전송 동의를 확인하고 누른다. 추가 GMS 호출은 시간이 걸릴 수 있다. 기존 보관함은 그대로 두고 새 가이드만 저장하며, 인증·API 오류는 진행 로그에서 확인한다. 기존 저장 가이드를 불러와 최근 인터뷰 이어보기 후 새 보완 가이드로 생성할 수 있다. 모델은 gpt-6-luna.
## PDF 보관 및 삭제 확인

로그인한 뒤 테스트 화면의 **내 PDF 목록 및 사용량** 버튼으로 회원별 보관 개수(최대 10개)를 확인한다. 문서별 삭제 버튼은 사용자 확인 후 원본을 삭제하고 목록과 사용량을 갱신한다. 10개가 저장되어 있으면 더 이상 업로드할 수 없으며, 직접 선택해 삭제한 후 추가할 수 있다. 기존 가이드 및 경험 기록은 유지된다. 기존 DB에는 먼저 `backend/apply-career-dev-012.cmd`를 적용한다.
