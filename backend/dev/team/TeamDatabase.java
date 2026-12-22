import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.support.EncodedResource;
import org.springframework.jdbc.datasource.init.ScriptUtils;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.regex.Pattern;

final class TeamDatabase {
    static final String DATABASE = "career_team_dev";
    static final String SAMPLE_COMPANY = "팀연습전자";
    static final String SAMPLE_RECEIPT = "TEAM-DEMO-0001";
    private static final String JOURNAL = "team_dev_migrations";
    private static final String OWNER = "SSAFY career team quickstart v1";
    private static final Pattern CREATE_TABLE =
            Pattern.compile("(?im)^CREATE TABLE ([a-z][a-z0-9_]*)\\s*\\(");

    private TeamDatabase() {}

    static void prepare(Path backend, String adminJdbcUrl, String username, String password) throws Exception {
        var scripts = new ArrayList<Path>();
        try (var files = Files.list(backend.resolve("db"))) {
            files.filter(p -> p.getFileName().toString().matches("[0-9]{3}-[a-z0-9-]+\\.sql")
                            && !p.getFileName().toString().equals("010-user-experiences.sql")
                            && !p.getFileName().toString().equals("011-guide-experience-interviews.sql")
                            && !p.getFileName().toString().equals("012-document-deletions.sql"))
                    .sorted().forEach(scripts::add);
        }
        if (scripts.isEmpty()) throw new IllegalStateException("번호가 붙은 db/*.sql 파일이 없습니다.");
        scripts.add(backend.resolve("dev/integration-auth-guide.sql"));
        scripts.add(backend.resolve("db/b-google-identity.sql"));
        scripts.add(backend.resolve("db/c-application-revisions.sql"));
        scripts.add(backend.resolve("db/010-user-experiences.sql"));
        scripts.add(backend.resolve("db/011-guide-experience-interviews.sql"));
        scripts.add(backend.resolve("db/012-document-deletions.sql"));
        scripts.add(backend.resolve("dev/team/sample.sql"));

        // The named lock belongs to this connection and is released on disconnect, including after a crash.
        try (Connection connection = DriverManager.getConnection(adminJdbcUrl, username, password)) {
            try (Statement statement = connection.createStatement()) {
                if (!"1".equals(firstValue(statement, "SELECT GET_LOCK('career_team_dev.quickstart', 30)"))) {
                    throw new SQLException("다른 실행이 팀 DB를 준비하고 있습니다. 잠시 후 다시 실행하세요.");
                }
                statement.execute("CREATE DATABASE IF NOT EXISTS career_team_dev CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci");
            }
            connection.setCatalog(DATABASE);
            // Connector/J statements retain the catalog that was active at creation.
            try (Statement statement = connection.createStatement()) {
                if (!DATABASE.equals(firstValue(statement, "SELECT DATABASE()"))) {
                    throw new SQLException("프로젝트 전용 DB를 선택하지 못했습니다.");
                }
                prepareJournal(statement);
            }
            for (Path script : scripts) apply(connection, script);
        }
    }

    private static void prepareJournal(Statement statement) throws SQLException {
        String comment = firstValue(statement, "SELECT table_comment FROM information_schema.tables "
                + "WHERE table_schema=DATABASE() AND table_name='" + JOURNAL + "'");
        if (comment != null) {
            if (!OWNER.equals(comment)) throw new SQLException("기존 DB의 초기화 기록이 이 프로젝트와 다릅니다.");
            return;
        }
        String existing = firstValue(statement, """
                SELECT table_name FROM information_schema.tables WHERE table_schema=DATABASE()
                UNION ALL SELECT routine_name FROM information_schema.routines WHERE routine_schema=DATABASE()
                UNION ALL SELECT event_name FROM information_schema.events WHERE event_schema=DATABASE()
                LIMIT 1""");
        if (existing != null) {
            throw new SQLException("career_team_dev에 기존 데이터베이스 객체가 있습니다. 소유권을 확인할 수 없어 초기화를 중단했습니다.");
        }
        statement.execute("CREATE TABLE " + JOURNAL + " (script_name VARCHAR(160) PRIMARY KEY, "
                + "sha256 CHAR(64) NOT NULL, completed BOOLEAN NOT NULL DEFAULT FALSE) "
                + "ENGINE=InnoDB COMMENT='" + OWNER + "'");
    }

    private static String firstValue(Statement statement, String sql) throws SQLException {
        try (var rows = statement.executeQuery(sql)) {
            return rows.next() ? rows.getString(1) : null;
        }
    }

    private static void apply(Connection connection, Path path) throws Exception {
        String name = path.getFileName().toString();
        String sql = Files.readString(path, StandardCharsets.UTF_8).replace("\r\n", "\n");
        String hash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                .digest(sql.getBytes(StandardCharsets.UTF_8)));
        boolean pending;
        try (var history = connection.prepareStatement(
                "SELECT sha256, completed FROM team_dev_migrations WHERE script_name=?")) {
            history.setString(1, name);
            try (var rows = history.executeQuery()) {
                pending = rows.next();
                if (pending) {
                    if (!hash.equals(rows.getString(1))) {
                        throw new SQLException("이미 적용한 SQL이 바뀌었습니다. 새 마이그레이션으로 추가하세요: " + name);
                    }
                    if (rows.getBoolean(2)) return;
                }
            }
        }
        if (!pending) {
            // Never adopt a same-named table which someone created outside the bootstrap.
            var tables = CREATE_TABLE.matcher(sql);
            try (var stmt = connection.createStatement()) {
                while (tables.find()) {
                    if (firstValue(stmt, "SELECT table_name FROM information_schema.tables "
                            + "WHERE table_schema=DATABASE() AND table_name='" + tables.group(1) + "'") != null) {
                        throw new SQLException("초기화 기록이 없는 기존 테이블과 충돌합니다: " + tables.group(1));
                    }
                }
            }
            try (var insert = connection.prepareStatement(
                    "INSERT INTO team_dev_migrations(script_name,sha256) VALUES (?,?)")) {
                insert.setString(1, name);
                insert.setString(2, hash);
                insert.executeUpdate();
            }
        }

        // MySQL commits DDL implicitly. A recorded, unfinished CREATE script can be resumed
        // without replacing a table. Data-only scripts and their completion mark commit together.
        String runnable = CREATE_TABLE.matcher(sql).replaceAll("CREATE TABLE IF NOT EXISTS $1 (");
        connection.setAutoCommit(false);
        try {
            var resource = new ByteArrayResource(runnable.getBytes(StandardCharsets.UTF_8), name);
            ScriptUtils.executeSqlScript(connection, new EncodedResource(resource, StandardCharsets.UTF_8));
            try (var finish = connection.prepareStatement(
                    "UPDATE team_dev_migrations SET completed=TRUE WHERE script_name=?")) {
                finish.setString(1, name);
                finish.executeUpdate();
            }
            connection.commit();
        } catch (RuntimeException | SQLException failure) {
            connection.rollback();
            throw failure;
        } finally {
            connection.setAutoCommit(true);
        }
    }
}
