# 기업 검색 API의 기존·후보 매퍼 비교

같은 JAR로 Spring Boot 두 대를 띄우고 같은 로컬 MySQL에 읽기 전용으로 연결한다. 후보는 이름·ID 순서로 해당 페이지의 기업을 먼저 고른 뒤, 그 기업들의 상세 필드를 기본 키로 조회한다. 검색어·지역·자료 유형 필터, 전체 건수, 반환 필드와 정렬은 두 서버가 공유한다.

## 준비

- 팀 백엔드의 Java 21, Python 3.9 이상과 기업 디렉터리를 적재한 로컬 MySQL이 필요하다. 2026년 12월 14일 실측에는 기업 120,258곳을 사용했다. 팀 첫 실행용 소규모 샘플로는 검색어별 비용이 달라진다.
- `backend`에서 실행한다. macOS에서는 `./gradlew bootJar`, Windows에서는 `.\gradlew.bat bootJar`로 애플리케이션 JAR를 만든다.
- 개인 DB 설정 파일에는 평문 `KEY=value` 형식의 `DB_URL`, `DB_USER`, `DB_PASSWORD`가 필요하다. 예시 명령의 `/path/to/db.env`를 자신의 파일 경로로 바꾼다. 환경 변수로 세 값을 설정했다면 `--app-env` 옵션을 생략할 수 있다. GMS나 OpenDART 키는 사용하지 않는다.

## 실행

macOS에서는 다음 명령으로 서버 기동부터 측정, 종료까지 진행한다. `build` 아래 두 JSON을 생성한다.

```sh
python3 tests/performance/run_search_servers.py --app-env "/path/to/db.env" --metadata build/search-runtime.json -- python3 tests/benchmark_company_search_http.py --baseline-port "{baseline_port}" --candidate-port "{candidate_port}" --runs 40 --output build/search-http.json
```

Windows PowerShell에서 실행하려면 다음 명령을 쓴다. Java 21 실행 파일이 여러 개면 양쪽 OS 모두 `--java`에 사용할 실행 파일의 경로를 지정할 수 있다.

```powershell
py -3 tests/performance/run_search_servers.py --app-env "C:\path\to\db.env" --metadata build/search-runtime.json -- py -3 tests/benchmark_company_search_http.py --baseline-port "{baseline_port}" --candidate-port "{candidate_port}" --runs 40 --output build/search-http.json
```

두 회차의 HTTP 실측 환경은 macOS다. Windows 명령은 재현용으로 제공한다. 기존 Windows CI가 확인하는 범위는 팀 [QuickStart 워크플로](../../../.github/workflows/team-quickstart.yml)다.

다른 검증 도구로 요청하려면 `--` 이후를 생략한다. 출력된 `baseline`과 `candidate` 임시 포트로 요청하고 Enter를 누르면 종료된다. 각 서버는 루프백에만 바인딩되며 사용 중인 앱 포트와 별도로 배정된다.

### 새 JVM으로 역순 재측정

첫 실행을 마친 뒤 같은 DB와 JAR를 그대로 사용한다. 런처의 `--candidate-first`는 후보 JVM부터 기동한다. 클라이언트의 `--seed 91670325`는 1차 기본 시드 `20261214`와 다른 순서로 검색어를 섞고 각 블록에서 어느 서버에 먼저 요청할지도 뒤집는다. 별도 파일을 사용해 두 회차의 표본을 보존한다.

```sh
python3 tests/performance/run_search_servers.py --candidate-first --app-env "/path/to/db.env" --metadata build/search-repeat-runtime.json -- python3 tests/benchmark_company_search_http.py --baseline-port "{baseline_port}" --candidate-port "{candidate_port}" --runs 40 --seed 91670325 --output build/search-repeat-http.json
```

Windows에서는 위 명령의 `python3` 두 곳을 `py -3`으로 바꾸고 DB 설정 경로를 지정한다.

### 고정 데이터로 검색 결과 검증

실제 디렉터리에 자료가 없는 지역·뉴스를 포함해 같은 이름, 다른 지역, 복수 공시 등 고정된 조건을 확인하려면 `backend`에서 아래 명령을 실행한다. macOS에서 로컬 `mysqld`와 Unix 소켓을 사용하는 임시 DB에 가상 기업 4곳을 만들고, 두 API의 응답을 SQL로 구한 전체 건수·ID 순서와 대조한다. 측정용 DB의 접속 정보는 필요 없다.

```sh
python3 tests/verify_search_contract.py --isolated-fixture --out build/search-fixture.json
```

## 어떤 코드를 비교했나

1. 런처가 JAR 안의 [실제 매퍼](../../src/main/resources/mapper/CompanyMapper.xml)와 작업 디렉터리 매퍼를 바이트 단위로 대조한다. 후보는 이 매퍼에서 `search` 문장 하나를 [후보 XML](search-candidate.xml)로 교체해 임시 디렉터리에 만든다. 기존 배포 파일과 DB 인덱스는 이 과정에서 수정하지 않는다.
2. 양쪽 모두 동일 JAR·JVM 힙(`-Xms256m -Xmx512m`)·DB·기본 프로필로 기동한다. `spring.sql.init.mode=never`, 읽기 전용 Hikari 연결과 MySQL 세션을 사용한다. 인증 서명 설정은 실행할 때마다 임시로 생성해 두 프로세스에 같은 값을 준다.
3. 측정 전에 삼성전자를 검색해 JDBC에 전달된 두 SQL을 MyBatis 로그에서 확인하고 응답 JSON 전체를 비교한다. 이 로그를 끈 상태로 서버를 다시 띄워 같은 응답을 확인한 후 측정한다. 기동 확인 요청은 측정 표본에서 제외한다.
4. [HTTP 클라이언트](../benchmark_company_search_http.py)는 검색어·페이지·필터 8종에 대해 단일 요청과 동시 작업자 4명을 측정한다. 조건마다 같은 요청 순서를 두 구현에 주고, 한 시점에 한 구현만 부하를 받는다. 이번 실행은 준비 요청 128건과 본측정 1,280건이다. 정규화한 응답 JSON의 SHA-256에는 회사 목록 필드, 순서와 페이지 정보가 모두 포함된다.

[실측 런타임과 실행 SQL](../../docs/integration/company-search-http-runtime.json)에서 JAR·기존 매퍼·후보 매퍼의 SHA-256을 확인할 수 있다. [측정 원본](../../docs/integration/company-search-http-evidence.json)에는 요청별 시간, 요청 성공 수, 검색 조건별 p50·p95와 두 서버에 부하를 준 순서가 있다. 서버 포트는 실행할 때마다 바뀐다.

[2차 런타임과 실행 SQL](../../docs/integration/company-search-http-repeat-runtime.json)에는 후보 JVM을 먼저 띄운 순서와 독립 재측정에 사용한 포트가 있다. [2차 응답시간 원본](../../docs/integration/company-search-http-repeat.json)에서 시드를 바꿔 측정한 요청별 시간을 확인할 수 있다.
