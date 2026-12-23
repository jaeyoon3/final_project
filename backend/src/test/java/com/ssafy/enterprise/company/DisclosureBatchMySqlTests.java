package com.ssafy.enterprise.company;

import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import javax.sql.DataSource;
import org.apache.ibatis.datasource.unpooled.UnpooledDataSource;
import org.apache.ibatis.mapping.Environment;
import org.apache.ibatis.session.Configuration;
import org.apache.ibatis.session.SqlSessionFactoryBuilder;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.mybatis.spring.SqlSessionTemplate;
import org.mybatis.spring.transaction.SpringManagedTransactionFactory;
import org.springframework.batch.core.BatchStatus;
import org.springframework.batch.core.job.parameters.JobParametersBuilder;
import org.springframework.batch.core.repository.JobRepository;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.core.io.FileSystemResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.ObjectMapper;

import static com.ssafy.enterprise.company.DisclosureBatchScheduler.Run.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@Tag("integration")
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@EnabledIfEnvironmentVariable(named = "DISCLOSURE_MYSQL_TEST_URL", matches = "jdbc:mysql:.*")
class DisclosureBatchMySqlTests {
    private static final LocalDate SUNDAY = LocalDate.of(2026, 12, 27);
    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    private final AtomicInteger calls = new AtomicInteger();
    private final DisclosureCompanyWork companies = mock(DisclosureCompanyWork.class);
    private final DartCalendarClient dart = new DartCalendarClient(new ObjectMapper()) {
        @Override byte[] read(URI uri) throws IOException {
            if (calls.incrementAndGet() == 1) throw new IOException("fixture-no-provider");
            return "{\"status\":\"013\"}".getBytes(StandardCharsets.UTF_8);
        }
    };
    private DataSource db;
    private JdbcTemplate jdbc;
    private boolean installed;

    @BeforeAll
    void install() {
        db = new UnpooledDataSource("com.mysql.cj.jdbc.Driver", System.getenv("DISCLOSURE_MYSQL_TEST_URL"),
                System.getenv().getOrDefault("GUIDE_MYSQL_TEST_USERNAME", "root"),
                System.getenv().getOrDefault("GUIDE_MYSQL_TEST_PASSWORD", ""));
        jdbc = new JdbcTemplate(db);
        assertEquals("career_disclosure_test", jdbc.queryForObject("SELECT DATABASE()", String.class));
        assertTrue(jdbc.queryForList("SHOW TABLES").isEmpty());
        new ResourceDatabasePopulator(new FileSystemResource("db/011-disclosure-days.sql"),
                new FileSystemResource("db/014-disclosure-batch.sql")).execute(db);
        installed = true;
    }

    private AnnotationConfigApplicationContext context(int hour, int minute) {
        var clock = Clock.fixed(SUNDAY.atTime(hour, minute).atZone(SEOUL).toInstant(), SEOUL);
        var env = new MockEnvironment().withProperty("disclosure.batch.enabled", "true")
                .withProperty("disclosure.batch.days", "9").withProperty("OPENDART_API_KEY", "fixture-no-provider");
        var config = new Configuration(new Environment("test", new SpringManagedTransactionFactory(), db));
        config.addMapper(DisclosureDayMapper.class);
        var mapper = new SqlSessionTemplate(new SqlSessionFactoryBuilder().build(config)).getMapper(DisclosureDayMapper.class);
        var tx = new DataSourceTransactionManager(db);
        var context = new AnnotationConfigApplicationContext();
        context.setEnvironment(env);
        context.registerBean("dataSource", DataSource.class, () -> db);
        context.registerBean("transactionManager", DataSourceTransactionManager.class, () -> tx);
        context.registerBean("jdbcTemplate", JdbcTemplate.class, () -> jdbc);
        context.registerBean(DisclosureDayArchive.class, () -> new DisclosureDayArchive(mapper, new TransactionTemplate(tx)));
        context.registerBean(DisclosureCompanyWork.class, () -> companies);
        context.registerBean(DartCalendarClient.class, () -> dart);
        context.registerBean(DisclosureBatchConfiguration.class, () -> new DisclosureBatchConfiguration(clock));
        context.refresh();
        return context;
    }

