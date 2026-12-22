# D 담당 — PDF·회사 정기보고서 요약·채용공고 계약 v4

HTTP 요청·응답·오류 목록은 [API 명세서](api-spec.md)에 정리했다. POST 생성·GET 조회 Controller와 오류 응답을 구현했으며 guide-api 프로필에서 실행한다.

2026-12-13 수정. 회사 입력을 companyDisclosure에서 company_report로 교체했다.
회사 보고서 원문이나 DART의 특정 사업 개요를 받지 않고, A가 company_sources에 저장한 summary와 change_summary를 사용한다.
사용자 PDF 원본을 GMS에 첨부하는 방식과 채용공고 원문 입력은 유지한다.

## 입력과 데이터 원천

[기본 입력 예시](examples/guide-local-input.json), [MIS 더미 실행 입력](examples/guide-demo-input.json).

| 입력 필드 | 데이터 원천·의미 |
|---|---|
| application_id | 지원 건 ID |
| target_role | applications.job_title, 지원 직무 |
| user_document | 서버에 저장된 사용자 PDF 원본 정보 |
| company_report.summary | company_sources.summary, 보고서 요약 텍스트 |
| company_report.change_summary | company_sources.change_summary, 이전 보고서와 비교해 정리된 텍스트 |
| posting_text | applications.posting_text, 채용공고 본문 |

company_report는 summary와 change_summary 두 텍스트만 가진다. 필요한 회사 내용은 두 텍스트에 모두 포함된 것으로 취급한다. 비교는 상위 모듈에서 이미 수행한 것이다.
D는 두 텍스트를 받아 사용자 경험과 지원 직무에 연결해 가이드를 생성한다. 원본 보고서를 다시 수집하거나 비교하지 않는다.
이 단계에서는 DB 직접 조회 없이 DTO로 받는다. MyBatis 연동 시에도 회사 분석 입력은 위 두 컬럼의 텍스트다.

```json
{
  "company_report": {
    "summary": "보고서를 정리한 요약 텍스트",
    "change_summary": "이전 보고서 대비 변경 사항을 정리한 텍스트"
  }
}
```

회사 입력 DTO와 AI에 전달하는 company_report 객체 모두 summary와 change_summary 두 필드만 사용한다. 기업명·ID·제목·URL을 요구하지 않는다.
이전 계약의 rceptNo·section·text는 받지 않는다. 로컬 실행은 알 수 없는 JSON 필드를 거부하므로 예전 입력도 새 계약으로 바꿔야 한다.
예시 파일의 회사와 보고서 내용은 모두 더미다. 기존 삼성전자 사업 개요를 실제 비교 요약인 것처럼 재사용하지 않았다.

## 자료가 비어 있는 경우

- summary와 change_summary 모두 있음: 두 자료를 구분해서 전달한다.
- summary만 있음: 요약만 사용한다. 비교 자료가 없다는 것을 '변경 없음'으로 해석하지 않는다.
- change_summary만 있음: 해당 비교 요약만 사용한다. 없는 현재 보고서 요약을 만들어내지 않는다.
- 둘 다 null·공백 또는 company_report=null: companyDataStatus=NO_DATA, 회사 이슈는 []다. PDF·직무·공고로 나머지 분석을 진행한다.

빈 값에 대한 판단은 서버가 수행한다. AI가 없는 회사 근거를 인용하면 ERR_AI_INVALID_RESULT로 거부한다.

## PDF 원본과 채용공고

