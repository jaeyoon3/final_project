package com.ssafy.enterprise.company;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.batch.core.job.Job;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.scheduling.support.CronExpression;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;

class DisclosureBatchScheduleTests {
    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    private static final LocalDate SUNDAY = LocalDate.of(2026, 12, 27);

    @Test
    void defaultStartupDoesNotRequireARepositoryOrDart() {
        try (var context = new AnnotationConfigApplicationContext()) {
            context.setEnvironment(new MockEnvironment());
            context.register(DisclosureBatchConfiguration.class);
            context.refresh();
            assertTrue(context.getBeansOfType(Job.class).isEmpty());
            assertTrue(context.getBeansOfType(DisclosureBatchScheduler.class).isEmpty());
        }
    }

    @Test
    void rejectsMissingKeyAndConflictingInitialImportAndBadLimits() {
        var env = new MockEnvironment();
        assertThrows(IllegalArgumentException.class, () -> work(env));
        env.withProperty("OPENDART_API_KEY", "fixture").withProperty("disclosure.backfill.enabled", "true");
        assertThrows(IllegalArgumentException.class, () -> work(env));
        env.withProperty("disclosure.backfill.enabled", "false").withProperty("disclosure.batch.days", "8");
        assertThrows(IllegalArgumentException.class, () -> work(env));
        env.withProperty("disclosure.batch.days", "30").withProperty("disclosure.batch.requests", "0");
        assertThrows(IllegalArgumentException.class, () -> work(env));
        env.withProperty("disclosure.batch.requests", "500").withProperty("disclosure.batch.companies", "0");
        assertThrows(IllegalArgumentException.class, () -> work(env));
    }

    private DisclosureBatchWork work(MockEnvironment env) {
        return new DisclosureBatchWork(mock(DisclosureDayArchive.class), mock(DartCalendarClient.class),
                mock(DisclosureCompanyWork.class), env, Clock.system(SEOUL));
    }

    @Test
    void dailyRunsEveryDayWeeklySlotsRunOnlyOnSundayInKorea() throws Exception {
        assertEquals(List.of("01:00"), triggers("daily", SUNDAY.minusDays(1)));
        assertEquals(List.of("01:00"), triggers("daily", SUNDAY));
        assertEquals(List.of("02:00"), triggers("weekly", SUNDAY));
        assertEquals(List.of("04:30"), triggers("retry", SUNDAY));
        for (String name : List.of("weekly", "company", "retry"))
            assertTrue(triggers(name, SUNDAY.plusDays(1)).isEmpty());
    }

    @Test
    void sixDistinctCompanySlotsAndNoStartsAtOrAfterRetry() throws Exception {
        var times = triggers("company", SUNDAY);
        assertEquals(List.of("02:30", "02:50", "03:10", "03:30", "03:50", "04:10"), times);
        for (int i = 0; i < times.size(); i++) {
            var slot = SUNDAY.atTime(java.time.LocalTime.parse(times.get(i))).atZone(SEOUL);
            assertEquals(i, DisclosureBatchScheduler.shard(slot));
        }
        assertThrows(IllegalArgumentException.class, () ->
                DisclosureBatchScheduler.shard(SUNDAY.atTime(4, 30).atZone(SEOUL)));
    }

    private List<String> triggers(String method, LocalDate day) throws Exception {
        var schedules = DisclosureBatchScheduler.class.getDeclaredMethod(method).getAnnotationsByType(Scheduled.class);
        return Arrays.stream(schedules).flatMap(schedule -> {
            assertEquals("Asia/Seoul", schedule.zone());
            var cron = CronExpression.parse(schedule.cron());
            var start = day.atStartOfDay(SEOUL);
            return java.util.stream.Stream.iterate(cron.next(start.minusSeconds(1)),
                    time -> time != null && time.isBefore(start.plusDays(1)), cron::next);
        }).map(time -> time.toLocalTime().toString()).sorted().toList();
    }
}
