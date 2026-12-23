# JOB초투성이 기능별 화면과 검증 자료

[기능별 화면과 설명 359장](74-view-catalog.md) · [결과보고서 목차](71-project-report.md)

[면접 질문과 답변 방향](screens/350-guide-v5-questions.jpg) · [자기소개서와 이력서 첨삭](screens/350-guide-v5-writing.jpg) · [검증 절차](72-issue-guide.md)

기능별 검증 화면은 촬영 시점의 기록입니다. 이전 버전의 화면에는 당시 이름과 디자인이 남아 있습니다. [현재 홈과 기업 탐색](../README.md#홈에서-기업-탐색-시작하기)

[기업별 직무 연결 화면과 원문 오류 복구 5장](67-common-career-evidence.md#화면-검증) · 국민은행, 테라뷰, 큐러블, 아주스틸, LG씨엔에스

[프로젝트 홈](../README.md) · [실행 순서](quickstart.md) · [전체 검증](verification.md) · [최적화](optimization.md)

2026년 12월 21~22일의 **Vue 시연 화면**, **통합 백엔드의 Swagger·Gradle**, **이전 브랜치의 실험**을 구분했습니다. 이미지를 선택하면 원본 크기로 볼 수 있습니다. Vue 화면은 프론트 개발 서버에서 캡처했습니다. [frontend 실행 안내](../frontend/README.md)를 따라 같은 브랜치의 화면을 확인하세요.

[서버 API 연결 현황](50-api-coverage.md) · [공시 갱신과 주간 배치 제안](51-batch.md)

[일별 공시 페이지 미리 받기](54-day-prefetch.md) · [Google 가입과 기존 회원 연결](53-google.md) · [JOB초 평일 5행](52-weekdays.md) · [홈의 물결](48-home-wave.md) · [로그인 후 관심 기업 보기와 등록](49-favorites-login.md)

[홈과 기업 탐색](47-home.md)에서 최근 365일의 전체 공시 합계, JOB초, 관심 기업 필터, 모바일·다크 모드 화면을 확인할 수 있습니다.

[로그인과 마이페이지](46-account.md)에서 남은 시간, 이름과 비밀번호 수정, 삼성전자 지원 및 PDF 복원, 모바일 화면을 확인할 수 있습니다.

## A · 같은 이름의 기업을 구분하기

기업명 옆의 8자리 숫자는 DART 고유번호입니다. 아래 대원산업은 이름이 같은 여러 법인입니다. 조회 기록의 빈도가 높아서 반복 노출되는 항목이 아닙니다. 기업을 선택할 때는 이름, 고유번호와 해당 법인의 공시를 함께 확인합니다.

![대원산업 검색 결과에 표시되는 법인별 고유번호](screens/90-multiple.jpg)

[기존 첫 화면과 이어보기 비교 8장](../backend/docs/integration/company-search-cursor.md#수정-전후-swagger-비교) · [기업 개황 검증](../backend/docs/integration/test-captures/a-smoke-profile.png) · [재무 비교](../backend/docs/integration/test-captures/a-financial-company.png) · [기업 분석과 버전](../backend/docs/integration/test-captures/a-analysis-company.png)

## A · 전체 시장과 관심 기업

**JOB초(草)**의 한 칸은 한국 기준 하루입니다. 날짜는 공시 접수일을 사용합니다. 공시의 기업명을 누르면 법인 상세가 열리고, 보고서 제목을 누르면 DART 원문을 새 창으로 엽니다.

| 전체 기업 365일 | 관심 기업만 선택 |
| --- | --- |
| ![최근 365일 중 확인한 날짜의 전체 기업 공시](screens/91-year.jpg) | ![관심 기업 한 곳으로 좁힌 뒤의 접수 목록](screens/98-favorites.jpg) |

[후속 복구와 새 화면](flows.md)에서 365일 전체, 관심 기업 다중 선택, 최신·이전 보고서의 문구 변화를 확인할 수 있습니다.

이전 캡처 당시 외부 연결이 중단돼 **365일 중 확보한 224일의 80,541건**만 집계했습니다. 빈칸과 정상 응답 0건은 구분하며, 이 값은 연간 총계가 아닙니다. 관심 기업도 수집된 기간만 합산합니다. 서버의 집계 경로는 [날짜별 건수](../backend/src/main/java/com/ssafy/enterprise/company/MarketActivityController.java)와 [선택 날짜 목록](../backend/src/main/java/com/ssafy/enterprise/company/DisclosureDayController.java)으로 분리했습니다.

## A · 삼성전자 공시와 보고서 변화

2026년 12월 21일 조회 시점에 삼성전자 관련 전체 2,915건에서 지분공시 D와 거래소 지분공시 I004를 접수번호 기준으로 제외하자 **65건**이 남았습니다. 정기보고서 외에 주요사항과 거래소 공시 등도 포함합니다. 기업별 달력 API에서는 `excludeEquity=true`로 같은 기준을 요청합니다.

| 주간 달력 | 월간 막대와 11월 선택 |
| --- | --- |
| ![삼성전자 2026년 접수일별 JOB초](screens/92-jobcho.jpg) | ![삼성전자 11월 접수 공시 11건으로 필터링](screens/93-month.jpg) |

[반기보고서](https://dart.fss.or.kr/dsaf001/main.do?rcpNo=20260814003699)와 [분기보고서](https://dart.fss.or.kr/dsaf001/main.do?rcpNo=20261116001482)의 같은 절을 비교했습니다. 서버 SSD PM1763은 개발에서 양산으로 표현이 바뀌었고, 클라우드 기반 AI 에이전트 관련 스토리지 수요가 추가됐습니다. **언급 빠짐**은 해당 절에서 표현을 찾지 못했다는 뜻입니다. 이를 근거로 사업 중단을 추정하지 않습니다. 주요 변화가 세 건 미만일 때는 직전 보고서 쌍의 결과에서 부족분을 보충합니다.

![보고서별 근거 두 문장과 새로 추가된 수요 설명](screens/94-updates.jpg)

[공시 정정과 재수집](../backend/docs/integration/test-captures/a-disclosure-flow.png) · [기준본 복구](../backend/docs/integration/test-captures/a-disclosure-bootstrap.png) · [변화 추출 테스트](../backend/src/test/java/com/ssafy/enterprise/company/DisclosureUpdateTests.java)

## A · 공시 근거를 AI로 살펴보기

기업 상세에서 **정기보고서 갱신**은 기업이 최근에 제출한 유효한 정기보고서 원문을, **공시 업데이트 확인**은 선택 연도의 지분공시 제외 접수 목록을 확인합니다. 갱신 후 달력에서 정기보고서를 확인하면 비교 결과를 다시 읽습니다. 새 공시 링크와 오류는 남고, 단순 확인 메시지는 4초 후 사라집니다.

- **AI로 변화 해석**은 화면에 나온 변화가 기업과 면접 준비에 어떤 의미인지 설명합니다.
- **AI로 변화 감지**는 기본 비교에서 놓친 내용도 살펴봅니다. 비교할 정기보고서 두 건이 있으면 자동 검출 결과가 0건이어도 시도할 수 있습니다. **AI 감지 결과**에서 실제 비교한 발췌문을 확인하세요.
- **AI로 공시 분석**은 정기보고서가 없어도 투자·계약·자산양도 같은 주요 공시를 활용합니다. **사업 내용**과 **면접 준비** 중 하나를 선택하세요. 분석할 원문이 없으면 안내만 표시합니다.

[공시별 화면과 오류 복구](68-ai-disclosures.md) · [공개 결과 저장 방식](63-erd.md)에서 입력과 재사용 조건을 확인할 수 있습니다. 이 세 기능은 로그인 후 직접 요청할 때만 새 결과를 만듭니다. 개인 PDF는 다음 지원 준비 단계에서 본인이 선택합니다.

## B · 로그인과 PDF 원본

[마이페이지 → 내 문서](55-my-documents.md)에서 PDF를 추가하고 이름으로 검색할 수 있습니다. 파일명을 누르면 쪽별 미리보기가 열립니다. 다운로드, 이름 변경, 미사용 문서 삭제와 이전 지원 원본 보호를 확인했습니다.

같은 탭에서 새로고침한 뒤 서버의 회원 조회로 로그인 상태를 확인합니다. 아래는 연간 달력 전환 전의 시연 화면입니다. 기업별 자료는 본인 계정에 연결된 PDF로 검사했습니다.

| 이전 화면에서 확인한 로그인 유지 | 서버 회원·문서 검증 기록 |
| --- | --- |
| ![상단 시연회원이 유지된 이전 버전 홈](screens/86-refresh.jpg) | ![기존 회원 가입과 PDF 검증](../backend/docs/integration/test-captures/member-document.png) |

[기본 보관 경로](../backend/docs/integration/test-captures/pdf-storage-default.png) · [지정 보관 경로](../backend/docs/integration/test-captures/pdf-storage-custom.png) · [저장 경로 통합 전후](../backend/docs/integration/pdf-storage.md)

## C · 지원 건과 변경 이력

[지원 준비](56-preparation.md)에서 **참고 공시**는 기본 **3개**이며 **5개**나 **10개**로 바꿀 수 있습니다. **자세히 보기**를 열면 공시 목록을 검색해 최대 20건까지 개별 선택하고 키워드와 최근 이슈를 편집할 수 있습니다.

**보관함에서 선택**을 누르면 PDF 선택 창이 열립니다. **PDF 이름 검색**으로 파일을 찾고 최대 3개를 체크한 뒤 **선택 완료**를 누르세요. 지원 준비 화면에는 고른 문서만 보입니다. 처음 올리는 파일은 **새 PDF 추가**로 등록하세요.

상단 **내 지원 가이드**에서 기업별 지원 건을 최근 수정순으로 확인할 수 있습니다. 공고 본문과 참고 공시·PDF·가이드 수를 대조하고, **지원 수정**으로 최신 저장값을 엽니다. 기업 상세의 **내 지원 불러오기**는 해당 기업의 지원 건만 보여 줍니다.

화면 개편 전의 [LG씨엔에스 지원 두 건에 같은 포트폴리오 연결하기](43-application.md) 실습에서는 첫 지원의 공시 5건·키워드 8개·최근 이슈 4건을 복원하고, 다음 지원에는 공시 3건과 같은 문서를 연결했습니다.

[지원 건 API](../backend/docs/application-api.md)는 본인의 문서만 허용합니다. 저장한 뒤 공고만 바꾸면 공고 버전은 올라가고 문서 목록은 유지됩니다. 이전 `expectedRevision`으로 수정하면 409가 반환됩니다. 지원 건을 삭제해도 원본 PDF는 문서함에 남습니다.

![지원 목록, 생성, 상세, 삭제, 수정을 제공하는 통합 Swagger](screens/99-applications.jpg)

| 문서 소유권과 변경 이력 | 가이드 입력 최신성 검사 |
| --- | --- |
| ![소유자별 접근과 수정 이력 테스트 두 건](screens/101-application-test.jpg) | ![생성 도중 입력이 바뀌면 저장을 막는 테스트 두 건](screens/102-guide-test.jpg) |

[두 계정으로 직접 점검한 HTTP 상태 코드](verification.md#통합-당시-별도-실행한-시나리오)

## D · 지원 직무에 맞는 근거 찾기

**AI 분석**은 선택한 PDF 한 개와 지원 정보를 GMS로 전달합니다. 분석 중에는 결과 영역에 스켈레톤을 표시하고, 경과 시간과 분석 자료를 함께 보여 줍니다. 생성에 성공하면 해당 지원 건에 결과를 저장합니다.

| 분석을 기다리는 동안 | 같은 지원의 두 번째 분석 |
| --- | --- |
| [![분석 경과 시간, 공고 본문과 참고 공시가 보이는 대기 화면](screens/177-guide-skeleton.jpg)](screens/177-guide-skeleton.jpg) | [![분석 이력과 공고, 기업 이슈와 PDF 쪽별 근거가 보이는 결과 화면](screens/180-guide-history.jpg)](screens/180-guide-history.jpg) |

- **PDF 근거**　위 2차 분석에서는 모의 포트폴리오 1쪽의 인용 7개를 한곳에서 열 수 있습니다. 인용을 펼쳐 해당 쪽 전체 문장과 대조합니다.
- **자기소개서·이력서 문장 다듬기**　`writingSuggestions`가 있는 결과는 원문 인용, 추천 문장과 수정 이유를 함께 보여 줍니다. PDF 해당 쪽에서 인용이 확인되면 **문장 복사**를 제공합니다. 원문 확인은 인용한 부분에 한정되므로 지원자의 역할과 수치도 직접 검토하세요.
- **저장된 분석 보기**　[가이드 조회와 재분석](44-sol-guide.md)에서 회차별로 당시의 공고 본문을 확인합니다. 과거 결과를 읽을 때는 모델을 호출하지 않습니다.
- **다시 분석**　입력이 같은 상태에서도 크레딧 사용을 확인하면 `forceRegenerate=true`로 새 분석을 요청합니다. 성공하면 기존 결과를 남기고 회차가 추가됩니다.

### 이전 브라우저 연습 화면과 초기 API 검증

**초기 Vue 시연**에서는 직무와 공고, PDF에서 추출한 텍스트를 규칙으로 연결했습니다. 모의 포트폴리오와 모의 자기소개서를 각각 내려받아 같은 백엔드 경험을 각 문서의 다른 페이지에서 찾았습니다. 화면에 나온 180ms와 72ms는 가상 지원자의 예시입니다. 프로젝트의 [실제 성능 측정](optimization.md)과 구분합니다.

![지원 직무, 채용 공고와 PDF를 선택하는 화면](screens/95-guide.jpg)

| 포트폴리오 2쪽 | 자기소개서 1쪽 |
| --- | --- |
| ![포트폴리오의 커서 페이지네이션 경험 인용](screens/96-portfolio.jpg) | ![자기소개서에서 찾은 동일 경험](screens/97-cover-letter.jpg) |

다음 캡처는 기존 브랜치에서 `guide-api`로 생성한 결과와 저장본을 대조한 기록입니다. 현재 로그인 후 사용하는 Vue 화면은 이 서버의 지원 건별 생성·조회 API를 호출합니다.

| 기존 가이드 생성 | 저장된 결과 재조회 |
| --- | --- |
| ![기존 가이드 생성 응답](../backend/docs/integration/guide-http-create.png) | ![기존 가이드 재조회 응답](../backend/docs/integration/guide-http-read.png) |

[서버 요청과 DB 대조](../backend/docs/integration/guide-http.md) · [인용 검증](../backend/docs/integration/test-captures/guide-validation.png) · [저장 검사](../backend/docs/integration/test-captures/guide-storage.png) · [개별 테스트 214건](test-results.md)
