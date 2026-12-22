# PDF 저장 경로 통합과 가이드 생성 검증

회원이 올린 PDF를 기업별 지원 가이드에서 다시 사용한다. 저장 폴더 설정이 서로 다르면 업로드는 성공해도 가이드를 만들 때 원본을 읽을 수 없다. 2026년 12월 14일, 기본 경로와 직접 지정한 경로로 Spring Boot 서버를 각각 실행해 파일 저장부터 가이드 재조회까지 확인했다.

## 코드 변경과 통합

`feat/auth-pdf`의 [653d4de](https://github.com/jaeyoon3/final_project/commit/653d4de95334ddc0aca5e0076819cd866eedd07d)는 업로드 폴더의 환경변수를 `GUIDE_STORAGE_ROOT`로 바꾸고 기본 보관함을 Git 추적에서 제외했다. 이 커밋을 기존 `integration/abd@805b61f`에 병합한 뒤, 통합 브랜치의 실행 스크립트와 가이드 설정도 같은 폴더를 사용하도록 수정했다. [이전 통합본과 코드 비교](https://github.com/jaeyoon3/final_project/compare/805b61fc0c91518cccc9da9ee7c9062771aa312e..91cce95ef5e4df37ebe3124082e20d7355c706a3)

![통합 전후의 Spring 설정과 실행 스크립트 Git diff 발췌](test-captures/pdf-storage-diff.png)

| 변경 위치 | 이전 동작 | 통합 후 동작 |
| --- | --- | --- |
| [Spring 공통 설정](../../src/main/resources/application.properties) | 회원 업로드는 `DOCUMENT_STORAGE_DIR` 또는 `./local-documents`, 가이드 프로필은 `GUIDE_STORAGE_ROOT` 또는 `./local-data/documents`를 사용 | 업로드 폴더를 한 번 결정하고 `guide.storage-root`가 그 값을 참조한다. HTTP·CLI 가이드 프로필의 중복 선언도 제거했다. |
| [통합 실행기](../../dev/integration-run) | 실행할 때마다 `DOCUMENT_STORAGE_DIR`를 `.local/verification/documents`로 설정 | 셸에서 지정한 위치를 그대로 전달한다. 기본 모드에서는 Spring이 기본값을 적용한다. |
| [HTTP 검증](../../tests/integration_abd_http.py) · [공통 입력 준비](../../tests/integration_abd.py) | 검증 도구가 예전 저장 경로를 기대 | 서버와 같은 기본값과 환경변수 우선순위를 사용한다. DB의 상대 파일명으로 원본을 열고, `--other-storage`를 주면 반대쪽 폴더에 같은 파일이 생기지 않았는지도 확인한다. |

`backend`에서 실행할 때 저장 경로의 우선순위는 **① `GUIDE_STORAGE_ROOT` → ② 예전 설정 `DOCUMENT_STORAGE_DIR` → ③ `./local-data/documents`**다. DB의 `documents.file_path`에는 저장용 파일명만 남고, 가이드 API는 지원 건·문서 소유자를 확인한 후 회원 문서 서비스를 통해 원본을 연다. 이전 실행에서 받은 PDF를 다시 사용할 때는 기존 파일들이 있는 폴더를 `GUIDE_STORAGE_ROOT`로 지정한다. 예전 통합 실행기의 보관함은 `.local/verification/documents`다. [문서 저장·읽기 코드](../../src/main/java/com/ssafy/enterprise/document/DocumentFileService.java)

## 무엇을 확인했나

두 실행은 서로 다른 테스트 회원·지원 건·서버를 사용했다. 삼성전자의 저장된 공시 두 건(자료 ID 2·7)과 합성 포트폴리오 PDF 1쪽으로 각각 실제 GMS `gpt-6-luna`에 가이드를 요청했다. 지원 건 생성과 문서 연결은 C 연동 전 단계이므로 테스트 SQL로 준비했다. 기존 Gradle 테스트도 다시 실행해 150건 모두 통과했다.

| 저장 경로 (`backend` 기준) | 문서 ID | 가이드 ID | PDF 업로드 | 가이드 생성 | 같은 가이드 두 번 조회 |
| --- | ---: | ---: | --- | --- | --- |
| 기본 `local-data/documents` | 7 | `3628257280939197` | 201 | 201 | 200 · 200 |
| 직접 지정 `.local/verification/custom-pdf-store` | 8 | `391684172554637` | 201 | 201 | 200 · 200 |

기본 경로에서는 두 저장 환경변수를 모두 해제했다. 지정 경로에서는 `GUIDE_STORAGE_ROOT` 하나만 설정했다. 두 경우 모두 DB에 기록된 파일명으로 해당 보관함에서 원본을 찾았고, 반대쪽 보관함에는 같은 파일명이 없었다. 원본 바이트가 업로드 파일과 같고 가이드에 기록된 PDF SHA-256도 일치했다. 생성 응답과 연속 두 조회 응답이 같았고, 지원 건별 가이드 1행의 MySQL JSON과도 대조했다. 미로그인 조회는 401, 다른 회원의 조회는 404였다. [실행 결과 JSON과 해시](pdf-storage-evidence.json)

### 기본 경로 실행 결과

![기본 경로에서 PDF 업로드·가이드 생성·재조회 및 MySQL 대조 결과](test-captures/pdf-storage-default.png)

### 지정 경로 실행 결과

![지정 경로에서 PDF 업로드·가이드 생성·재조회 및 두 폴더 분리 확인](test-captures/pdf-storage-custom.png)

## 팀원이 다시 실행하는 방법

JDK 21과 로컬 MySQL을 사용한다. 아래 명령은 두 터미널 모두 저장소의 `backend` 폴더에서 실행한다. 서버에 `GMS_KEY`가 설정되어 있거나 `backend/.env.local`에 `GMS_API_KEY`가 있어야 한다. 각 HTTP 시나리오는 실제 모델을 한 번 호출한다.

1. **공통 준비** — `./dev/integration-db start`와 `./gradlew bootJar`를 실행한다.
2. **기본 경로** — 터미널 1에서 서버를 시작하고, 터미널 2에서 검증 명령을 실행한다.

```sh
# 터미널 1
env -u GUIDE_STORAGE_ROOT -u DOCUMENT_STORAGE_DIR ./dev/integration-run guide-api

# 터미널 2
env -u GUIDE_STORAGE_ROOT -u DOCUMENT_STORAGE_DIR python3 tests/integration_abd_http.py --fixture --other-storage .local/verification/custom-pdf-store
```

3. **지정 경로** — 터미널 1에서 앞의 서버를 Ctrl+C로 종료한다. 두 터미널에 같은 저장 폴더를 지정한 뒤 다시 실행한다.

```sh
# 터미널 1
GUIDE_STORAGE_ROOT="$PWD/.local/verification/custom-pdf-store" ./dev/integration-run guide-api

# 터미널 2
GUIDE_STORAGE_ROOT="$PWD/.local/verification/custom-pdf-store" python3 tests/integration_abd_http.py --fixture --other-storage local-data/documents
```

`--fixture`는 공시 표본이 없는 팀원용 가상 기업을 준비한다. 이번 검증처럼 통합 DB에 삼성전자 표본이 있으면 옵션을 생략한다. 각 실행에서 출력하는 `Evidence directory`의 `evidence.json`에 문서·가이드 ID, 해시, 재조회 및 파일 분리 결과가 남는다. `created.json`과 `retrieved.json`에서 각 응답 본문을 확인할 수 있다.

### PDF 원본 조회 HTTP API (로컬 복구, 2026-12-22)

`GET /api/documents/{documentId}/file` — 회원 JWT가 필요하며 기존 DocumentFileService로 문서 소유권을 확인한다. 원본을 그대로 application/pdf로 반환하며 서버의 저장 경로는 반환하지 않는다. 타인의 문서, 문서 또는 원본 파일이 없을 경우 404, 인증이 없으면 401이다. 응답은 캐시 금지(no-store)이며 최대 10MiB다. 테스트 코드를 추가했고 백엔드 컴파일 및 서버 기동은 확인했다. API HTTP 응답 및 통합 테스트는 작업 환경 제한으로 미검증이다.
