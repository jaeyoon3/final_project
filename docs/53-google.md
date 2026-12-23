# 53. Google로 가입하고 기존 계정 연결하기

2026년 12월 22일 · F00·F09 · [백엔드 변경](https://github.com/jaeyoon3/final_project/commit/13d83b03a27476ae7b93ac514170aecbba4c0107) · [Vue 변경](https://github.com/jaeyoon3/final_project/commit/909ccdd7c9320b9b90661077bdfa496b4d9422e9) · [전체 API 대조표](50-api-coverage.md)

## 사용 흐름

**처음 방문**　로그인 창에서 **Google로 계속하기**를 누른다. Google 인증이 끝나면 이메일과 표시 이름을 확인하고 **가입하고 시작하기**를 누른다. 이름은 고칠 수 있다. 가입을 취소하면 회원 정보가 만들어지지 않는다.

![이메일·비밀번호 입력란과 공식 컬러 G가 있는 Google 로그인 버튼](screens/208-google-icon.jpg)

**화면 변경**　[Google 공식 자료](https://developers.google.com/identity/branding-guidelines)의 컬러 G를 20px로 표시한다. 로그인, 마이페이지의 연결 버튼과 연결됨 표시에 같은 [SVG](../frontend/src/assets/brands/google.svg)를 사용한다. 아이콘은 프론트 번들에 포함한다. 아이콘과 함께 읽히는 문구가 있어 이미지의 대체 텍스트를 비웠다. Google 계정 선택은 기존 공식 SDK가 처리한다. [변경 전 화면](screens/206-google-login.jpg)

**기존 이메일 회원**　먼저 이메일로 로그인한다. 마이페이지에서 **Google 계정 연결**을 누르고 연결할 계정을 선택한 뒤 JOB초투성이 비밀번호로 확인한다. 이메일이 같다는 이유로 다른 계정의 PDF나 지원 내역을 열어 주지 않는다.

![Google 계정 선택 전 공식 로그인 버튼](screens/207-google-continue.jpg)

**이미 연결한 회원**　다음에는 Google 인증으로 같은 회원의 마이페이지와 지원 가이드를 연다. 기본 로그인 시간은 1시간이다. 마이페이지는 연결 상태를 표시하고 로컬 비밀번호가 없는 회원에게 비밀번호 변경 양식을 숨긴다.

## 로컬 실행

1. [Google 웹 클라이언트 설정](https://developers.google.com/identity/gsi/web/guides/get-google-api-clientid)에서 웹 애플리케이션용 클라이언트를 선택하고 실제 프론트 주소를 승인된 JavaScript 원본에 등록한다. `http://localhost:5174`와 `http://127.0.0.1:5174`는 별도 원본이다. 포트가 바뀌면 해당 주소도 등록한다.
2. [설정 예시](../backend/.env.example)의 `GOOGLE_CLIENT_ID`에 해당하는 공개 ID를 서버 환경 변수 또는 Git에서 제외된 `backend/.env`에 둔다. Gradle의 `teamStart`와 `bootRun`은 환경 변수가 없을 때 이 한 항목만 읽는다. JAR를 직접 실행할 때는 환경 변수로 전달한다. 브라우저에는 클라이언트 보안 비밀을 넣지 않는다.
3. 서버를 재시작하고 프론트 프록시를 통해 `GET /api/auth/google/config`가 설정한 ID를 반환하는지 확인한다. 값이 없으면 Google 버튼을 숨긴다. 개인 계정은 팀 공용 테스트 계정에 연결하지 않는다.

## 인증과 저장

- [Google 검증 코드](../backend/src/main/java/com/ssafy/enterprise/auth/GoogleIdentityVerifier.java)는 서명, 발급자, 수신자, 만료와 발급 시각, 일회용 요청값, 확인된 이메일을 검사한다. [Google 서버 검증 안내](https://developers.google.com/identity/gsi/web/guides/verify-google-id-token)에 따라 연결은 Google 고유 식별자 `sub`로 찾는다.
- `POST /api/auth/google/challenge`로 일회용 요청값을 발급한다. `POST /api/auth/google`은 연결 회원에게 200과 서비스 JWT, 미가입자에게 202와 가입 확인 정보, 같은 이메일이 이미 있는 경우 409를 반환한다.
- [가입 확인](../backend/src/main/java/com/ssafy/enterprise/auth/GoogleAuthController.java)은 `POST /api/auth/google/signup`으로 표시 이름과 가입 확인값만 받는다. 이메일과 식별자는 서버에서 검증한 값을 쓴다. 브라우저 쿠키와 확인값을 함께 검증하며 유효 시간은 3분이다. 인증용 요청값과 가입 확인값은 서로 바꿔 쓸 수 없다.
- 기존 `users`와 `google_identities`를 사용한다. 신규 가입과 계정 연결은 한 트랜잭션에서 실행한다. 중복 연결에 실패하면 새로 만든 회원 행도 취소한다. Google 전용 회원의 `password_hash`에는 로컬 로그인을 막는 표시를 두고 비밀번호 검증 전에 차단한다.
- 기존 회원의 `POST /api/auth/google/link`는 본인 JWT, 현재 JOB초투성이 비밀번호, Google 인증을 모두 확인한다. `GET /api/users/me`는 `googleLinked`와 `passwordEnabled`로 표시할 항목을 구분한다.

## 검증과 문제 해결

- **실제 동작**　`localhost:5174`에서 사용자가 Google로 신규 가입한 뒤 마이페이지와 내 지원 가이드 메뉴가 나타났다. 로컬 DB에서 Google 전용 회원 1명과 회원에 정상 연결된 기록을 확인했다. 개인 이메일, Google 식별자, 토큰은 증빙에서 제외했다.
- **출처 경고**　초기 버튼에서 Google의 출처 미승인 경고를 확인했다. 두 호스트를 비교하고 프론트와 서버의 ID 일치 여부를 확인했다. 로컬 HTTP 개발 서버에 Google 권장 참조 정책과 팝업 정책을 적용했다. 이후에도 경고가 기록됐지만 localhost 팝업에서 실제 가입과 로그인이 완료됐다. 경고 원인이나 두 주소 모두에서의 성공까지 확인한 것은 아니다.
- **자동완성 철회**　테스트용 이메일·비밀번호 설정과 Vite 주입 코드를 제거했다. localhost에서는 두 입력란이 비어 있었다. 다른 원본에서는 브라우저에 저장된 로그인 정보가 표시될 수 있다. 브라우저의 저장 정보는 변경하지 않았다.
- **자동화**　서버 279건 중 267건 통과, 12건은 별도 MySQL 가이드 통합 환경 미설정으로 건너뛰었다. 이 중 Google 서버 시험 8건은 모두 통과했다. Vue 150건과 일반·Pages 빌드가 통과했다. Google 기존 계정 연결, 재로그인, 취소, 확인값 만료·재사용, 동시 가입 충돌은 [서버](../backend/src/test/java/com/ssafy/enterprise/auth/GoogleAuthApiTest.java)와 [프론트](../frontend/tests/google-access.test.js) 시험에서 확인했다.
- **운영 전**　일회용 요청값은 현재 서버 프로세스 한 곳에 둔다. 서버가 여러 대일 때는 공유 저장소에서 만료와 1회 사용을 보장해야 한다. Google 연결 해제는 제공하지 않는다.
