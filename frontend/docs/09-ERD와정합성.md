# 09. 지원 건에 다른 회원의 PDF가 연결될 수 있을까?

**현행 v0.30**　[TEAM-JJ 물리 ERD](../../backend/docs/company-data/erd-team-jj.svg)의 로컬 MySQL 실측치는 테이블 22개, 열 145개, 기본 키 22개, 외래 키 25개, UNIQUE 10개, CHECK 13개다. [011 일별 공시](../../backend/docs/company-data/erd-disclosure-days.svg)는 날짜별 집계와 목록을 함께 저장한다. [010 자동 비교 저장소](../../backend/docs/company-data/erd-disclosure-changes.svg)는 기업 ID로만 기업과 연결한다. 공시의 비교 결과는 공통으로 읽고 개인 PDF·지원서·직무는 이 테이블에 저장하지 않는다. [상세 명세와 검증](../../docs/63-erd.md)

**후속 변경**　[40번 공통 해석 저장소](40-shared-interpretation.md)에 009의 물리 ERD를 추가했다. 아래 수치와 기존 통합본은 당시 008까지를 대상으로 한 검증 기록이다. 009는 기업에 연결된 공통 해석 테이블, 복합 기본 키, 외래 키 각 하나와 CHECK 두 개를 추가한다.

**두 스키마 모두 DB에서 직접 연결하면 허용한다.** 회원 1의 지원 건에 회원 2의 문서를 연결했을 때 외래 키 검사를 켠 상태에서도 저장에 성공했다. 두 ID가 각각 존재하기 때문이다. 실제 가이드 생성 경로는 [문서 연결 조회](../../backend/src/main/java/com/ssafy/enterprise/guide/persistence/GuideDocumentLinkMapper.java)에서 두 소유자까지 대조한다. 이번 검증이 보여 주는 범위는 DB 제약이다. 실제 회원 정보가 섞였다거나 API를 통해 타인 문서를 열 수 있다는 의미는 아니다.

## 비교 기준

![지원 건과 PDF, 가이드 인용 관계의 설계·구현 비교](screens/20-erd.jpg)

위 그림은 핵심 경로만 추렸다. [확대 가능한 관계도](erd.html)와 아래 물리 ERD를 함께 보면 연결 테이블의 역할을 구분할 수 있다.

설계본은 제공받은 `FINAL_GPT.sql`, 통합본은 `feat/company-search-cursor`의 [기업 데이터 스키마](../../backend/db)와 [인증·지원·가이드 스키마](../../backend/dev/integration-auth-guide.sql)다. 두 스키마를 분리해 검증했다. [008](../../backend/db/008-company-guide-report.sql)은 저장된 공시 요약을 보완하는 UPDATE만 있어 구조 검증에서 실행하지 않았다. 개발용 DB 초기화 이력을 남기는 `team_dev_migrations`도 집계에서 제외했다.

| MySQL 8.0.37에서 조회한 항목 | 설계본 | 통합본 |
| --- | ---: | ---: |
| 테이블 | 17 | 15 |
| 기본 키 제약 | 17 | 15 |
| 외래 키 제약 | 8 | 19 |
| 기본 키 외 UNIQUE 제약 | 0 | 8 |
| CHECK 제약 | 0 | 1 |
| 부모 삭제 시 NO ACTION / CASCADE / SET NULL | 8 / 0 / 0 | 15 / 3 / 1 |

복합 기본 키는 열 수와 무관하게 제약 하나로 셌다. 통합본의 UNIQUE 8개는 회원 이메일, 기업 고유번호, 기업별 출처 키, 뉴스 원본 키, 재무 스냅샷, 기업 분석 입력·버전, 공시 비교 대상에 적용된다. 기업 분석의 버전 번호는 생성 대기 중에 NULL일 수 있다. 중복 버전 검증에는 번호가 확정된 행을 썼다.

## 물리 ERD

선 하나가 실제 외래 키 하나다. 열 이름만으로 추정한 관계는 선을 긋지 않았다. 실선은 자식의 기본 키에 부모 키가 포함된 관계, 점선은 그 외 관계다.

### 설계본

연결 테이블 4개에만 외래 키가 있다. 예를 들어 `guide.application_id`와 `guide_citation.guide_id`는 필수 입력 열이지만 부모 행의 존재를 확인하지 않는다.

