package com.ssafy.enterprise.company;

import io.swagger.v3.oas.annotations.media.Schema;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.ObjectMapper;

@Service
public class FinancialComparisonService {
    @Schema(name = "CompanyFinancialView")
    public record View(long companyId, String refreshStatus, String refreshErrorCode, Long snapshotId,
                       OffsetDateTime checkedAt, FinancialComparison comparison) {}

    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    private final FinancialComparisonMapper mapper;
    private final DartReportClient dart;
    private final ObjectMapper json;
    private final TransactionTemplate transactions;

    FinancialComparisonService(FinancialComparisonMapper mapper, DartReportClient dart, ObjectMapper json,
                               TransactionTemplate transactions) {
        this.mapper = mapper;
        this.dart = dart;
        this.json = json;
        this.transactions = transactions;
    }

    public View get(long companyId) {
        if (mapper.company(companyId) == null) return null;
        var snapshot = mapper.latest(companyId);
        return view(companyId, snapshot == null ? "NOT_CHECKED" : "SAVED", null, snapshot);
    }

    public View refresh(long companyId) {
        var company = mapper.company(companyId);
        if (company == null) return null;
        LocalDateTime at = LocalDateTime.now(SEOUL);
        var saved = mapper.latest(companyId);
        if (saved != null && saved.checkedAt().isAfter(at.minusHours(24))) {
            return view(companyId, "CACHED", null, saved);
        }
        FinancialComparison comparison;
        try {
            comparison = FinancialComparison.from(dart.financialYears(company.corpCode()));
        } catch (IOException ex) {
            String code = ex instanceof DartReportClient.Failure failure ? failure.code() : "DART_INVALID_RESPONSE";
            return view(companyId, "FAILED", code, mapper.latest(companyId));
        }
        String payload = json.writeValueAsString(comparison);
        String hash = DartReportXml.sha256(payload.getBytes(StandardCharsets.UTF_8));
        return transactions.execute(tx -> {
            // A slow, older check cannot supersede a newer successful snapshot.
            if (mapper.lockCompany(companyId) == null) return null;
            var previous = mapper.latest(companyId);
            if (previous != null && !previous.checkedAt().isBefore(at)) return view(companyId, "CACHED", null, previous);
            if (previous != null) {
                var prior = json.readValue(previous.comparisonJson(), FinancialComparison.class);
                if (prior.currentYear() != null && (comparison.currentYear() == null || comparison.currentYear() < prior.currentYear())) {
                    return view(companyId, "NO_NEW_DATA", null, previous);
                }
            }
            mapper.save(companyId, hash, payload, at);
            String status = previous != null && hash.equals(previous.snapshotHash()) ? "UNCHANGED" : "UPDATED";
            return view(companyId, status, null, mapper.latest(companyId));
        });
    }

    private View view(long id, String status, String error, FinancialComparisonMapper.Snapshot snapshot) {
        if (snapshot == null) return new View(id, status, error, null, null, null);
        return new View(id, status, error, snapshot.snapshotId(), snapshot.checkedAt().atZone(SEOUL).toOffsetDateTime(),
                json.readValue(snapshot.comparisonJson(), FinancialComparison.class));
    }
}
