package com.ssafy.enterprise.company;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@Service
public class CompanyAnalysisService {
    public record Citation(long sourceId, String title, String sourceUrl, String rceptNo, LocalDate publishedOn,
                           String locator, String quote) {}
    @Schema(name = "CompanyAnalysisMetric")
    public record Metric(Long sourceId, long financialSnapshotId, String rceptNo, String sourceUrl, int fiscalYear,
                         String accountName, String value, String currency, String unit, String scope,
                         LocalDate periodStart, LocalDate periodEnd) {}
    public record Analysis(long companyAnalysisId, int version, LocalDate asOfDate, String summary,
                           List<Citation> sources, List<Metric> financialMetrics) {}
    record Generated(Analysis analysis, boolean created) {}

    private record Input(String promptVersion, String model, CompanyAnalysisMapper.Company company,
                         List<CompanyAnalysisMapper.Source> sources, String financialHash, List<Metric> financialMetrics) {}
    private record Claim(Input input, String hash, CompanyAnalysisMapper.Reservation reservation, String owner) {}
    private final CompanyAnalysisMapper mapper;
    private final FinancialComparisonMapper finances;
    private final ObjectMapper json;
    private final CompanyAnalysisGms gms;
    private final TransactionTemplate transactions;

    CompanyAnalysisService(CompanyAnalysisMapper mapper, FinancialComparisonMapper finances, ObjectMapper json,
                           CompanyAnalysisGms gms, TransactionTemplate transactions) {
        this.mapper = mapper;
        this.finances = finances;
        this.json = json;
        this.gms = gms;
        this.transactions = transactions;
    }

    List<CompanyAnalysisMapper.Version> versions(long id) {
        if (!mapper.exists(id)) throw CompanyAnalysisFailure.missing();
        return mapper.versions(id);
    }

    Analysis version(long id, int version) {
        String stored = mapper.version(id, version);
        if (stored == null) throw CompanyAnalysisFailure.missing();
        return json.readValue(stored, Analysis.class);
    }

    Generated generate(long id) {
        Claim claim = transactions.execute(tx -> claim(id));
        if (claim.reservation().resultJson() != null)
            return new Generated(json.readValue(claim.reservation().resultJson(), Analysis.class), false);
        try {
            var highlights = gms.select(claim.input().company().name(), claim.input().sources());
            var citations = citations(highlights, claim.input().sources());
            var saved = transactions.execute(tx -> publish(id, claim, citations));
            return new Generated(saved, true);
        } catch (RuntimeException failure) {
            transactions.executeWithoutResult(tx -> mapper.abandon(id, claim.hash(), claim.owner()));
            throw failure;
        }
    }

    private Claim claim(long id) {
        Input input = readInputs(id);
        if (input.sources().isEmpty())
            throw new CompanyAnalysisFailure(HttpStatus.UNPROCESSABLE_ENTITY, "ERR_ANALYSIS_NO_EVIDENCE",
                    "인용할 수 있는 사업보고서가 없습니다. 기업 공시를 먼저 갱신해 주세요.", false);
        byte[] bytes = json.writeValueAsBytes(input);
        String hash = DartReportXml.sha256(bytes);
        var existing = mapper.byInput(id, hash);
        String owner = UUID.randomUUID().toString();
        LocalDateTime now = now();
        if (existing != null) {
            if (existing.resultJson() != null) return new Claim(input, hash, existing, null);
            if (existing.claimedAt().isAfter(now.minusSeconds(90)))
                throw conflict("ERR_ANALYSIS_IN_PROGRESS", "동일한 자료로 분석을 생성하고 있습니다.");
            mapper.takeOver(existing.analysisId(), owner, now);
        } else {
            mapper.reserve(id, hash, new String(bytes, java.nio.charset.StandardCharsets.UTF_8), gms.model, owner, now);
            existing = mapper.byInput(id, hash);
        }
        return new Claim(input, hash, existing, owner);
    }

