# D 담당 · 기업 이슈와 PDF 경험을 연결하는 지원 가이드

**2026-12-23 · 모델 출력 v5 · 입력과 화면 응답 v4**

면접 질문은 공시에 나온 상황에서 지원자가 어떤 판단을 내릴지 묻는다. 자기소개서와 이력서에서는 그 판단을 설명하려면 어떤 경험을 앞에 쓰고 어떤 기록을 더 확인해야 하는지 안내한다. [기능 명세와 검증 기록](../../docs/72-issue-guide.md)과 [HTTP API 명세](api-spec.md)를 함께 참고한다.

## 버전과 호출 경로

| 구분 | 현재 계약 |
|---|---|
| 모델 입력 | `guide-input-v4` · PDF 1건, 직무, 기업 자료, 채용공고, 선택한 관심사 |
| 모델 출력 | `guide-result-v5` · 새 결과에만 엄격한 스키마와 참조 검사를 적용한다. |
| 화면 응답 | `guide-response-v4` · 기업 이슈의 인용 구절과 질문·첨삭 필드를 추가했다. 과거 회차에는 새 필드가 없을 수 있다. |
| 프롬프트 | `generation.promptVersion`에 선택 공시 사용 시 `guide-prompt-v5-disclosures`, 그 외 관심사 사용 시 `guide-prompt-v5-interests`, 둘 다 없으면 `guide-prompt-v5-role`을 기록한다. |

- **저장한 지원으로 생성**　`POST /api/v1/applications/{id}/guides/from-saved`에 `expectedRevision`을 보낸다. 연결 문서가 여러 건이면 분석할 `documentId`도 보낸다. 서버가 소유권, 지원 버전과 문서 연결을 확인하고 직무·공고·공시 자료를 준비한다.
- **직접 생성**　`POST /api/v1/applications/{application_id}/guides`는 [요청 본문](examples/guide-api-request.json)의 직무와 기업 요약, 공고를 사용한다. 경로와 본문의 지원 ID가 일치해야 한다. 저장한 지원의 선택 공시를 재확인하는 절차는 `from-saved`에만 있다.
- **저장본 조회**　`GET /api/v1/guides/{guide_id}`는 본인의 `guides.result_json`을 읽는다. `GuideQueryService`는 과거 회차를 새 모델 출력 형식으로 다시 검사하지 않는다. 원본 PDF를 읽거나 GMS를 호출하지 않는다.

[기본 로컬 입력](examples/guide-local-input.json) · [MIS 예시 입력](examples/guide-demo-input.json) · [모델 요청 예시](examples/guide-model-input.json) · [v5 모델 출력 예시](examples/guide-model-output.json) · [과거 회차의 화면 응답 예시](examples/guide-response.json)

## 기업 자료와 사용자 관심사

모델의 `company_report`에는 `summary`와 `change_summary` 두 텍스트만 들어간다. 가이드를 만들 때 모델이 보고서 전체를 다시 비교하지 않는다.

| 저장 지원의 상태 | `summary` · `C1_SUMMARY` | `change_summary` · `C1_CHANGE_SUMMARY` |
|---|---|---|
| 선택 공시가 있음 | 해당 기업의 OpenDART 목록과 일치한 접수 정보와 정기보고서 주제 발췌 최대 5건 | 비교하는 두 보고서가 모두 선택·확인된 경우에만 이전·현재 발췌를 포함한 변화 최대 5건 |
| 선택 공시가 없음 | `company_sources`의 `DART_REPORT` 요약 | 같은 자료의 변경 요약 |

`GuideDisclosureEvidence`는 접수번호로 공시를 확인한다. 각 인용은 최대 350자까지 가져오고 길면 말줄임표를 붙인다. 확인한 목록은 `verifiedDisclosures`로, 확인하지 못한 건수는 `unverifiedDisclosureCount`로 돌려준다. 선택한 공시를 모두 확인하지 못해도 다른 보고서의 요약으로 대체하지 않는다.

`applicant_interests`의 공시 제목, 키워드와 최근 이슈는 연습 주제의 우선순위를 정할 때만 쓴다. 사용자가 적은 메모로 회사의 사업 성과나 채용 요건을 증명할 수 없다.

