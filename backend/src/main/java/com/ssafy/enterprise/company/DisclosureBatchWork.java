package com.ssafy.enterprise.company;

import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.temporal.TemporalAdjusters;
import java.util.Optional;
import org.springframework.batch.core.ExitStatus;
import org.springframework.batch.core.scope.context.ChunkContext;
import org.springframework.batch.core.step.StepContribution;
import org.springframework.batch.infrastructure.repeat.RepeatStatus;
import org.springframework.core.env.Environment;

/** The identifiers and counters are public data. Never put the provider key or raw HTTP errors in Batch metadata. */
final class DisclosureBatchWork {
    private final DisclosureBackfill backfill;
    private final DisclosureDayArchive archive;
    private final DisclosureCompanyWork companies;
    private final Clock clock;
    private final String key;
    private final int lookback;
    private final int requestLimit;
    private final int companyLimit;

    DisclosureBatchWork(DisclosureDayArchive archive, DartCalendarClient dart, DisclosureCompanyWork companies,
                        Environment env, Clock clock) {
        if (env.getProperty("disclosure.backfill.enabled", Boolean.class, false))
            throw new IllegalArgumentException("정기 수집과 초기 적재는 별도 실행하세요.");
        this.archive = archive;
        this.backfill = new DisclosureBackfill(archive, dart, clock);
        this.companies = companies;
        this.clock = clock;
        this.key = env.getProperty("OPENDART_API_KEY", "").strip();
        if (key.isBlank()) throw new IllegalArgumentException("정기 수집에는 OPENDART_API_KEY 설정이 필요합니다.");
        lookback = env.getProperty("disclosure.batch.days", Integer.class, 30);
        requestLimit = env.getProperty("disclosure.batch.requests", Integer.class, 500);
        companyLimit = env.getProperty("disclosure.batch.companies", Integer.class, 100);
        if (lookback < 9 || lookback > 366 || requestLimit < 1 || companyLimit < 1)
            throw new IllegalArgumentException("복구 범위는 9~366일, 호출 및 기업 상한은 양수로 설정하세요.");
    }

    RepeatStatus collect(StepContribution contribution, ChunkContext context) {
        var params = contribution.getStepExecution().getJobExecution().getJobParameters();
        var through = params.getLocalDate("through");
        var kind = params.getString("kind");
        var deadline = Instant.ofEpochSecond(params.getLong("deadline"));
        int days = switch (kind) {
            case "daily" -> 1;
            case "weekly" -> 9;
            case "startup", "retry" -> lookback;
            default -> throw new IllegalArgumentException("Unknown archive operation");
        };
        var stored = archive.headers(through.minusDays(days - 1L), through);
        var sunday = lastSunday(through, kind);
        int requests = 0;
        int failures = 0;
        LocalDate firstFailure = null;
        for (int offset = 0; offset < days; offset++) {
            var date = through.minusDays(offset);
            if (Thread.currentThread().isInterrupted()) throw failed(date, "INTERRUPTED", requests);
            if (!clock.instant().isBefore(deadline)) throw failed(date, "TIME_LIMIT", requests);
            contribution.incrementReadCount();
            var header = stored.get(date);
            boolean refresh = header != null && !"daily".equals(kind)
                    && !"first".equals(params.getString("activation"))
                    && needsRecheck(date, header.checkedAt(), sunday);
            if (header == null || refresh) {
                if (requests >= requestLimit) throw failed(date, "REQUEST_LIMIT", requests);
                var plan = new DisclosureBackfill.Plan(date, 1, requestLimit - requests, refresh);
                var result = backfill.run(plan, key, ignored -> Optional.empty(), date);
                requests += result.requests();
                if (result.state() == DisclosureBackfill.State.SOURCE_ERROR) {
                    // One malformed page must not block older valid dates. Keep any previous snapshot.
                    if (firstFailure == null) firstFailure = date;
                    failures++;
                    continue;
                }
                if (result.state() != DisclosureBackfill.State.COMPLETE)
                    throw failed(date, result.state().name(), requests);
                contribution.incrementWriteCount(result.days());
            }
            // Also scan dates filled by an interactive request or committed just before a crash.
            companies.enqueue(date);
        }
        if (failures > 0) throw failed(firstFailure, "SOURCE_ERROR days=" + failures, requests);
        contribution.setExitStatus(ExitStatus.COMPLETED.addExitDescription(
                "through=" + through + " checked=" + days + " requests=" + requests));
        return RepeatStatus.FINISHED;
    }

    private boolean needsRecheck(LocalDate date, Instant checked, LocalDate sunday) {
        if (date.isBefore(sunday.minusDays(9)) || !date.isBefore(sunday)) return false;
        // Keep Saturday if collected after the close. Other days must have been checked after Sunday 02:00.
        var time = date.equals(sunday.minusDays(1)) ? LocalTime.MIDNIGHT : LocalTime.of(2, 0);
        return checked.isBefore(sunday.atTime(time).atZone(clock.getZone()).toInstant());
    }

    private LocalDate lastSunday(LocalDate through, String kind) {
        var sunday = through.plusDays(1).with(TemporalAdjusters.previousOrSame(DayOfWeek.SUNDAY));
        if ("startup".equals(kind) && clock.instant().isBefore(sunday.atTime(2, 0).atZone(clock.getZone()).toInstant()))
            return sunday.minusWeeks(1);
        return sunday;
    }

    private IllegalStateException failed(LocalDate date, String reason, int requests) {
        return new IllegalStateException(reason + " date=" + date + " requests=" + requests);
    }

    RepeatStatus compare(StepContribution contribution, ChunkContext context) {
        var params = contribution.getStepExecution().getJobExecution().getJobParameters();
        var through = params.getLocalDate("through");
        var kind = params.getString("kind");
        var deadline = Instant.ofEpochSecond(params.getLong("deadline"));
        if ("startup".equals(kind)) {
            // First opt-in fills the queue only. Later starts resume work due by the previous Sunday.
            if ("first".equals(params.getString("activation"))) return RepeatStatus.FINISHED;
            var sunday = lastSunday(through, kind);
            if (clock.instant().isBefore(sunday.atTime(5, 0).atZone(clock.getZone()).toInstant()))
                sunday = sunday.minusWeeks(1);
            through = sunday.minusDays(1);
        }
        if (!clock.instant().isBefore(deadline)) throw failed(through, "TIME_LIMIT", 0);
        int shard = params.getLong("shard", -1L).intValue();
        int count = companies.process(through, shard, deadline, companyLimit);
        contribution.incrementWriteCount(count);
        contribution.setExitStatus(ExitStatus.COMPLETED.addExitDescription(
                "through=" + through + " shard=" + shard + " processed=" + count));
        return RepeatStatus.FINISHED;
    }
}