통합 HTTP 요청은 `user_document.document_id`와 `file_ref`를 전달한다. 지원 건에 연결된 본인 문서의 파일명·저장 경로는 서버가 B의 문서 레코드에서 조회한다. CLI 파일 예시는 입력 JSON의 `file_name`과 `local_file_path`를 사용한다. 두 경로 모두 원본 PDF를 모델에 파일로 첨부한다.
입력 file_ref는 F1, page는 1부터 시작하는 분석 대상 페이지다. null이면 전체 문서를 분석한다.
서버는 PDF 구조에서 전체 페이지 수를 읽고 범위 밖 선택 페이지를 AI 호출 전에 거부한다. 손상되어 읽을 수 없는 파일·암호화 파일·페이지 없는 파일도 거부한다.
전체 페이지 수만 확인하며 텍스트 추출·OCR·렌더링·원본 변경은 하지 않는다.
page를 지정해도 전체 원본을 첨부하고 분석 범위를 지시한다. 페이지를 잘라 보내지는 않는다.
외부 사용자가 준 임의 경로를 열지 않고 서버 저장 루트 안의 PDF만 허용한다. 로컬 PDF·입력·결과는 Git 제외 대상이다.

공고가 있으면 POSTING으로 분석하고, 없으면 ROLE_ONLY다. URL만 있는 공고는 본문 입력을 안내한다.
2026-12-11에 실제 PDF 첨부 호출을 성공시켰다. 당시 기업 입력은 v3 사업 개요였으며, 그 결과를 v4 실행 결과로 표시하지 않는다.

## AI 전달 형식과 회사 근거

[AI 요청 예시](examples/guide-model-input.json).

Responses API의 input_file에는 실제 PDF 바이트를 Base64로 넣고, input_text에는 guide-input-v4 컨텍스트를 보낸다.
예시의 <ACTUAL_PDF_BASE64>는 자리 표시자로, 그대로 호출할 수 없다.
Spring AI의 UserMessage media와 OpenAiResponsesChatOptions.outputSchema를 사용한다.
AI 컨텍스트의 user_document.page_count는 서버가 읽은 전체 페이지 수다. 외부 로컬 입력에 이 값을 추가할 필요는 없다.
로컬 경로·소유자 정보는 텍스트 컨텍스트에 넣지 않는다. PDF 원본 자체에는 개인정보가 포함될 수 있다.

| 근거 ID | 실제 입력 | 응답 출처 필드 |
|---|---|---|
| C1_SUMMARY | company_report.summary | company_sources.summary |
| C1_CHANGE_SUMMARY | company_report.change_summary | company_sources.change_summary |
| P1 | posting_text | applications.posting_text |
| D1 등 | AI가 원본 PDF에서 읽어 반환 | documentEvidence의 fileRef·page·quote |

company_report 안에는 근거 ID 같은 추가 필드도 넣지 않는다. 요약은 C1_SUMMARY, 변경 요약은 C1_CHANGE_SUMMARY로 참조하도록 시스템 프롬프트가 안내하며, 실제 텍스트가 있는 항목만 허용한다.
두 텍스트가 모두 없으면 company_report 자체를 null로 전달한다.
요약과 변경 요약을 하나로 합치지 않으므로 어떤 컬럼을 근거로 분석했는지 추적할 수 있다.

## 생성 결과와 화면 응답

[AI 결과 예시](examples/guide-model-output.json), [화면 응답 예시](examples/guide-response.json).

| 영역 | 필드 | 의미 |
|---|---|---|
| 회사 이슈 | companyIssues[] | 요약·변경 요약에 나온 과제와 직무의 관련성 |
| 추천 경험 | recommendedExperiences[] | PDF의 경험, 추천 이유, 회사 이슈·공고·문서 근거 참조 |
| 면접 질문 | interviewQuestions[] | 연결 경험, 질문, 질문 의도, 답변 준비 근거 |
| PDF 인용 | documentEvidence[] | AI가 읽은 문장·페이지. 화면에는 해당 항목의 evidence로 붙임 |
| 안내 | warnings[] | 없는 비교 자료, 부족한 근거 등 |

AI 출력은 guide-result-v4, 화면 응답은 guide-response-v4를 유지한다. 신규 PDF 생성의 프롬프트 버전은 guide-prompt-v5이며, 확정 경험 분석은 confirmed-experience-v2다. 기존 저장본의 프롬프트 버전은 변경하지 않는다. [가독성 지침 및 응답 예시](../../docs/guide-readability-v1.md).
회사 이슈는 최대 3개, 성공 결과의 추천 경험은 1~3개, 면접 질문은 1~5개다.
회사 이슈의 summary는 결과 설명 필드다. 입력의 summary와 change_summary 양쪽을 근거로 작성할 수 있으며 companyCitationIds로 사용한 쪽을 표시한다.
companyCitationIds에는 실제 사용 가능한 C1_SUMMARY·C1_CHANGE_SUMMARY만 들어갈 수 있다.

