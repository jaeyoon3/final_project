# 19. 새로고침 후 로그인 복원과 Google 계정 연결

## 증상과 조치

로그인 직후에는 회원 이름이 보였지만 새로고침하면 화면의 메모리 상태가 사라졌다. 같은 탭의 sessionStorage에 접근 토큰과 만료 시각을 보관하고, 앱 시작 시 `GET /api/users/me`로 유효성을 다시 확인한다. 비밀번호는 보관하지 않는다. 만료·401·로그아웃 시 세션을 지운다. 서버 기본 토큰 수명은 30분이다. 브라우저 저장소가 차단된 경우에는 메모리에서만 동작한다.

![시연 계정 로그인 후 같은 탭을 새로고침한 초기 홈](screens/86-refresh.jpg)

통합 서버에서도 로그인 후 새로고침했고 시연회원 버튼이 다시 나타났다. 정적 배포 파일은 서버 로그인을 제공하지 않는다. 실제 서비스 전환 전에는 브라우저 스크립트에서 토큰에 접근할 수 있다는 점과 쿠키 기반 세션 방식을 함께 검토한다.

## Google 연결

기존 회원이 비밀번호로 본인을 확인한 뒤 Google 계정을 연결하는 방식이다. 서버의 `GOOGLE_CLIENT_ID`와 Google 웹 클라이언트의 허용 출처를 설정해야 버튼이 활성화된다. 인증 응답의 서명, 발급자, 대상, 만료와 일회용 요청 값을 확인한다. 이메일 일치만으로 계정을 합치지 않는다.

설정이 없는 로컬 서버에서는 설정 조회가 200이고 clientId는 null이었다. 검증기와 요청 조건은 자동 검증했다. 실계정 Google 동의와 로그인은 남아 있다. [Google 웹 클라이언트 설정](https://developers.google.com/identity/gsi/web/guides/get-google-api-clientid) · [서버 검증기](../../backend/src/main/java/com/ssafy/enterprise/auth/GoogleIdentityVerifier.java)