    private Analysis publish(long id, Claim claim, List<Citation> citations) {
        if (!claim.hash().equals(DartReportXml.sha256(json.writeValueAsBytes(readInputs(id)))))
            throw conflict("ERR_ANALYSIS_INPUT_CHANGED", "분석 중 기업 자료가 갱신되었습니다. 다시 시도해 주세요.");
        int version = mapper.nextVersion(id);
        String summary = String.join("\n", citations.stream().map(Citation::quote).toList());
        var asOfDate = citations.stream().map(Citation::publishedOn).max(LocalDate::compareTo).orElseThrow();
        var analysis = new Analysis(claim.reservation().analysisId(), version, asOfDate, summary, citations,
                claim.input().financialMetrics());
        String result = json.writeValueAsString(analysis);
        if (mapper.publish(analysis.companyAnalysisId(), version, claim.owner(), result) != 1)
            throw conflict("ERR_ANALYSIS_IN_PROGRESS", "다른 요청이 분석을 완료하고 있습니다.");
        mapper.updateLatest(id, result, now());
        return analysis;
    }

    private Input readInputs(long id) {
        var company = mapper.lock(id);
        if (company == null) throw CompanyAnalysisFailure.missing();
        var sources = mapper.sources(id);
        var financial = finances.latest(id);
        List<Metric> metrics = new ArrayList<>();
        if (financial != null) {
            var comparison = json.readValue(financial.comparisonJson(), FinancialComparison.class);
            for (var metric : comparison.metrics()) {
                addPoint(metrics, financial.snapshotId(), metric.current(), sources);
                addPoint(metrics, financial.snapshotId(), metric.previous(), sources);
            }
        }
        return new Input("extractive-v1", gms.model, company, sources,
                metrics.isEmpty() ? null : financial.snapshotHash(), List.copyOf(metrics));
    }

    private static void addPoint(List<Metric> metrics, long snapshotId, FinancialComparison.Point point,
                                 List<CompanyAnalysisMapper.Source> sources) {
        if (point == null || !official(point.rceptNo(), point.sourceUrl())) return;
        Long sourceId = sources.stream().filter(s -> s.rceptNo().equals(point.rceptNo()))
                .map(CompanyAnalysisMapper.Source::sourceId).findFirst().orElse(null);
        metrics.add(new Metric(sourceId, snapshotId, point.rceptNo(), point.sourceUrl(), point.fiscalYear(),
                point.accountName(), point.amount(), point.currency(), point.unit(), point.scope(), point.periodStart(),
                point.periodEnd()));
    }

    private static List<Citation> citations(JsonNode selected, List<CompanyAnalysisMapper.Source> sources) {
        if (!selected.isArray() || selected.size() < 1 || selected.size() > 3)
            throw CompanyAnalysisFailure.invalidResult();
        var seen = new HashSet<Long>();
        var accepted = new ArrayList<Citation>();
        for (JsonNode highlight : selected) {
            if (!highlight.path("sourceId").isIntegralNumber() || !highlight.path("quote").isString())
                throw CompanyAnalysisFailure.invalidResult();
            long sourceId = highlight.path("sourceId").asLong();
            var source = sources.stream().filter(s -> s.sourceId() == sourceId).findFirst()
                    .orElseThrow(CompanyAnalysisFailure::invalidResult);
            String quote = highlight.path("quote").asString().strip();
            if (!seen.add(sourceId) || quote.length() < 12 || !source.quote().contains(quote))
                throw CompanyAnalysisFailure.invalidResult();
            accepted.add(new Citation(sourceId, source.title(), source.sourceUrl(), source.rceptNo(),
                    source.publishedOn(), source.locator(), quote));
        }
        return List.copyOf(accepted);
    }

    private static boolean official(String receipt, String url) {
        return receipt != null && receipt.matches("[0-9]{14}")
                && ("https://dart.fss.or.kr/dsaf001/main.do?rcpNo=" + receipt).equals(url);
    }

    private static LocalDateTime now() {
        return LocalDateTime.now(ZoneId.of("Asia/Seoul"));
    }

    private static CompanyAnalysisFailure conflict(String code, String message) {
        return new CompanyAnalysisFailure(HttpStatus.CONFLICT, code, message, true);
    }
}