```mermaid
erDiagram
    application ||--o{ application_document : application_id
    document ||--o{ application_document : document_id
    guide ||--o{ guide_document : guide_id
    document ||--o{ guide_document : document_id
    experience ||--o{ experience_evidence : experience_id
    document_chunk ||--o{ experience_evidence : chunk_id
    company_analysis ||--o{ analysis_source : analysis_id
    company_source ||--o{ analysis_source : source_id
    app_user
    auth_session
    company
    company_source_chunk
    posting_revision
    guide_citation
```

### 통합본

회원이 여러 지원 건과 문서를 갖는다. 한 지원 건에는 여러 문서를 연결할 수 있으며 한 문서도 여러 지원 건에 쓰일 수 있다. 실제 가이드 생성 API는 한 번에 PDF 한 개를 받는다. DB에서 표현 가능한 관계와 한 번의 API 요청에서 허용하는 개수는 별개다.

```mermaid
erDiagram
    users ||..o{ password_reset : user_id
    users ||..o{ documents : user_id
    users ||..o{ applications : user_id
    companies ||..o{ applications : company_id
    applications ||--o{ application_documents : application_id
    documents ||--o{ application_documents : document_id
    applications ||..o{ guides : application_id
    revoked_access_tokens
    companies ||..o{ company_sources : company_id
    company_sources |o..o{ company_sources : previous_source_id
    companies |o..o{ news_article : company_id
    companies ||--o| company_refresh_state : company_id
    companies ||--o| company_profile_state : company_id
    company_sources |o..o{ company_profile_state : dart_source_id
    company_sources |o..o{ company_profile_state : fsc_source_id
    companies ||..o{ company_financial_comparisons : company_id
    companies ||..o{ company_analysis_versions : company_id
    companies ||..o{ company_disclosure_comparisons : company_id
    company_sources ||..o{ company_disclosure_comparisons : current_source_id
    company_sources |o..o{ company_disclosure_comparisons : previous_source_id
```

설계본은 공고 버전, 경험, 원문 조각, 가이드 인용을 각각 저장한다. 통합본은 지원 건에 공고 본문을 두고 가이드의 근거와 생성 결과를 `guides.result_json`에 담는다. [응답 예시](../../backend/docs/examples/guide-api-response.json)에서 문서 ID와 페이지를 볼 수 있다. 다만 JSON 안의 문서 ID에 외래 키가 걸려 있지 않아 문서를 지울 때 과거 가이드의 인용이 남는지 따로 검사해야 한다.

## 실제로 어떤 입력이 저장됐나

임시 MySQL의 빈 스키마 두 개에서 `foreign_key_checks=1`, `unique_checks=1`을 확인했다. 회원·기업·지원 건·문서를 각각 두 개씩 등록하고 본인 문서 연결, 공시, 분석, 가이드를 한 건씩 저장했다. 각 시험은 같은 상태에서 시작하고 종료 시 롤백했다. 비교한 28개 조건 중 설계본은 27개, 통합본은 24개에 해당했다. 오류 번호는 MySQL 응답이다.

| 시험 조건 | 설계본 | 통합본 |
| --- | --- | --- |
| 두 번째 회원이 자기 문서를 처음 연결 | 허용 | 허용 |
| 동일한 지원 건과 문서를 다시 연결 | 1062 | 1062 |
| 기존 지원 건에 다른 회원 문서 연결 | 허용 | 허용 |
| 연결할 지원 건 또는 문서가 없음, 각각 시험 | 1452 | 1452 |
| 없는 회원 또는 기업으로 지원 건 생성, 각각 시험 | 허용 | 1452 |
| 없는 회원의 문서, 없는 기업의 출처 생성 | 허용 | 1452 |
| 없는 지원 건에 가이드 저장 | 허용 | 1452 |
| 없는 가이드 ID로 인용 행 등록 | 허용 | 별도 테이블 없음 |
| 없는 가이드 ID로 가이드와 문서 연결 | 1452 | 별도 테이블 없음 |
| 같은 기업의 동일 공시 키를 같은 제공처·유형으로 재등록 | 허용 | 1062 |
| 다른 기업에서 같은 공시 키 사용 | 허용 | 허용 |
| 다른 ID로 같은 이메일 또는 같은 8자리 기업 코드 저장 | 허용 | 1062 |
| 기업 분석의 버전만 중복, 입력만 중복, 각각 시험 | 허용 | 1062 |
| 기업 분석의 입력과 버전 모두 변경 | 허용 | 허용 |
| 동일 지원 건에서 개인 가이드 버전만 중복 | 허용 | 버전 열 없음 |
| 같은 지원 건에서 가이드 ID만 바꿔 같은 결과 JSON 저장 | 허용¹ | 허용¹ |
| 지원 기록이 있는 회원 또는 기업 삭제 | 허용 | 1451 |
| 문서가 연결된 지원 건 삭제, 연결된 문서 삭제 | 1451 | 1451 |
| 자식이 없는 가이드 삭제 | 허용 | 허용 |
| 기업 2의 분석에 기업 1의 출처 연결 | 허용 | 연결 테이블 없음 |
| 기업 2의 공시 비교에 기업 1의 현재 출처 연결 | 비교 테이블 없음 | 허용 |

