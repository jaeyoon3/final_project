# 비밀번호 재설정 연동 (F09)

재설정 메일 제목은 `[JOB초투성이] 비밀번호 재설정`이다. 링크를 열면 JOB초투성이 이름이 표시된다.

## DB 적용 순서

- **빈 DB**에서는 [schema.sql](../db/schema.sql)만 한 번 실행한다. 비밀번호 재설정에 필요한 컬럼과 테이블이 포함되어 있다.
- **기존 B용 DB**에서는 `career_dev`를 선택하고 `users.token_version`과 `password_reset`이 모두 없을 때만 [b-password-reset.sql](../db/b-password-reset.sql)을 한 번 실행한다. 둘 다 있으면 추가 작업이 없다. 하나만 있으면 누락된 항목의 SQL문만 실행한다.

로그인할 때도 `users.token_version`을 읽으므로 **서버를 교체하기 전에 DB부터 적용**한다.

| ERD 대상 | 타입과 제약 | 의미 |
|---|---|---|
| users.token_version | BIGINT NOT NULL DEFAULT 0 | 비밀번호 재설정 성공 시 1 증가 |
| password_reset.token_hash | BINARY(32) PK | 토큰의 SHA-256 해시 |
| password_reset.user_id | BIGINT NOT NULL FK | users.user_id 참조, ON DELETE CASCADE |
| password_reset.expires_at | DATETIME NOT NULL | 만료 시각(UTC) |
| password_reset.used_at | DATETIME NULL | 사용 또는 무효화 시각(UTC) |

회원 한 명에 재설정 요청 0개 이상이 연결된다. 각 요청은 회원 한 명에 속한다. 일반 복합 인덱스는 `idx_password_reset_user_expires (user_id, expires_at)`다. 탈퇴로 비활성화된 계정에서는 발급과 사용을 차단한다.

## 메일 설정

기존 DB와 JWT 환경변수는 유지한다. 발송 계정과 비밀번호는 실행 환경에서만 지정한다. 기본 SMTP 설정은 587 포트와 STARTTLS다. 외부 메일 서비스에서 발송하려면 해당 서비스의 발송 인증 정보와 허용된 발신 주소가 필요하다.

| 환경변수 | 설정 |
|---|---|
| MAIL_HOST | SMTP 호스트 |
| MAIL_PORT | 기본 587 |
| MAIL_USERNAME / MAIL_PASSWORD | 발송 계정과 SMTP용 비밀번호 |
| MAIL_FROM | 발신 주소. 생략하면 MAIL_USERNAME 사용 |
| PASSWORD_RESET_URL | 기본 http://localhost:8080/reset-password.html. 배포 시 사용자가 열 수 있는 HTTPS 주소로 지정 |

로컬에서 테스트용 메일 수신기(예: Mailpit)가 1025 포트로 실행 중이라면 아래와 같이 설정한다. 이 예시는 외부 메일을 발송하지 않는다.

```powershell
$env:MAIL_HOST = "127.0.0.1"
$env:MAIL_PORT = "1025"
$env:MAIL_AUTH = "false"
$env:MAIL_STARTTLS = "false"
$env:MAIL_FROM = "career@example.test"
$env:PASSWORD_RESET_URL = "http://localhost:8080/reset-password.html"
.\gradlew.bat bootRun
```

## API와 화면

두 API 모두 로그인 없이 JSON으로 호출한다. 만료된 Bearer 토큰도 첨부하지 않는다.

| POST 경로 | 입력 | 처리 |
|---|---|---|
| `/api/auth/password-reset-requests` | `{"email":"member@example.com"}` | 등록 여부와 무관하게 202. 이메일 형식 오류 400. 메일 설정 누락 또는 대기열 포화 시 503 |
| `/api/auth/password-resets` | `{"token":"메일로 받은 값","newPassword":"새 비밀번호"}` | 성공 204. 만료·재사용·잘못된 입력·탈퇴 계정은 400 |

- `202`는 발송 요청 접수다. 메일은 별도 작업 큐에서 발송하며 서버 재시작 시 대기 요청은 보존되지 않는다. 발송 실패 시 해당 링크를 폐기한다.
- 링크는 15분 동안 유효하다. 한 회원에게 15분 동안 최대 3건을 발급한다. 재요청만으로 이전 링크가 사라지지는 않는다. 하나를 사용하면 나머지 링크와 기존 로그인이 모두 만료된다.
- 비밀번호는 가입 때와 동일하게 8자 이상, UTF-8 기준 최대 72바이트다. 비밀번호 변경 후 다시 로그인한다.
- 브라우저에서 `/reset-password.html`을 열어 링크를 요청한다. 메일의 `#token=...`이 붙은 링크를 열면 새 비밀번호를 입력할 수 있다. Vue 연결 시에도 URL 조각에서 토큰을 읽은 뒤 주소창에서 제거하고, 비밀번호 제출 시에만 본문으로 보낸다.
- 테스트는 백엔드 폴더에서 `.\gradlew.bat test`로 실행한다. H2와 모의 메일 발송기를 사용한다.
