# 23. A·B·C·D 백엔드 통합과 지원 기록 오류 수정

## 통합한 범위

공통 기준 a66f5df 이후 팀 QuickStart의 별도 커밋 3개가 백엔드 16개 파일을 변경했다. C 지원 건과 저장 입력 기반 생성, DB 이력을 기업 검색·공시·인증 변경과 통합했다. 팀 실행기의 마이그레이션 목록에서 Google 연결과 C 지원 건 이력이 충돌해 두 SQL을 모두 유지했다. 빈 DB와 같은 DB 재기동에서 마이그레이션 12개와 연습 기업·XML 각 1개를 확인했다.

[통합 커밋 8e9d7b9](https://github.com/jaeyoon3/final_project/commit/8e9d7b9ca40378d4029f18fd45b6a8cea1d19917)은 backend만 포함한다. [README와 증빙 3f39278](https://github.com/jaeyoon3/final_project/commit/3f392785beaa80f2db044193081dd3f53b6dc333), [프로젝트 명세 036d0a8](https://github.com/jaeyoon3/final_project/commit/036d0a8b547061549c2e9921e30354539206c4a5)은 문서 변경이다. 원격 두 기능 브랜치는 유지했다. 프론트 코드는 로컬 ac440a6에 있다.

![통합 Swagger의 지원 건과 지원 기록 API](screens/99-applications.jpg)

## 문서가 바뀌지 않았는데 변경으로 표시되는 문제

가이드 저장 직후와 공고만 수정한 경우에 DOCUMENTS_CHANGED가 잘못 보였다. JSON을 읽으면서 문서 ID의 정수 표현이 달라진 것이 원인이었다. ID 숫자 값으로 비교하고, 타인 문서 차단과 공고만 변경한 흐름을 검사했다.

![소유권과 입력 수정 이력을 확인하는 C 회귀 테스트](screens/101-application-test.jpg)

가이드 생성 중 지원 입력이 바뀌면 저장 직전 재검사에서 오래된 결과를 거부한다. 호출에 사용한 입력과 실제 저장되는 버전이 일치해야 한다.

![가이드 생성과 저장 사이의 입력 변경 테스트](screens/102-guide-test.jpg)

## 검증 결과

통합 직후 실제 MySQL에서 회원 두 명과 모의 PDF 두 개를 사용했다. 본인 생성은 201, 타인 접근은 404, 오래된 버전 수정은 409였다. 같은 공고를 다시 지워도 revision=2가 유지됐다. 지원 건 삭제 204 이후 PDF 두 개는 남았다.

최종 백엔드에서 JDK 21과 격리 MySQL 8.0.37로 214건을 한 번에 실행했다. 단위 126건, 통합 88건이며 실패·오류·건너뜀이 모두 0건이었다. 모델은 모의 응답을 사용했다. 테스트 종료 후 Windows의 긴 경로 때문에 남은 임시 빌드 폴더는 대상 확인 후 정리했다. 프론트 62건과 일반·정적 빌드 두 종류도 통과했다.

![최종 Gradle 보고서 214건 통과](screens/100-gradle.jpg)

[클래스별 214건](https://github.com/jaeyoon3/final_project/blob/master/docs/test-results.md) · [최적화와 원자료](https://github.com/jaeyoon3/final_project/blob/master/docs/optimization.md) · [프로젝트 명세](https://github.com/jaeyoon3/final_project/blob/master/PROJECT_SPEC.md)

다음 작업은 Vue 입력을 C의 지원 건에 저장하고 서버에서 생성한 결과를 다시 여는 것이다. 같은 입력으로 생성 요청을 반복할 때 중복 비용을 막는 기능과 원본 PDF 삭제 계약도 명세에 남겼다.
