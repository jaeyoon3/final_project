package com.ssafy.enterprise.company;

import com.ssafy.enterprise.company.DartCalendarClient.Disclosure;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

/** Closed-date, public filing work only. No application text, documents or AI calls. */
@Component
@ConditionalOnProperty(name = "disclosure.batch.enabled", havingValue = "true")
class DisclosureCompanyWork {
    private final DisclosureCompanyQueueMapper queue;
    private final DisclosureChangeController comparisons;
    private final DartCalendarClient dart;
    private final Environment environment;

    DisclosureCompanyWork(DisclosureCompanyQueueMapper queue, DisclosureChangeController comparisons,
                          DartCalendarClient dart, Environment environment) {
        this.queue = queue;
        this.comparisons = comparisons;
        this.dart = dart;
        this.environment = environment;
    }

    void enqueue(LocalDate date) {
        var triggers = queue.candidates(date).stream().filter(row -> ReportPeriod.from(row.filing()) != null).toList();
        for (int i = 0; i < triggers.size(); i += 200) {
            queue.enqueue(triggers.subList(i, Math.min(i + 200, triggers.size())));
        }
    }

    // Take a single bounded snapshot. A failed company is attempted at most once in this run.
    int process(LocalDate through, int shard, Instant deadline, int limit) {
        if (shard < -1 || shard > 5 || limit < 1) throw new IllegalArgumentException();
        int completed = 0;
        boolean failed = false;
        for (var target : queue.pending(through, shard, limit, queue.hasApplications())) {
            if (Thread.currentThread().isInterrupted()) throw new IllegalStateException("INTERRUPTED");
            if (!Instant.now().isBefore(deadline)) break;
            LocalDate start = LocalDate.of(target.year(), 1, 1);
            LocalDate end = through.getYear() == target.year() ? through : start.plusYears(1).minusDays(1);
            String claim = UUID.randomUUID().toString();
            int count = queue.claim(target.companyId(), start, end, claim);
            if (count == 0) continue;
            String status;
            try {
                var rows = calendar(target.corpCode(), start, end);
                // A delayed upstream list must not retire a trigger already present in the daily snapshot.
                var receipts = rows.stream().map(Disclosure::rceptNo).collect(Collectors.toSet());
                if (!receipts.containsAll(queue.activeReceipts(claim))) throw new IOException("Incomplete report list");
                status = comparisons.compareForBatch(target.companyId(), target.year(), rows,
                        () -> calendar(target.corpCode(), start.minusYears(1), start.minusDays(1)));
            } catch (IOException | RuntimeException failure) {
                queue.finish(claim, "RETRY");
                if (quota(failure)) throw new IllegalStateException("DART_LIMIT");
                if (Thread.currentThread().isInterrupted()) throw new IllegalStateException("INTERRUPTED");
                failed = true;
                continue;
            }
            if (queue.finish(claim, status) != count) throw new IllegalStateException("COMPANY_CLAIM_LOST");
            completed++;
        }
        if (failed) throw new IllegalStateException("COMPANY_RETRY");
        return completed;
    }

    // Never infer a whole year's candidates from a partial day archive. Ask DART for
    // regular reports only in that case, bypassing any stale interactive calendar.
    private List<Disclosure> calendar(String code, LocalDate start, LocalDate end) {
        if (queue.complete(start, end)) return queue.archived(code, start, end);
        String key = environment.getProperty("OPENDART_API_KEY", "").strip();
        if (key.isEmpty()) throw new IllegalStateException("DART_NOT_CONFIGURED");
        var task = new FutureTask<>(() -> dart.fetchRange(key, code, start, end, "A", null));
        Thread.startVirtualThread(task);
        try {
            return task.get(25, TimeUnit.SECONDS);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("INTERRUPTED");
        } catch (ExecutionException | TimeoutException ex) {
            if (ex.getCause() instanceof DartCalendarClient.QuotaExceeded quota) throw new UncheckedIOException(quota);
            throw new IllegalStateException("DART_CALENDAR_FAILED");
        } finally {
            task.cancel(true);
        }
    }

    private static boolean quota(Throwable error) {
        if (error instanceof UncheckedIOException wrapped) error = wrapped.getCause();
        return error instanceof DartCalendarClient.QuotaExceeded
                || error instanceof DartReportClient.Failure failure && "DART_020".equals(failure.code());
    }
}