¹ 설계본은 같은 입력 해시를 유지하고 버전을 올렸다. 통합본은 개인 가이드의 입력 해시·버전 열이 없어 서로 다른 ID로 같은 지원 건과 결과를 저장할 수 있는지만 확인했다. 실제 AI를 두 번 호출한 실험은 수행하지 않았다.

**1062**는 중복 키, **1452**는 부모가 없는 자식 입력, **1451**은 자식이 참조하는 부모 삭제가 거절됐다는 뜻이다. 회원 삭제 시험은 DB에서 직접 삭제한 결과다. 현재 [회원 탈퇴 API](../../backend/src/main/java/com/ssafy/enterprise/auth/AuthController.java)는 계정을 비활성화한다.

## 다시 점검하는 방법

1. MySQL에서 확인할 스키마를 선택한다. `app_user`가 있는 설계본은 [design.sql](sql/design.sql), `users`가 있는 통합본은 [actual.sql](sql/actual.sql)을 연다.
2. 읽기 권한만 있는 계정으로 두 SELECT를 실행한다. 첫 결과는 현재 계정이 볼 수 있는 제약 수다. 둘째 결과는 항목별 이상 건수이며 이름이 `_groups`로 끝나면 중복된 키 조합 수다. 사용자 이름이나 문서 원문은 출력하지 않는다.
3. 정상 표본에서는 설계본 13개, 통합본 11개 점검 항목 모두 0이었다. 별도 시험에서 회원 1의 지원 건과 회원 2의 문서를 한 번 연결하면 양쪽 모두 `link_wrong_owner`만 1이 됐다. 진단 파일 자체는 데이터를 변경하지 않는다. 0건은 현재 검사 범위의 관찰값이며 이후의 잘못된 입력까지 막는다는 뜻이 아니다.

## 다음 구현에서 먼저 확인할 일

1. **C의 문서 연결 시점**에 로그인 회원이 지원 건과 문서를 모두 소유하는지 같은 트랜잭션에서 확인한다. DB 강제까지 필요하다면 연결 테이블에 소유자 ID를 두고 양쪽 부모에 복합 외래 키를 연결하는 방안을 검토한다.
2. **A의 공시 비교 시점**에 현재·이전 자료가 모두 같은 기업인지 대조한다. 기존 외래 키는 출처 ID의 존재만 확인한다.
3. **D의 재시도 처리**는 지원 건별 입력 버전과 해시의 범위를 합의한 뒤 설계한다. 공고·문서·기업 자료와 모델·프롬프트 버전 중 하나가 달라질 때 새 결과를 만들어야 하는지 먼저 정한다. 이 작업에서는 제약이나 기존 데이터를 수정하지 않았다.

## 면접에서 설명할 세 가지

**Q1. 복합 기본 키가 있는데 왜 타인 문서가 연결됐나요?**

기본 키는 같은 조합이 두 번 저장되는 것을 막습니다. 실제로 동일 조합은 1062가 났지만 타인의 문서 ID로 바꾸자 두 외래 키를 모두 통과했습니다. 그래서 연결할 때와 가이드를 만들 때 양쪽 소유자를 대조해야 합니다.

**Q2. 기업 분석과 개인 가이드의 중복 처리 방식은 어떻게 다른가요?**

기업 분석은 한 기업 안에서 입력 해시와 확정된 버전 번호를 각각 고유하게 관리합니다. 두 조건을 따로 중복시켜 둘 다 1062를 확인했습니다. 개인 가이드는 서로 다른 ID로 같은 결과를 저장할 수 있어 같은 요청의 재시도를 판단할 기준이 더 필요합니다.

**Q3. 외래 키가 늘면 삭제 정책도 해결되나요?**

연결된 문서를 지우려 하자 두 모델 모두 1451이 발생했습니다. 먼저 연결을 어떻게 해제할지, 과거 결과 JSON의 인용과 원본 PDF는 언제 정리할지 정해야 합니다. DB 행 삭제와 파일 삭제가 따로 실패하는 경우까지 검증해야 합니다.
