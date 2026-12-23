# 기업명 영문 약칭 검색 (F02)

2026-12-23 · 기존 기업 검색 API 개선

## 원인

기존에는 `LOCATE(keyword, companies.name)`만 사용해 DART에 저장된 이름이 '삼성에스디에스'이면 '삼성SDS'로 검색할 수 없었다.

## 변경

- 원래 검색어를 유지하고 대소문자 및 공백을 정규화한 검색어를 추가한다.
- A~Z의 영문 약칭을 한글 발음으로 변환한 후보도 함께 조회한다. 예: SDS → 에스디에스.
- 짧은 영문자 연속 구간(4~8자)은 일부만 변환한 후보도 생성한다. 예: LGCNS → LG씨엔에스, 엘지CNS, 엘지씨엔에스. 한글 발음 후보는 최대 13개로 제한한다.
- SQL에서 한 행에 OR 조건을 적용하므로 동일 기업이 여러 조건에 일치해도 중복 반환하지 않는다.
- 공식 기업명, companyId, corpCode와 기존 공시 연결은 변경하지 않는다. 별칭 테이블, 추가 적재, DB 마이그레이션은 필요 없다.
- 8자리 DART 고유번호 일치, 지역 및 자료 유형 필터, 이름·ID 정렬을 유지한다.

DB의 회사명은 일반 공백을 제거하고 소문자로 비교한다. 검색어는 Unicode 공백도 제거한다. 알파벳 발음 변환은 규칙 기반이므로 현대차→현대자동차 같은 의미상의 약칭, 모든 영문 정식 명칭·발음 변형 및 일부 복잡한 혼합 표기까지 보장하지 않는다. 이름의 부분 일치 특성상 결과에 동명·유사 기업이 함께 나올 수 있다.

## 프론트 연동

기존 요청 및 응답 계약은 동일하다.

```text
GET /api/v1/companies?keyword=삼성SDS&page=0&size=20
GET /api/v1/companies/scroll?keyword=삼성SDS&size=20
```

커서의 서명 범위를 v2로 변경했다. 이전 서버에서 발급된 커서를 사용하면 기존 규칙대로 400을 반환하므로 커서 없이 다시 조회한다. 같은 검색어, 필터, 페이지 크기를 전달하는 기존 규칙은 동일하다.

이 개선은 기존 LOCATE 부분 일치에 함수 기반 검색 조건을 추가하므로 기존 성능 측정값을 그대로 보장하지 않는다. 대량 조회에서 비용은 추가 측정 대상이다.

## 확인 방법

서버를 재시작한 후 Swagger에서 삼성SDS, 삼성sds, 삼성 SDS, LG CNS, LGCNS, SK하이닉스, CJ제일제당을 조회한다. 결과의 기존 companyId와 이름을 확인한다.

```powershell
.\gradlew.bat test --tests "*CompanySearchKeywordTests" --tests "*CompanySearchMapperTests" --tests "*CompanySearchScrollTests"
```

### 검증 결과

- Java 컴파일, bootJar 성공. JUnit 실행은 오프라인 테스트 의존성 미확보(spring-boot-starter-webmvc-test 4.2.0)로 미완료.
- 실제 로컬 career_dev에 생산 MyBatis 매퍼로 읽기 전용 스모크 실행: 삼성SDS, 삼성sds, 삼성 SDS, 삼성 에스디에스 각각 삼성에스디에스 1건. 결과 수·일반 검색과 커서 결과 일치, DART 번호 정확 일치 확인.
- LG CNS와 LGCNS 각각 LG씨엔에스 1건, CJ제일제당 1건, SK하이닉스 3건(본사 및 유사 이름 2곳) 반환 확인.
- 별도 HTTP 서버 및 프런트 화면 검증은 서버 재시작 후 진행한다.
