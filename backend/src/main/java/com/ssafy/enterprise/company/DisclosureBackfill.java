package com.ssafy.enterprise.company;

import com.ssafy.enterprise.company.DartCalendarClient.MarketDay;
import java.io.IOException;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

// One pass starts at yesterday in Seoul. A committed day, including an empty day,
// is its own checkpoint. Never infer completion from the oldest date alone.
final class DisclosureBackfill {
    record Input(MarketDay day, Instant checkedAt) {}
    @FunctionalInterface
    interface Seed { Optional<Input> read(LocalDate date); }
    record Plan(LocalDate from, int maxDays, int maxRequests, boolean refresh) {
        Plan {
            if (maxDays < 1 || maxRequests < 1) throw new IllegalArgumentException();
        }
    }
    enum State { COMPLETE, DAY_LIMIT, REQUEST_LIMIT, DART_LIMIT, INTERRUPTED, SOURCE_ERROR, STORE_ERROR }
    record Result(State state, LocalDate next, int days, int seeded, int requests) {}
    private static final class BudgetReached extends IOException {}
    private static final System.Logger LOG = System.getLogger(DisclosureBackfill.class.getName());
    private final DisclosureDayArchive archive;
    private final DartCalendarClient dart;
    private final Clock clock;

    DisclosureBackfill(DisclosureDayArchive archive, DartCalendarClient dart, Clock clock) {
        this.archive = archive;
        this.dart = dart;
        this.clock = clock;
    }

    Result run(Plan plan, String key, Seed seed) {
        return run(plan, key, seed, LocalDate.now(clock).minusDays(1));
    }

    // Scheduled work uses the same validation and atomic save for one closed day at a time.
    Result run(Plan plan, String key, Seed seed, LocalDate last) {
        if (plan.from().isAfter(last) || !last.isBefore(LocalDate.now(clock))) throw new IllegalArgumentException();
        Map<LocalDate, DisclosureDayArchive.Header> existing;
        try {
            existing = plan.refresh() ? Map.of() : archive.headers(plan.from(), last);
        } catch (RuntimeException unavailable) {
            return new Result(State.STORE_ERROR, last, 0, 0, 0);
        }
        var budget = new java.util.concurrent.atomic.AtomicInteger();
        var collector = new DisclosureDayCollector(dart, () -> {
            if (budget.get() >= plan.maxRequests()) throw new BudgetReached();
            budget.incrementAndGet();
        });
        int days = 0, seeded = 0;
        for (var date = last; !date.isBefore(plan.from()); date = date.minusDays(1)) {
            if (!plan.refresh() && existing.containsKey(date)) continue;
            if (days == plan.maxDays()) return new Result(State.DAY_LIMIT, date, days, seeded, budget.get());
            if (Thread.currentThread().isInterrupted()) return new Result(State.INTERRUPTED, date, days, seeded, budget.get());
            // A visitor may have completed a missing date while we were collecting newer days.
            try {
                if (!plan.refresh() && !date.equals(last) && archive.headers(date, date).containsKey(date)) continue;
            } catch (RuntimeException unavailable) {
                return new Result(State.STORE_ERROR, date, days, seeded, budget.get());
            }
            var cached = plan.refresh() ? Optional.<Input>empty() : seed.read(date);
            Input input;
            try {
                input = cached.isPresent() ? cached.get() : request(collector, key, date);
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                return new Result(State.INTERRUPTED, date, days, seeded, budget.get());
            } catch (Exception ex) {
                var cause = ex instanceof java.util.concurrent.ExecutionException ? ex.getCause() : ex;
                var state = cause instanceof BudgetReached ? State.REQUEST_LIMIT :
                        cause instanceof DartCalendarClient.QuotaExceeded ? State.DART_LIMIT : State.SOURCE_ERROR;
                return new Result(state, date, days, seeded, budget.get());
            }
            try {
                if (!date.equals(input.day().date())) throw new IllegalArgumentException();
                var saved = archive.save(input.day(), input.checkedAt());
                if (cached.isPresent()) seeded++;
                days++;
                LOG.log(System.Logger.Level.INFO, "공시 보관 완료 " + date + " rows=" + saved.day().count()
                        + " days=" + days + " seeded=" + seeded + " requests=" + budget.get());
            } catch (RuntimeException failure) {
                LOG.log(System.Logger.Level.ERROR, "공시 저장 실패 " + date + " " + failure.getClass().getSimpleName());
                return new Result(State.STORE_ERROR, date, days, seeded, budget.get());
            }
        }
        return new Result(State.COMPLETE, null, days, seeded, budget.get());
    }

    private Input request(DisclosureDayCollector collector, String key, LocalDate date)
            throws InterruptedException, TimeoutException, java.util.concurrent.ExecutionException {
        var start = clock.instant();
        var task = new FutureTask<>(() -> collector.collect(key, date, false));
        Thread.startVirtualThread(task);
        try {
            return new Input(task.get(120, TimeUnit.SECONDS), start);
        } finally {
            task.cancel(true);
        }
    }
}
