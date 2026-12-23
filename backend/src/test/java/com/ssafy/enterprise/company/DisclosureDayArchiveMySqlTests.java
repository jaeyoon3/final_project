package com.ssafy.enterprise.company;

import com.ssafy.enterprise.company.DartCalendarClient.Filing;
import com.ssafy.enterprise.company.DartCalendarClient.MarketDay;
import com.ssafy.enterprise.company.DisclosureDayArchive.Header;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.stream.IntStream;
import org.apache.ibatis.datasource.unpooled.UnpooledDataSource;
import org.apache.ibatis.mapping.Environment;
import org.apache.ibatis.session.Configuration;
import org.apache.ibatis.session.SqlSessionFactory;
import org.apache.ibatis.session.SqlSessionFactoryBuilder;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.mybatis.spring.SqlSessionTemplate;
import org.mybatis.spring.transaction.SpringManagedTransactionFactory;
import org.springframework.core.io.FileSystemResource;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.transaction.support.TransactionTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

@Tag("integration")
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@EnabledIfEnvironmentVariable(named = "DISCLOSURE_MYSQL_TEST_URL", matches = "jdbc:mysql:.*")
class DisclosureDayArchiveMySqlTests {
    private static final LocalDate DAY = LocalDate.of(2026, 12, 21);
    private static final Instant START = Instant.parse("2026-12-21T15:00:00.123456Z"); // Next day in Seoul
    private static final Clock CLOCK = Clock.fixed(START.plusSeconds(120), ZoneId.of("Asia/Seoul"));
    private JdbcTemplate jdbc;
    private SqlSessionFactory sessions;
    private TransactionTemplate transactions;
    private boolean installed;

    @BeforeAll
    void installOnlyInEmptyTestDatabase() {
        var db = new UnpooledDataSource("com.mysql.cj.jdbc.Driver", System.getenv("DISCLOSURE_MYSQL_TEST_URL"),
                System.getenv().getOrDefault("GUIDE_MYSQL_TEST_USERNAME", "root"),
                System.getenv().getOrDefault("GUIDE_MYSQL_TEST_PASSWORD", ""));
        jdbc = new JdbcTemplate(db);
        assertThat(jdbc.queryForObject("SELECT DATABASE()", String.class)).isEqualTo("career_disclosure_test");
        assertThat(jdbc.queryForList("SHOW TABLES")).isEmpty();
        var ddl = new ResourceDatabasePopulator(new FileSystemResource("db/011-disclosure-days.sql"));
        ddl.setSqlScriptEncoding("UTF-8");
        ddl.execute(db);
        installed = true;
        var config = new Configuration(new Environment("test", new SpringManagedTransactionFactory(), db));
        config.setMapUnderscoreToCamelCase(true);
        config.addMapper(DisclosureDayMapper.class);
        sessions = new SqlSessionFactoryBuilder().build(config);
        transactions = new TransactionTemplate(new DataSourceTransactionManager(db));
    }

    @AfterAll
    void removeTestTables() {
        if (!installed) return;
        jdbc.execute("DROP TABLE disclosure_day_items");
        jdbc.execute("DROP TABLE disclosure_days");
    }

    @BeforeEach
    void clearDays() {
        jdbc.update("DELETE FROM disclosure_days");
    }

    private DisclosureDayArchive archive() {
        return new DisclosureDayArchive(new SqlSessionTemplate(sessions).getMapper(DisclosureDayMapper.class), transactions);
    }

    private static MarketDay day(LocalDate date, int count) {
        var rows = IntStream.rangeClosed(1, count).mapToObj(number -> {
            var receipt = date.toString().replace("-", "") + "%06d".formatted(number);
            return new Filing("00386937", "국민은행", "[기재정정]분기보고서 " + number, receipt,
                    "https://dart.fss.or.kr/dsaf001/main.do?rcpNo=" + receipt);
        }).toList();
        return new MarketDay(date, count, rows);
    }

    @Test
    void missingDayIsDistinctFromZeroAndRangesIncludeBothEndpoints() {
        var zero = archive().save(day(DAY.minusDays(2), 0), START);
        var ten = archive().save(day(DAY, 10), START);
        var headers = archive().headers(DAY.minusDays(2), DAY);
        assertThat(headers).containsOnlyKeys(DAY.minusDays(2), DAY);
        assertThat(headers.get(DAY)).isEqualTo(new Header(DAY, 10, START, ten.version()));
        assertThat(headers.get(DAY.minusDays(2)).count()).isZero();
        assertThat(archive().find(DAY.minusDays(2))).contains(zero);
        assertThat(archive().find(DAY.minusDays(1))).isEmpty();
        assertThat(archive().headers(DAY, DAY)).containsOnlyKeys(DAY);
    }