    @Test
    void retrySameInstanceAfterFailureSkipDuplicatesAndResumeOnNextBoot() throws Exception {
        var daily = SUNDAY.atTime(1, 0).atZone(SEOUL);
        try (var first = context(1, 0)) {
            var scheduler = first.getBean(DisclosureBatchScheduler.class);
            var failed = scheduler.execute(DAILY, daily);
            assertEquals(BatchStatus.FAILED, failed.getStatus());
            assertEquals(0, count("disclosure_days"));
            var ok = scheduler.execute(DAILY, daily);
            assertEquals(BatchStatus.COMPLETED, ok.getStatus());
            assertEquals(failed.getJobInstanceId(), ok.getJobInstanceId());
            assertNull(scheduler.execute(DAILY, daily));
            assertEquals(2, count("BATCH_JOB_EXECUTION"));
            assertEquals(1, count("BATCH_JOB_INSTANCE"));
            assertEquals(1, count("disclosure_days"));
            assertEquals(2, calls.get());
        }
        try (var second = context(2, 0)) {
            var scheduler = second.getBean(DisclosureBatchScheduler.class);
            assertNull(scheduler.execute(DAILY, daily));
            assertEquals(BatchStatus.COMPLETED, scheduler.execute(WEEKLY, daily.plusHours(1)).getStatus());
            assertEquals(9, count("disclosure_days"));
            assertEquals(10, calls.get(), "Saturday used the committed daily snapshot");
            assertEquals(BatchStatus.COMPLETED, scheduler.execute(COMPANY, daily.plusMinutes(90)).getStatus());
            verify(companies).process(eq(SUNDAY.minusDays(1)), eq(0), eq(daily.plusMinutes(110).toInstant()), eq(100));
            assertNull(scheduler.execute(COMPANY, daily.plusMinutes(90)));
            // Simulate a process killed after committing STARTED but before it could close the step.
            var repo = second.getBean(JobRepository.class);
            var orphan = repo.createJobExecution("CompanyReportJob",
                    new JobParametersBuilder().addString("interrupted", "fixture").toJobParameters());
            orphan.setStatus(BatchStatus.STARTED);
            repo.update(orphan);
            var interrupted = repo.createStepExecution("compareCompanyReports", orphan);
            interrupted.setStatus(BatchStatus.STARTED);
            repo.update(interrupted);
            assertEquals(BatchStatus.COMPLETED, scheduler.execute(STARTUP, daily.plusHours(1)).getStatus());
            verify(companies, never()).process(any(), eq(-1), any(), anyInt());
            assertEquals("FAILED", jdbc.queryForObject(
                    "SELECT STATUS FROM BATCH_JOB_EXECUTION WHERE JOB_EXECUTION_ID=?", String.class, orphan.getId()));
            assertEquals("FAILED", jdbc.queryForObject(
                    "SELECT STATUS FROM BATCH_STEP_EXECUTION WHERE STEP_EXECUTION_ID=?", String.class, interrupted.getId()));
            assertEquals(10, calls.get());
        }
        jdbc.update("DELETE FROM disclosure_days WHERE receipt_date = ?", SUNDAY.minusDays(2));
        try (var third = context(4, 30)) {
            var scheduler = third.getBean(DisclosureBatchScheduler.class);
            assertEquals(BatchStatus.COMPLETED, scheduler.execute(RETRY, daily.plusMinutes(210)).getStatus());
            assertEquals(11, calls.get());
            assertEquals(9, count("disclosure_days"));
            assertEquals(9, count("BATCH_STEP_EXECUTION"));
            assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM BATCH_JOB_EXECUTION WHERE STATUS='STARTED'", Integer.class));
            assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM BATCH_JOB_EXECUTION_PARAMS "
                    + "WHERE PARAMETER_VALUE LIKE '%fixture-no-provider%'", Integer.class));
            assertNotNull(third.getBean(JobRepository.class).getLastJobInstance("DailyDisclosureJob"));
        }
    }

    @Test
    void anotherWorkerHoldingTheDatabaseLockPreventsConcurrentLaunch() throws Exception {
        try (var c = context(1, 0); var conn = db.getConnection(); var lock = conn.createStatement()) {
            try (var row = lock.executeQuery("SELECT GET_LOCK(CONCAT('disclosure:', DATABASE()), 0)")) {
                assertTrue(row.next());
                assertEquals(1, row.getInt(1));
            }
            var scheduler = c.getBean(DisclosureBatchScheduler.class);
            assertNull(scheduler.execute(DAILY, SUNDAY.atTime(1, 0).atZone(SEOUL).minusDays(1)));
        }
    }

    private int count(String table) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM " + table, Integer.class);
    }

    @AfterAll
    void removeTestTables() {
        if (!installed) return;
        for (var table : List.of("BATCH_STEP_EXECUTION_CONTEXT", "BATCH_JOB_EXECUTION_CONTEXT",
                "BATCH_JOB_EXECUTION_PARAMS", "BATCH_STEP_EXECUTION", "BATCH_JOB_EXECUTION",
                "BATCH_JOB_INSTANCE", "BATCH_STEP_EXECUTION_SEQ", "BATCH_JOB_EXECUTION_SEQ",
                "BATCH_JOB_INSTANCE_SEQ", "disclosure_day_items", "disclosure_days")) jdbc.execute("DROP TABLE " + table);
    }
}
