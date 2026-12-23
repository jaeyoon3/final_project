package com.ssafy.enterprise.company;

import java.time.Clock;
import java.time.ZoneId;
import java.util.List;
import javax.sql.DataSource;
import org.springframework.batch.core.configuration.annotation.EnableBatchProcessing;
import org.springframework.batch.core.configuration.annotation.EnableJdbcJobRepository;
import org.springframework.batch.core.job.Job;
import org.springframework.batch.core.job.builder.JobBuilder;
import org.springframework.batch.core.launch.JobOperator;
import org.springframework.batch.core.repository.JobRepository;
import org.springframework.batch.core.step.builder.StepBuilder;
import org.springframework.batch.core.step.tasklet.Tasklet;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.core.task.SyncTaskExecutor;
import org.springframework.scheduling.annotation.EnableScheduling;

@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(name = "disclosure.batch.enabled", havingValue = "true")
@EnableScheduling
@EnableBatchProcessing(taskExecutorRef = "disclosureJobExecutor")
@EnableJdbcJobRepository
class DisclosureBatchConfiguration {
    static final String ZONE = "Asia/Seoul";
    private final Clock clock;

    DisclosureBatchConfiguration() { this(Clock.system(ZoneId.of(ZONE))); }
    DisclosureBatchConfiguration(Clock clock) { this.clock = clock; }

    // Keep the JobOperator synchronous on the dedicated worker so its database lock
    // covers the entire execution, not just the submission of an asynchronous task.
    @Bean(defaultCandidate = false)
    SyncTaskExecutor disclosureJobExecutor() {
        return new SyncTaskExecutor();
    }

    @Bean
    DisclosureBatchWork disclosureBatchWork(DisclosureDayArchive archive, DartCalendarClient dart,
                                             DisclosureCompanyWork companies, Environment env) {
        return new DisclosureBatchWork(archive, dart, companies, env, clock);
    }

    @Bean
    Job dailyDisclosureJob(JobRepository repository, DisclosureBatchWork work) {
        return job(repository, "DailyDisclosureJob", "archiveYesterday", work::collect);
    }

    @Bean
    Job weeklyReconciliationJob(JobRepository repository, DisclosureBatchWork work) {
        return job(repository, "WeeklyReconciliationJob", "recheckRecentDays", work::collect);
    }

    @Bean
    Job companyReportJob(JobRepository repository, DisclosureBatchWork work) {
        return job(repository, "CompanyReportJob", "compareCompanyReports", work::compare);
    }

    @Bean
    Job disclosureRecoveryJob(JobRepository repository, DisclosureBatchWork work) {
        return new JobBuilder("DisclosureRecoveryJob", repository)
                .start(new StepBuilder("restoreMissingDays", repository).tasklet(work::collect).build())
                .next(new StepBuilder("resumePendingCompanies", repository).tasklet(work::compare).build())
                .build();
    }

    private Job job(JobRepository repository, String name, String step, Tasklet tasklet) {
        // No JDBC step transaction around OpenDART. The archive publishes each complete day atomically.
        return new JobBuilder(name, repository)
                .start(new StepBuilder(step, repository).tasklet(tasklet).build()).build();
    }

    @Bean
    DisclosureBatchScheduler disclosureBatchScheduler(List<Job> jobs, JobRepository repository,
                                                      JobOperator operator, DataSource db) {
        return new DisclosureBatchScheduler(jobs, repository, operator, db, clock);
    }
}