회사 근거 evidence에는 sourceTable=company_sources, sourceField=summary 또는 change_summary,
quote와 validationStatus=INPUT_MATCHED를 서버가 붙인다. 입력에 없는 기업 식별 메타데이터는 만들지 않는다.
quote는 해당 DB 컬럼에서 받은 텍스트 그대로다. 원본 보고서의 직접 인용으로 표시해서는 안 된다.
INPUT_MATCHED는 제공한 요약 텍스트와 일치한다는 뜻이며 상위 모듈의 비교 정확성을 검증했다는 뜻은 아니다.

문서 인용은 원래대로 MODEL_REPORTED다. 서버는 원문 문장 일치를 독립 검증하지 않는다.
서버가 문서 ID·파일명을 붙이고 구조·실제 전체 페이지 범위·선택 페이지 일치·중복 ID·참조 관계를 검사한다.
잘못된 JSON·중복 JSON 키·추가/누락/null 필드·타입 불일치·뒤에 붙은 데이터도 거부한다. 문자열로 된 페이지 번호나 소수 페이지를 정수로 바꿔 수용하지 않는다.
질문의 answerCitationIds는 연결 경험의 문서 인용만 가리킨다. 원문에 없는 경험·성과는 만들지 않도록 지시한다.
문서에 추천 근거가 없거나 잘못된 AI 결과는 성공 가이드로 저장하지 않는다.
완료되지 않은 응답과 검증 실패는 ERR_AI_INVALID_RESULT, 읽을 수 있지만 활용할 경험이 없는 결과는 ERR_DOCUMENT_UNREADABLE로 실패 처리한다.
CLI는 검증을 통과한 뒤에만 파일 저장을 실행한다. 검증 실패 시 새 파일이 생기지 않고 기존 성공 결과도 보존된다.
인용 페이지가 실제로 존재하는지 확인하는 것과 인용문이 해당 페이지 원문인지 확인하는 것은 별개다. 후자는 아직 자동 검증하지 않는다.

## 저장과 팀 연동

CLI는 gms-guide-demo에서 로컬 파일로 저장하고, gms-guide-save에서 MyBatis로 guides에 저장한다. guide-api는 HTTP 요청으로 생성·검증·DB 저장을 수행한다. 통합 HTTP API는 B의 인증과 소유권 검사를 적용한다. 입력 버전·중복 제어는 후속 단계다.
generation에는 모델·프롬프트 버전·응답 ID·PDF SHA-256·소요 시간·토큰 사용량을 기록한다.
4단계부터 generation.pdfPageCount에도 실제 전체 페이지 수를 기록한다.
DB 저장 단계의 입력 해시에는 PDF 원본, 선택 페이지, 지원 직무, 실제 summary/change_summary 텍스트, 공고, 모델·프롬프트·설정을 포함해야 한다.
요약 텍스트가 갱신되면 다른 입력으로 식별해야 한다.

- A: company_sources.summary / change_summary 두 텍스트 제공.
- B: PDF 원본·문서 ID·파일명·소유권 제공. 페이지별 추출은 요구하지 않음.
- C: 지원 건의 직무·공고·선택 문서 정보 제공.
- D: 세 입력을 조합한 생성·근거 참조 검증·입력 버전 저장·중복 방지·재시도 담당.

초기 D 단독 검증은 합성 데이터로 수행했다. 이후 실제 DB 요약·변경 요약을 사용한 기록은 [통합 HTTP 검증](integration/guide-http.md)에 있다.
이전 개인 입력은 local-data/guide-input-v3.json에 보관하고, 기존 guide-result.json도 이전 v3 결과로 보존했다.