- 한쪽 텍스트만 있으면 그 근거 ID만 허용한다. 변경 요약이 없다는 이유로 변화가 없다고 단정하지 않는다.
- 둘 다 비어 있으면 `company_report=null`, `companyDataStatus=NO_DATA`가 된다.
- 접수 목록만 있어도 입력 텍스트가 있으므로 `companyDataStatus=AVAILABLE`일 수 있다. 제목만 있거나 PDF 경험과 연결할 근거가 없으면 `companyIssues=[]`, 질문과 첨삭의 `companyIssueRef=""`, `warnings`에 사유를 남긴다. 화면은 직무 중심 연습으로 구분한다.

## PDF와 채용공고

직접 생성 요청은 `user_document.document_id`와 `file_ref=F1`을 받는다. 서버는 지원 건에 연결된 본인 문서의 경로와 파일명을 조회하며 저장 루트 밖의 파일은 허용하지 않는다. 로컬 CLI 입력은 `file_name`과 `local_file_path`를 사용한다.

서버가 파일의 실제 전체 페이지 수를 읽어 `user_document.page_count`에 넣는다. 손상되거나 암호화된 파일, 빈 문서, 전체 범위를 벗어난 페이지는 모델 호출 전에 거부한다. 직접 입력한 `page`는 1부터 시작하고 비어 있으면 전체 문서가 대상이다. 특정 페이지를 지정해도 원본 전체를 첨부하고 `target_page`로 분석 범위를 제한한다.

Spring AI의 `UserMessage`에 PDF를 첨부해 Responses API의 `input_file`로 보낸다. 예시의 `<ACTUAL_PDF_BASE64>`는 실제 파일로 교체하는 자리다. `input_text`에 로컬 경로나 소유자 ID는 넣지 않는다. 원본 PDF 자체에는 개인정보가 포함될 수 있다.

공고 본문이 있으면 `recommendationBasis=POSTING`이며 추천 경험이 공고 근거 `P1`을 참조한다. 비어 있으면 `ROLE_ONLY`이고 공고 참조는 빈 배열이다. URL만 입력하면 `ERR_POSTING_TEXT_REQUIRED`를 반환한다. 공고 유무와 기업 이슈 유무는 독립적이다.

## v5 출력과 근거 검증

[시스템 프롬프트](../src/main/resources/prompts/guide-system.txt)는 직무와 관련된 이슈와 경험에 집중하고, 공시에 나온 사실과 가상의 연습 조건을 분리하도록 요구한다. [생성 서비스](../src/main/java/com/ssafy/enterprise/guide/ai/GuideGenerationService.java)가 선택 공시와 관심사에 맞춰 추가 지시를 붙인다.

| 항목 | 생성 규칙과 서버 검사 |
|---|---|
| `companyIssues[]` | 최대 3개. `summary`에 회사 자료의 내용, `roleRelevance`에 직무 관점을 적는다. `sourcePhrase`는 `companyCitationIds`가 가리키는 본문에서 가져온 연속 구절이다. |
| `recommendedExperiences[]` | 1~3개. `companyIssueIds`, `postingCitationIds`, `documentCitationIds`로 기업 이슈·공고·PDF 근거를 연결한다. PDF 인용은 필수다. |
| `interviewQuestions[]` | 서로 다른 판단을 묻는 질문 1~3개를 요청한다. 서버는 개수 범위를 검사하고 앞뒤 공백을 제외한 동일 질문을 거부한다. `question`, 의도 `intent`, 답변 방향 `answerGuide`(최대 400자)를 제공한다. `answerCitationIds`는 연결 경험의 PDF 인용을 가리킨다. |
| `writingSuggestions[]` | 자기소개서 `COVER_LETTER`는 판단의 맥락, 이력서 `RESUME`은 구현 범위와 검증 기록에 집중한다. 강조할 점 `focus`(90자), 추천 문장 `suggestion`(500자), 수정 이유 `reason`(350자), 보완할 점 `nextStep`(300자)이 각각의 최대 길이다. 같은 경험과 문서 종류의 조합은 한 번만 허용한다. |
| `documentEvidence[]` | 최대 20개. 고유 ID, `fileRef`, 물리 페이지 `page`, 인용문 `quote`를 확인하고 응답에서는 각 항목의 `evidence`에 연결한다. |
| `warnings[]` | 기업 이슈가 없으면 비어 있지 않은 안내가 필요하다. 근거 부족이나 가상 사례의 한계도 알린다. |

