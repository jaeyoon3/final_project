# 70. Spring Batch 공시 수집과 장애 복구

2026년 12월 23일 · TEAM-JJ · v0.33 · 제출 F03

[수집 일정과 원칙](51-batch.md) · [실행 이력과 기업 대기열 ERD](../backend/docs/company-data/erd-disclosure-batch.svg) · [노션 작업 기록](https://app.notion.com/p/43f52061d3b6818f96c3ed670fa6448f) · [발표 대본](69-presentation.md) · [전체 명세](../PROJECT_SPEC.md)

정기 수집은 **기본 비활성**이다. 실행을 맡은 서버에서만 켠다. 매일 마감한 날짜의 공시 목록을 저장하고, 일요일에는 새 정기보고서나 본문 정정이 있는 기업의 공개 자료를 비교한다. 개인 PDF와 GMS는 사용하지 않는다. 당일 조회와 수동 확인 API는 기존대로 동작한다.

## 실행 순서

1. JDK 21, MySQL과 [백엔드 실행 환경](quickstart.md)을 준비한다. `teamStart`는 전용 개발 DB에서 새 번호의 SQL을 자동 적용한다. 공시를 직접 관리하는 DB는 001~013 설치 여부를 확인하고 [014 Spring Batch 메타데이터](../backend/db/014-disclosure-batch.sql), [015 기업 대기열](../backend/db/015-disclosure-company-queue.sql) 순으로 미적용 파일만 한 번씩 적용한다. 이전 SQL을 다시 실행하거나 기존 공시를 초기화할 필요가 없다.
2. 백엔드 프로세스에 DB 접속 정보와 `OPENDART_API_KEY`를 전달한다. `bootRun`에서 `.env`를 직접 읽는 항목은 Google 클라이언트 ID뿐이다. 기존 개발 런처로 환경 변수를 전달하거나, Java 프로퍼티 형식으로 작성한 로컬 파일을 Spring 설정에 명시적으로 연결한다. 키는 명령 인자나 실행 이력에 넣지 않는다.
3. `backend` 디렉터리에서 평소 서버 프로필과 옵션을 유지한 채 `--disclosure.batch.enabled=true`를 추가한다. 아래는 기존 환경 변수가 준비된 PowerShell 예시다. 셸의 환경 변수로 설정할 때는 `DISCLOSURE_BATCH_ENABLED=true`를 사용한다.

```powershell
.\gradlew.bat bootRun --args="--spring.profiles.active=team-dev,guide-api --disclosure.batch.enabled=true"
```

기존 [초기 적재](66-disclosure-archive.md)의 `disclosure.backfill.enabled=true`와 함께 켜면 충돌을 알려 시작을 중단한다. 초기 적재를 마치면 해당 옵션을 끈다. 수집을 비활성화하려면 정기 수집 옵션을 제거하고 백엔드를 다시 시작한다. 별도 운영체제 예약 작업을 설치하지 않는다.

| 설정 | 기본값 | 적용 범위 |
| --- | ---: | --- |
| `disclosure.batch.days` | 30 | 기동 및 일요일 복구 때 확인할 과거 날짜 수, 9~366일 |
| `disclosure.batch.requests` | 500 | 목록 작업 1회에 쓰는 외부 요청 수. 분류와 다음 페이지도 포함 |
| `disclosure.batch.companies` | 100 | 한 번의 기업 작업에서 시도할 기업·접수 연도 조합 수 |

목록 상한은 키의 일일 총량을 뜻하지 않는다. 사용자 조회와 기업 원문 요청은 별도로 발생한다. 여러 서버가 같은 DB를 쓰면 한 서버만 수집 담당으로 지정한다. MySQL 이름 잠금이 유지되는 동안 연결 한 개를 사용하므로 별도 조회와 저장에 쓸 연결 여유가 있어야 한다.

## 작업이 겹치거나 중단되면

[스케줄러](../backend/src/main/java/com/ssafy/enterprise/company/DisclosureBatchScheduler.java)가 한국 시간에 작업을 제출한다. [작업 구성](../backend/src/main/java/com/ssafy/enterprise/company/DisclosureBatchConfiguration.java)은 Spring Batch Core 6.1의 JDBC 실행 저장소와 동기 실행기를 쓴다. 전용 작업 스레드에서 순서대로 처리하므로 HTTP 요청 스레드는 수집을 기다리지 않는다. 외부 요청 동안 목록 테이블의 행을 잠그지 않는다.

- 매일 01시 전날을 처리한다. 이미 저장된 날짜라도 기업 비교 대상 등록은 확인한다. 0건도 완료 기록이 있는 날짜다.
- 일요일 02시 직전 토요일까지 9일을 다시 본다. 토요일은 일요일 자정 이후, 나머지는 일요일 02시 이후에 이미 확인했다면 생략한다.
- 일요일 02시 30분·02시 50분·03시 10분·03시 30분·03시 50분·04시 10분에 법인 고유번호를 6으로 나눈 나머지 0~5 순으로 비교한다. 한 구간은 20분이다. 이미 시작한 요청은 구간 종료 뒤에 끝날 수 있다.
- 일요일 04시 30분부터 05시까지 복구 작업이 최근 누락 날짜와 처리할 기업을 확인한다. 일별 수집은 1시간, 주간 재대조와 기동 복구는 각각 30분 범위에서 새 항목을 시작한다.
- 서버 기동 시 전날부터 역순으로 빠진 날짜를 확인한다. 최초 활성화에서는 비교할 기업을 등록하고, 이후 기동부터 지난 일요일까지 처리했어야 할 기업을 복구한다. 일요일 05시 전 기동이면 전주까지의 기업을 대상으로 한다. PC가 꺼져 있거나 절전 중이면 예약 시각에 실행되지 않는다. 설정된 기간보다 긴 공백은 초기 적재로 복구한다.

[일별 처리](../backend/src/main/java/com/ssafy/enterprise/company/DisclosureBatchWork.java)는 011의 완료 날짜를 기준으로 재개한다. 한 날짜의 일부 페이지만 성공한 경우 처음부터 그 날짜를 다시 검증한다. 기존 성공본은 유지한다. 중간에 원본 오류가 있어도 다른 날짜를 확인한 뒤 해당 단계는 실패로 남긴다. 날짜 복구 단계가 실패하면 뒤의 기업 복구 단계는 다음 실행으로 넘어간다.

[기업 비교](../backend/src/main/java/com/ssafy/enterprise/company/DisclosureCompanyWork.java)는 접수번호로 중복을 막고, 단순 첨부 정정을 제외한 정기보고서를 기업·접수 연도별로 묶는다. 지원 이력이 있거나 운영 대상으로 지정한 기업부터 비교한다. 해당 연도의 모든 날짜가 011에 있으면 DB를 읽고, 부족하면 OpenDART 정기공시를 확인한다. 저장한 010 결과를 재사용하고 비교 자료가 한 건이면 자료 부족 상태로 구분한다. 실패하면 재시도 대상으로 남긴다. 처리 중 서버가 꺼지면 5분의 선점 시간이 지난 뒤 해당 기업을 다시 고를 수 있다.

## 확인 쿼리

```sql
SELECT i.JOB_NAME, e.JOB_EXECUTION_ID, e.STATUS, e.START_TIME, e.END_TIME,
       s.STEP_NAME, s.STATUS AS step_status, s.READ_COUNT, s.WRITE_COUNT, s.EXIT_MESSAGE
FROM BATCH_JOB_INSTANCE i
JOIN BATCH_JOB_EXECUTION e ON e.JOB_INSTANCE_ID = i.JOB_INSTANCE_ID
LEFT JOIN BATCH_STEP_EXECUTION s ON s.JOB_EXECUTION_ID = e.JOB_EXECUTION_ID
ORDER BY e.JOB_EXECUTION_ID DESC, s.STEP_EXECUTION_ID DESC
LIMIT 20;

SELECT state, COUNT(*) AS receipts, MIN(receipt_date) AS oldest
FROM disclosure_company_queue GROUP BY state;

SELECT receipt_date, filing_count, checked_at
FROM disclosure_days ORDER BY receipt_date DESC LIMIT 10;
```

목록 단계의 읽기·쓰기 값은 확인한 날짜와 저장한 날짜의 수다. 공시 개수는 `filing_count`로 확인한다. 기업 단계의 쓰기 값은 처리한 기업·접수 연도 조합 수다. 작업이 완료되어도 실행 상한 때문에 대기 중인 기업이 남을 수 있다.

## 트러블슈팅과 재현 결과

| 상황 | 확인한 동작 |
| --- | --- |
| 첫 조회 실패 후 재시도 | 실패를 0건으로 저장하지 않았다. 같은 작업 인스턴스에서 두 번째 시도가 성공했다. 세 번째 실행을 생략해 이력 2건과 날짜 1건이 남았다. |
| 중복 실행과 강제 종료 | 다른 연결이 이름 잠금을 보유하면 시작하지 않았다. 강제 종료를 모사한 STARTED 작업과 단계는 기동 시 FAILED로 정리했다. |
| 일요일 재대조와 누락 | 완료한 토요일을 제외한 8일을 확인했다. 집계 1일을 제거한 격리 DB에서 복구가 1일만 새로 조회했다. |
| 한도와 지연 접수 | 020 응답 시 해당 실행의 추가 호출을 중단했다. 아직 원격에 보이지 않는 접수와 원문·저장 실패는 재시도 대상으로 남겼다. |
| 팀 서버 재실행 | 별도 MySQL에 첫 설치 후 같은 DB로 재기동했다. 비활성일 때 실행 이력 0건, 활성일 때 기동 복구 완료 1건이었다. 완료 처리한 모의 30일을 읽고 추가 저장은 0일이었다. 두 번 모두 HTTP 기업 검색, 상세, XML 원문, Swagger UI가 응답했다. |

2026년 12월 23일 JDK 21과 격리 MySQL 8.0.37에서 백엔드 414건, Vue 317건이 모두 통과했다. 팀 개발 DB의 마이그레이션 기록표를 제외한 테이블은 34개, 외래 키는 33개였다. 신규 13건은 [일정과 설정 4건](../backend/src/test/java/com/ssafy/enterprise/company/DisclosureBatchScheduleTests.java), [작업 이력과 복구 2건](../backend/src/test/java/com/ssafy/enterprise/company/DisclosureBatchMySqlTests.java), [기업 단위 4건](../backend/src/test/java/com/ssafy/enterprise/company/DisclosureCompanyWorkTests.java), [기업 DB 3건](../backend/src/test/java/com/ssafy/enterprise/company/DisclosureCompanyWorkMySqlTests.java)이다. MySQL 시험은 빈 전용 `career_disclosure_test`에서만 실행한다. 운영 DB를 테스트 URL로 지정하지 않는다.

실제 예약 시각을 기다리지 않고 시계를 고정해 날짜, 순서와 복구 경계를 검증했다. 실제 OpenDART·GMS를 호출하지 않았다. [기존 1,086일 505,187건](66-disclosure-archive.md)은 초기 적재 당시 실측이다. 배포 후에는 실행 시간, 공급처 잔여 요청량, 기업별 대기 건수와 온라인 조회 지연을 함께 확인한다.