    @Test
    void rejectsLiveDaysDuplicateReceiptsAndIncompleteLists() {
        var archive = archive();
        var first = archive.save(day(DAY, 11), START);
        var row = first.day().filings().getFirst();
        assertThrows(IllegalArgumentException.class, () -> archive.save(day(DAY, 0), START.minusSeconds(1)));
        assertThrows(IllegalArgumentException.class, () -> archive.save(day(DAY.plusDays(1), 1), START));
        assertThrows(IllegalArgumentException.class, () -> archive.save(new MarketDay(DAY, 2, List.of(row)), START));
        assertThrows(IllegalArgumentException.class, () -> archive.save(new MarketDay(DAY, 2, List.of(row, row)), START));
        assertThat(archive.find(DAY)).contains(first);
    }

    @Test
    void retainsVersionOnlyWhileOrderAndContentsMatchAndIgnoresSlowOlderResults() {
        var previous = archive().save(day(DAY, 401), START);
        var same = archive().save(previous.day(), START.plusSeconds(1));
        assertThat(same.version()).isEqualTo(previous.version());
        assertThat(same.checkedAt()).isEqualTo(START.plusSeconds(1));
        var reordered = new MarketDay(DAY, 401, previous.day().filings().reversed());
        var newer = archive().save(reordered, START.plusSeconds(5));
        assertThat(newer.version()).isNotEqualTo(previous.version());
        assertThat(archive().save(day(DAY, 0), START.plusSeconds(3))).isEqualTo(newer);
        assertThat(archive().save(previous.day(), newer.checkedAt())).isEqualTo(newer);
        assertThat(archive().find(DAY)).contains(newer);
        assertThat(archive().save(day(DAY, 0), START.plusSeconds(6)).day().count()).isZero();
        assertThat(archive().find(DAY).orElseThrow().day().filings()).isEmpty();
    }

    @Test
    void laterChunkConflictRollsBackHeaderAndAllPreviousChunks() {
        var previous = archive().save(day(DAY, 11), START);
        var other = archive().save(day(DAY.minusDays(1), 1), START);
        var rows = new ArrayList<>(day(DAY, 200).filings());
        rows.add(other.day().filings().getFirst()); // already belongs to another day
        var conflict = new MarketDay(DAY, 201, rows);
        assertThrows(DataAccessException.class, () -> archive().save(conflict, START.plusSeconds(1)));
        assertThat(archive().find(DAY)).contains(previous);
        assertThat(archive().find(DAY.minusDays(1))).contains(other);
        assertThrows(DataAccessException.class, () -> archive().save(
                new MarketDay(DAY.minusDays(2), 1, other.day().filings()), START));
        assertThat(archive().find(DAY.minusDays(2))).isEmpty();
    }

    @Test
    void concurrentFirstPublishersKeepTheNewerCompleteDay() throws Exception {
        var start = new CountDownLatch(1);
        try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
            var older = pool.submit(() -> {
                start.await();
                return archive().save(day(DAY, 401), START);
            });
            var newer = pool.submit(() -> {
                start.await();
                return archive().save(day(DAY, 101), START.plusSeconds(1));
            });
            start.countDown();
            older.get(10, TimeUnit.SECONDS);
            var expected = newer.get(10, TimeUnit.SECONDS);
            assertThat(expected.day()).isEqualTo(day(DAY, 101));
            assertThat(archive().find(DAY)).contains(expected);
        }
    }

    @Test
    void freshControllersReadPageTwoAndActivityOfflineAndSeeReorderedVersions() {
        var saved = archive().save(day(DAY, 101), START);
        var offline = mock(DartCalendarClient.class);
        var env = new MockEnvironment();
        var timeout = Duration.ofSeconds(3);
        var first = new DisclosureDayController(offline, env, CLOCK, timeout, archive()).day(DAY, 1, true, null);
        assertThat(first.preview()).isEqualTo(saved.day().filings().subList(10, 13));
        var fresh = new DisclosureDayController(offline, env, CLOCK, timeout, archive());
        var next = fresh.day(DAY, 2, true, first.version());
        assertThat(next.skipped()).isEqualTo(3);
        assertThat(next.filings()).isEqualTo(saved.day().filings().subList(13, 20));
        var activity = new MarketActivityController(offline, env, CLOCK, timeout, archive());
        try {
            assertThat(activity.activity(DAY, 1).days()).containsExactly(new MarketActivityController.Day(DAY, 101));
            var reordered = new MarketDay(DAY, 101, saved.day().filings().reversed());
            archive().save(reordered, START.plusSeconds(1));
            var replacement = fresh.day(DAY, 2, true, first.version());
            assertThat(replacement.skipped()).isZero();
            assertThat(replacement.filings()).isEqualTo(reordered.filings().subList(10, 20));
            archive().save(day(DAY, 11), START.plusSeconds(2));
            assertThat(activity.activity(DAY, 1).days()).containsExactly(new MarketActivityController.Day(DAY, 11));
            assertThat(fresh.day(DAY, 2).filings()).hasSize(1);
        } finally {
            activity.close();
        }
        verifyNoInteractions(offline);
    }
}