**기업 이슈가 있을 때**　각 질문과 첨삭의 `experienceRef`가 가리키는 경험에 `companyIssueRef`가 연결돼 있어야 한다. 해당 이슈의 `sourcePhrase`가 질문의 `question`과 첨삭의 `reason`에 각각 그대로 들어가야 한다. 구절은 문자 3개 이상을 포함한 80자 이내 한 줄이다. 선택 공시는 `[보고서 발췌]` 본문이나 이전·현재 발췌에서 찾는다. 접수 정보와 인용 없음 표시는 근거에서 제외한다. 일반 텍스트로 저장한 요약은 해당 텍스트에서 대조한다.

기업 근거의 `sourceField`는 `summary` 또는 `change_summary`다. 선택 공시의 근거에는 `source=OpenDART`, 일반 요약에는 `sourceTable=company_sources`를 붙인다. `quote`에는 해당 입력 텍스트가 들어간다. `INPUT_MATCHED`는 입력과 대조한 상태다. 이 검사만으로 질문의 적절성, 해석의 타당성, 상위 보고서 비교의 정확성을 보장할 수 없다.

**문장 제안의 PDF 검사**　`documentCitationId`는 같은 경험에서 사용한 PDF 근거 한 건이어야 한다. 서버는 PDFBox로 해당 페이지의 텍스트를 추출하고 정규화한 인용과 수치를 대조한다. 기업 구절에 포함된 수치는 피드백에서만 예외로 허용한다. 지원서로 복사할 문장에 기업의 수치를 개인 성과로 추가할 수 없다. 가상 문서에는 `[가상 사례]`를 표시하고 일인칭 표현과 수치도 제한한다.

검사를 통과한 제안의 근거에는 `PDF_TEXT_MATCHED`, 그 밖의 문서 근거에는 `MODEL_REPORTED`를 표시한다. OCR은 하지 않는다. 확인에 실패하면 해당 문장 제안을 제외하고 경고를 추가한다. 인용 대조가 추천 문장 전체의 사실 검증을 의미하지는 않는다.

## 오류, 저장과 재사용

- `GuideAiResultParser`는 중복 키, 필드 추가·누락, null, 타입 불일치, JSON 뒤의 추가 데이터를 거부한다. 미완료 응답과 구조·참조 검증 실패는 `ERR_AI_INVALID_RESULT`, PDF에서 활용할 경험을 찾지 못한 경우는 `ERR_DOCUMENT_UNREADABLE`로 처리한다. 실패한 결과는 성공 가이드로 저장하지 않는다.
- `guide-api`와 `gms-guide-demo`의 Responses API 대기 한도는 기본 120초다. `GUIDE_RESPONSE_TIMEOUT`으로 조정한다. 일반 GMS 기본 설정은 20초, 자동 재시도는 0회다. 모델 요청 예외는 `ERR_AI_UNAVAILABLE`로 처리한다.
- `generation`에는 모델, 프롬프트 버전, 응답 ID, PDF SHA-256과 페이지 수, 소요 시간과 토큰 사용량을 기록한다. `from-saved`는 지원 버전, 선택 문서, 입력 스냅샷과 `inputFingerprint`를 검사한다. 해시에는 실제 PDF, 기업 자료, 관심사, 공고, 모델, 출력 한도, 프롬프트 버전과 지시문 등이 반영된다.
- 일치하는 결과가 있으면 `generation.reused=true`로 돌려준다. 같은 서버에서 같은 입력의 동시 생성 요청은 한 번으로 합친다. `forceRegenerate=true`로 다시 분석하면 이전 회차를 유지하고 성공 결과를 추가한다. 모델을 기다리는 동안 DB 잠금을 유지하지 않으며 저장 직전에 소유권과 입력 상태를 다시 확인한다.
- 로컬 검증 시 `gms-guide-demo`는 파일, `gms-guide-save`는 MyBatis로 DB에 저장한다. 로컬 PDF·입력·결과는 Git에 올리지 않는다. 이전 DB 요약 사용 기록은 [통합 HTTP 검증](integration/guide-http.md)에 남겨 두었다.
