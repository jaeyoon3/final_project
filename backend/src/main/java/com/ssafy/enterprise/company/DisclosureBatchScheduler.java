package com.ssafy.enterprise.company;

import jakarta.annotation.PreDestroy;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.Clock;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Function;
import java.util.stream.Collectors;
import javax.sql.DataSource;
import org.springframework.batch.core.BatchStatus;
import org.springframework.batch.core.job.Job;
import org.springframework.batch.core.job.JobExecution;
import org.springframework.batch.core.job.parameters.JobParametersBuilder;
import org.springframework.batch.core.launch.JobOperator;
import org.springframework.batch.core.repository.JobRepository;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;

import static com.ssafy.enterprise.company.DisclosureBatchConfiguration.ZONE;

final class DisclosureBatchScheduler {
    private static final System.Logger LOG = System.getLogger(DisclosureBatchScheduler.class.getName());
    private static final String LOCK = "CONCAT('disclosure:', LEFT(DATABASE(), 50))";
    private final Map<String, Job> jobs;
    private final JobRepository repository;
    private final JobOperator operator;
    private final DataSource database;
    private final Clock clock;
    private final ExecutorService worker = Executors.newSingleThreadExecutor(
            Thread.ofVirtual().name("disclosure-batch").factory());

    DisclosureBatchScheduler(List<Job> jobs, JobRepository repository, JobOperator operator,
                             DataSource database, Clock clock) {
        this.jobs = jobs.stream().collect(Collectors.toMap(Job::getName, Function.identity()));
        this.repository = repository;
        this.operator = operator;
        this.database = database;
        this.clock = clock;
    }

    enum Run {
        STARTUP("DisclosureRecoveryJob"), DAILY("DailyDisclosureJob"),
        WEEKLY("WeeklyReconciliationJob"), COMPANY("CompanyReportJob"), RETRY("DisclosureRecoveryJob");
        final String job;
        Run(String job) { this.job = job; }
    }

    @EventListener(ApplicationReadyEvent.class)
    void onReady() { submit(Run.STARTUP); }

    @Scheduled(cron = "0 0 1 * * *", zone = ZONE)
    void daily() { submit(Run.DAILY); }

    @Scheduled(cron = "0 0 2 * * SUN", zone = ZONE)
    void weekly() { submit(Run.WEEKLY); }

    @Scheduled(cron = "0 30,50 2 * * SUN", zone = ZONE)
    @Scheduled(cron = "0 10,30,50 3 * * SUN", zone = ZONE)
    @Scheduled(cron = "0 10 4 * * SUN", zone = ZONE)
    void company() { submit(Run.COMPANY); }

    @Scheduled(cron = "0 30 4 * * SUN", zone = ZONE)
    void retry() { submit(Run.RETRY); }

    private void submit(Run run) {
        // Record the trigger time before waiting for the previous slot to release the worker.
        var scheduled = ZonedDateTime.now(clock);
        worker.execute(() -> {
            try {
                var execution = execute(run, scheduled);
                if (execution != null) LOG.log(System.Logger.Level.INFO, "{0} #{1} {2}",
                        run.job, execution.getId(), execution.getStatus());
            } catch (Exception ex) {
                LOG.log(System.Logger.Level.ERROR, "{0} 시작 실패 ({1})", run.job, ex.getClass().getSimpleName());
            }
        });
    }

    static int shard(ZonedDateTime scheduled) {
        int minutes = scheduled.getHour() * 60 + scheduled.getMinute() - 150;
        if (minutes < 0 || minutes >= 120 || minutes % 20 != 0)
            throw new IllegalArgumentException("기업 비교 실행 시각을 확인하세요.");
        return minutes / 20;
    }

    JobExecution execute(Run run, ZonedDateTime scheduled) throws Exception {
        // MySQL named locks are session scoped. No transaction or row locks span a network call.
        try (var connection = database.getConnection()) {
            if (!lockQuery(connection, "GET_LOCK(" + LOCK + ", 0)")) {
                LOG.log(System.Logger.Level.WARNING, "{0} 생략 (다른 수집 실행 중)", run.job);
                return null;
            }
            try {
                return launch(run, scheduled);
            } finally {
                lockQuery(connection, "RELEASE_LOCK(" + LOCK + ")");
            }
        }
    }

    private boolean lockQuery(Connection connection, String expression) throws SQLException {
        try (var statement = connection.prepareStatement("SELECT " + expression);
             var result = statement.executeQuery()) {
            return result.next() && result.getInt(1) == 1;
        }
    }

    private JobExecution launch(Run run, ZonedDateTime scheduled) throws Exception {
        var job = jobs.get(run.job);
        var start = scheduled.withSecond(0).withNano(0);
        var deadline = switch (run) {
            case COMPANY -> start.plusMinutes(20);
            case WEEKLY, RETRY, STARTUP -> start.plusMinutes(30);
            case DAILY -> start.plusHours(1);
        };
        var params = new JobParametersBuilder()
                .addString("kind", run.name().toLowerCase(java.util.Locale.ROOT))
                .addLocalDate("through", start.toLocalDate().minusDays(1))
                .addLong("deadline", deadline.toEpochSecond(), false);
        if (run == Run.COMPANY) params.addLong("shard", (long) shard(start));
        if (run == Run.STARTUP) {
            // With the global lock held, another live scheduler cannot own these interrupted executions.
            for (var name : List.of(Run.DAILY.job, Run.WEEKLY.job, Run.COMPANY.job, Run.STARTUP.job))
                for (var execution : repository.findRunningJobExecutions(name)) operator.recover(execution);
            boolean first = repository.getLastJobInstance(job.getName()) == null;
            params.addString("activation", first ? "first" : "resume", false)
                    .addString("boot", UUID.randomUUID().toString());
        }
        var parameters = params.toJobParameters();
        var last = repository.getLastJobExecution(job.getName(), parameters);
        if (last != null && last.getStatus() == BatchStatus.COMPLETED) return null;
        if (last != null && last.isRunning()) operator.recover(last);
        return operator.start(job, parameters);
    }

    @PreDestroy
    void stop() {
        worker.shutdownNow();
    }
}
