package com.ssafy.enterprise.company;

import java.io.IOException;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.UUID;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import tools.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class CompanyRefreshService {
    // Owners normally finish the provider call within 30 seconds. The lease also covers ZIP validation and DB commit.
    private static final Duration LEASE = Duration.ofSeconds(60);
    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");

    enum Action { MISSING, CACHED, COMPLETED, JOIN, FETCH }
    record Claim(Action action, String token, String corpCode) {}

    private final CompanyRefreshMapper refresh;
    private final DartReportMapper reports;
    private final DartReportClient client;
    private final CompanyDetailService details;
    private final ObjectMapper json;
    private final TransactionTemplate transactions;
    private final Duration cacheTtl;
    private final Semaphore capacity;

    CompanyRefreshService(CompanyRefreshMapper refresh, DartReportMapper reports, DartReportClient client,
                          CompanyDetailService details, ObjectMapper json, TransactionTemplate transactions,
                          @Value("${company.refresh.cache-ttl:PT24H}") Duration cacheTtl,
                          @Value("${company.refresh.max-concurrent:4}") int maxConcurrent) {
        if (cacheTtl.isNegative() || maxConcurrent < 1) {
            throw new IllegalArgumentException("공시 갱신 캐시 기간 또는 동시 조회 수를 확인하세요.");
        }
        this.refresh = refresh;
        this.reports = reports;
        this.client = client;
        this.details = details;
        this.json = json;
        this.transactions = transactions;
        this.cacheTtl = cacheTtl;
        this.capacity = new Semaphore(maxConcurrent);
    }

    public CompanyDetailService.Detail refresh(long id) {
        return refresh(id, false);
    }

    /** A completed company selection checks listing metadata, including when the verification cache is warm. */
    public CompanyDetailService.Detail refreshOnSelection(long id) {
        return refresh(id, true);
    }

    private CompanyDetailService.Detail refresh(long id, boolean onSelection) {
        LocalDateTime entered = LocalDateTime.now(SEOUL);
        try (var slot = new SupplierSlot()) {
            var claim = transactions.execute(tx -> claim(id, entered, slot, onSelection));
            return switch (claim.action()) {
                case MISSING -> null;
                case CACHED -> details.detail(id).cached();
                case COMPLETED -> details.detail(id);
                case JOIN -> awaitOwner(id, claim.token());
                case FETCH -> fetchAndPublish(id, claim, onSelection);
            };
        }
    }

    private Claim claim(long id, LocalDateTime entered, SupplierSlot slot, boolean onSelection) {
        var company = refresh.lockCompany(id);
        if (company == null) return new Claim(Action.MISSING, null, null);

        var state = refresh.state(id);
        var now = LocalDateTime.now(SEOUL);
        if (state != null) {
            if (state.activeToken() != null && state.claimedAt().plus(LEASE).isAfter(now)) {
                return new Claim(Action.JOIN, state.activeToken(), null);
            }
            // Another caller may have finished while this request was acquiring the row lock.
            if (state.lastCheckedAt() != null && !state.lastCheckedAt().isBefore(entered)) {
                return new Claim(Action.COMPLETED, null, null);
            }
            if (!onSelection && !"FAILED".equals(state.lastStatus()) && state.lastSuccessfulAt() != null
                    && state.lastSuccessfulAt().plus(cacheTtl).isAfter(now)) {
                return new Claim(Action.CACHED, null, null);
            }
        }
        slot.reserve();
        String token = UUID.randomUUID().toString();
        refresh.claim(id, token, now);
        return new Claim(Action.FETCH, token, company.corpCode());
    }

    private CompanyDetailService.Detail fetchAndPublish(long id, Claim owner, boolean onSelection) {
        var previous = reports.latestStored(id);
        DartReportClient.Check check;
        String priorPassages = null;
        try {
            check = client.checkPeriodic(id, owner.corpCode(), previous, !onSelection);
            if (check.latest() != null && previous != null && !previous.hasPassages()
                    && (check.downloaded() == null || !previous.receipt().equals(check.latest().receipt()))) {
                // Backfill already-stored originals from before comparison was introduced, without an upstream call.
                String xml = reports.original(id, previous.sourceId());
                if (xml == null) throw new IOException("이전 공시 원문을 확인할 수 없습니다.");
                priorPassages = json.writeValueAsString(DartReportXml.storedComparisonPassages(xml));
            }
        } catch (IOException unavailable) {
            String code = unavailable instanceof DartReportClient.Failure upstream ? upstream.code() : "DART_INVALID_RESPONSE";
            return transactions.execute(tx -> finish(id, owner.token(), previous, null, null, code));
        }
        try {
            String passages = priorPassages;
            return transactions.execute(tx -> finish(id, owner.token(), previous, check, passages, null));
        } catch (IllegalStateException invalidReport) {
            // The write and its verification rolled back together. Commit only the failed-attempt marker.
            return transactions.execute(tx -> finish(id, owner.token(), previous, null, null, "DART_INTEGRITY_ERROR"));
        }
    }

    private CompanyDetailService.Detail finish(long id, String token, DartReportMapper.Head previous,
                                               DartReportClient.Check check, String priorPassages, String errorCode) {
        if (refresh.lockCompany(id) == null) return null;
        var state = refresh.state(id);
        // A new owner can take over after a crashed or expired lease. Late results cannot overwrite its work.
        if (state == null || !token.equals(state.activeToken())) return details.detail(id);

        String result = "FAILED";
        if (errorCode == null) {
            result = "UNCHANGED";
            if (check.latest() != null) result = saveCheck(id, previous, check, priorPassages);
        }
        LocalDateTime checked = LocalDateTime.now(SEOUL);
        refresh.finish(id, token, result, checked, errorCode);
        if (errorCode == null) refresh.markCollected(id, checked);
        return details.detail(id);
    }

    private String saveCheck(long id, DartReportMapper.Head previous, DartReportClient.Check check, String priorPassages) {
        var entry = check.latest();
        if (priorPassages != null) reports.addPassages(id, previous.sourceId(), priorPassages);
        boolean same = previous != null && previous.receipt().equals(entry.receipt());
        long currentId = check.downloaded() != null
                ? reports.saveVerified(check.downloaded()).sourceId() : previous.sourceId();
        if (same && previous.basis() != null) return "UNCHANGED";
        // First publication is the baseline. On a new receipt, compare to the last locally retained successful report.
        Long previousId = previous == null || same ? null : previous.sourceId();
        String basis = "NONE";
        if (previousId != null) {
            boolean amendment = entry.title().replace(" ", "").startsWith("[기재정정]")
                    && entry.period() != null && entry.period().equals(DartReportClient.period(previous.title()))
                    && entry.subtype().equals(DartReportClient.subtype(previous.title()));
            basis = amendment ? "AMENDMENT" : "PREVIOUS_SAVED_FILING";
        }
        reports.linkPrevious(id, currentId, previousId, basis);
        return same ? "UNCHANGED" : "UPDATED";
    }

    private CompanyDetailService.Detail awaitOwner(long id, String token) {
        long deadline = System.nanoTime() + LEASE.toNanos();
        while (System.nanoTime() < deadline) {
            var state = refresh.state(id);
            if (state == null || !token.equals(state.activeToken())) return details.detail(id);
            try {
                TimeUnit.MILLISECONDS.sleep(150);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                throw new PendingRefresh();
            }
        }
        throw new PendingRefresh();
    }

    private final class SupplierSlot implements AutoCloseable {
        private boolean reserved;

        void reserve() {
            reserved = capacity.tryAcquire();
            if (!reserved) throw new RateLimited();
        }

        @Override public void close() {
            if (reserved) capacity.release();
        }
    }

    static final class RateLimited extends RuntimeException {}
    static final class PendingRefresh extends RuntimeException {}
}
