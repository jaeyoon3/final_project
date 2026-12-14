import com.ssafy.enterprise.EnterpriseApplication;
import org.springframework.boot.SpringApplication;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.io.Console;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.sql.SQLException;
import java.time.Duration;
import java.util.Arrays;
import java.util.Base64;

/** Starts the project from backend/ and exercises the same endpoints a teammate sees in Swagger. */
public final class TeamStart {
    private static final String LOOPBACK = "127.0.0.1";
    private static final String JDBC_OPTIONS = "?connectionTimeZone=UTC&forceConnectionTimeZoneToSession=true"
            + "&characterEncoding=UTF-8&sslMode=DISABLED&allowPublicKeyRetrieval=true&connectTimeout=5000";

    public static void main(String[] args) throws Exception {
        int port = port("TEAM_HTTP_PORT", 18196);
        int dbPort = port("TEAM_DB_PORT", 3306);
        String username = System.getenv().getOrDefault("TEAM_DB_USER", "root");
        if (username.isBlank()) throw new IllegalArgumentException("TEAM_DB_USER에 MySQL 계정 이름을 입력하세요.");
        boolean smokeOnly = Boolean.parseBoolean(System.getenv("TEAM_SMOKE_ONLY"));
        Path backend = Path.of("").toAbsolutePath().normalize();
        requireFreePort(port);
        String jdbc = "jdbc:mysql://" + LOOPBACK + ":" + dbPort + "/";
        String password = prepareDatabase(backend, jdbc + JDBC_OPTIONS, username);
        System.setProperty("spring.datasource.url", jdbc + TeamDatabase.DATABASE + JDBC_OPTIONS);
        System.setProperty("spring.datasource.username", username);
        System.setProperty("spring.datasource.password", password);
        System.setProperty("app.auth.jwt-secret", signingKey());

        var context = SpringApplication.run(EnterpriseApplication.class, "--spring.profiles.active=team-dev",
                "--server.address=" + LOOPBACK, "--server.port=" + port,
                "--company.import-source=false", "--company.report-code=false");
        try {
            String base = "http://" + LOOPBACK + ":" + port;
            verifyEndpoints(base, context.getBean(ObjectMapper.class));
            if (smokeOnly) {
                context.close();
            } else {
                System.out.println("서버 실행 중 · 이 터미널에서 Ctrl+C로 종료합니다.");
            }
        } catch (Exception e) {
            context.close();
            throw e;
        }
    }

    private static int port(String variable, int fallback) {
        String value = System.getenv().getOrDefault(variable, Integer.toString(fallback));
        try {
            int result = Integer.parseInt(value);
            if (result >= 1 && result <= 65535) return result;
        } catch (NumberFormatException ignored) {
            // Both out-of-range and malformed settings receive the same actionable message.
        }
        throw new IllegalArgumentException(variable + "에는 1~65535의 포트 번호를 입력하세요.");
    }

    private static void requireFreePort(int port) throws IOException {
        try (ServerSocket socket = new ServerSocket()) {
            socket.bind(new InetSocketAddress(InetAddress.getByName(LOOPBACK), port));
        } catch (IOException e) {
            throw new IOException("HTTP 포트 " + port + "를 열 수 없습니다. TEAM_HTTP_PORT로 빈 포트를 지정하세요.", e);
        }
    }

    private static String prepareDatabase(Path backend, String jdbc, String username) throws Exception {
        String configured = System.getenv("TEAM_DB_PASSWORD");
        String password = configured == null ? "" : configured;
        System.out.println("로컬 MySQL 접속 및 " + TeamDatabase.DATABASE + " 준비 중…");
        try {
            TeamDatabase.prepare(backend, jdbc, username, password);
        } catch (SQLException failure) {
            Console console = System.console();
            if (failure.getErrorCode() == 1045 && configured == null && console != null) {
                char[] entered = console.readPassword("MySQL 계정 %s의 비밀번호: ", username);
                if (entered == null) throw new IOException("MySQL 인증 입력이 취소되었습니다.");
                password = new String(entered);
                Arrays.fill(entered, '\0');
                TeamDatabase.prepare(backend, jdbc, username, password);
            } else if (failure.getErrorCode() == 1044 || failure.getErrorCode() == 1045
                    || (failure.getSQLState() != null && failure.getSQLState().startsWith("08"))) {
                throw new IOException("로컬 MySQL의 실행 상태, TEAM_DB_PORT, TEAM_DB_USER, TEAM_DB_PASSWORD"
                        + " 및 " + TeamDatabase.DATABASE + " 스키마 권한을 확인하세요. MySQL 오류 "
                        + failure.getErrorCode() + " / SQLState " + failure.getSQLState(), failure);
            } else {
                throw failure;
            }
        }
        return password;
    }

    private static String signingKey() {
        String fixed = System.getenv("JWT_SECRET_BASE64");
        if (fixed != null && !fixed.isBlank()) return fixed;
        byte[] secret = new byte[32];
        new SecureRandom().nextBytes(secret);
        return Base64.getEncoder().encodeToString(secret);
    }

    private static void verifyEndpoints(String base, ObjectMapper json) throws Exception {
        try (HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build()) {
            String keyword = URLEncoder.encode(TeamDatabase.SAMPLE_COMPANY, StandardCharsets.UTF_8);
            String search = "/api/v1/companies?keyword=" + keyword;
            var items = json.readTree(fetch(http, base + search)).path("items");
            long companyId = 0;
            for (JsonNode company : items) {
                if (!TeamDatabase.SAMPLE_COMPANY.equals(company.path("name").asString())) continue;
                if (company.path("corpCode").isNull()) {
                    companyId = company.path("companyId").asLong();
                    break;
                }
            }
            if (companyId <= 0) throw new IOException("기업 검색에서 팀 연습 샘플을 찾을 수 없습니다.");
            String detail = "/api/v1/companies/" + companyId;
            JsonNode report = json.readTree(fetch(http, base + detail)).path("disclosures");
            String original = null;
            for (JsonNode entry : report) {
                if (TeamDatabase.SAMPLE_RECEIPT.equals(entry.path("rceptNo").asString())) {
                    long sourceId = entry.path("sourceId").asLong();
                    String expected = detail + "/disclosures/" + sourceId + "/original";
                    if (sourceId > 0 && expected.equals(entry.path("originalUrl").asString())) {
                        original = expected + "?download=false";
                        break;
                    }
                }
            }
            if (original == null) throw new IOException("기업 상세에 연습 공시 원문 링크가 없습니다.");
            String xml = fetch(http, base + original);
            if (!xml.stripLeading().startsWith("<") || !xml.contains(TeamDatabase.SAMPLE_COMPANY)) {
                throw new IOException("연습 공시 원문 응답이 저장된 XML과 다릅니다.");
            }
            String swagger = base + "/swagger-ui/index.html";
            if (!fetch(http, swagger).contains("Swagger UI")) throw new IOException("Swagger UI 확인 실패");
            System.out.println("검증 통과 · " + TeamDatabase.SAMPLE_COMPANY + " 검색 → 기업 상세 → 저장 XML");
            System.out.println("Swagger UI: " + swagger);
            System.out.println("기업 상세: " + base + detail);
            System.out.println("공시 원문: " + base + original);
        }
    }

    private static String fetch(HttpClient http, String url) throws IOException, InterruptedException {
        var request = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(10)).GET().build();
        var result = http.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        if (result.statusCode() != 200) {
            throw new IOException(request.uri().getPath() + " HTTP " + result.statusCode());
        }
        return result.body();
    }
}
