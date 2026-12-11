package com.ssafy.enterprise.company;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@Service
public class CompanyDetailService {
    public record Detail(CompanyMapper.Company company, String companyDataStatus, String refreshStatus,
                         OffsetDateTime lastCheckedAt, OffsetDateTime lastSuccessfulAt,
                         List<Disclosure> disclosures, JsonNode analysis, String refreshErrorCode) {
        Detail cached() {
            return new Detail(company, companyDataStatus, "CACHED", lastCheckedAt, lastSuccessfulAt, disclosures, analysis, null);
        }
    }
    public record Disclosure(long sourceId, String rceptNo, String title, LocalDate publishedOn, String sourceUrl,
                             String businessHeading, String businessExcerpt, String originalUrl) {}

    private final CompanyDetailMapper mapper;
    private final ObjectMapper json;

    public CompanyDetailService(CompanyDetailMapper mapper, ObjectMapper json) {
        this.mapper = mapper;
        this.json = json;
    }

    @Transactional(readOnly = true)
    public Detail detail(long companyId) {
        var row = mapper.company(companyId);
        if (row == null) return null;

        var company = new CompanyMapper.Company(row.companyId(), row.name(), row.corpCode(), row.address(),
                row.industryCode(), row.homepage());
        var disclosures = mapper.disclosures(companyId).stream()
                .map(report -> new Disclosure(report.sourceId(), report.rceptNo(), report.title(),
                        report.publishedOn(), report.sourceUrl(), report.businessHeading(), report.businessExcerpt(),
                        report.hasOriginal() ? "/api/v1/companies/" + companyId + "/disclosures/"
                                + report.sourceId() + "/original" : null))
                .toList();
        String dataStatus = row.hasProfile() || row.lastSuccessfulAt() != null ? "PROFILE_ONLY" : "UNKNOWN";
        if (!disclosures.isEmpty()) dataStatus = "SINGLE_REPORT";
        if ("PARTIAL".equals(row.financialStatus())) dataStatus = "PARTIAL_FINANCIALS";
        if ("COMPARABLE".equals(row.financialStatus())) dataStatus = "COMPARABLE_REPORTS";
        return new Detail(company, dataStatus, row.lastStatus(), asOffset(row.lastCheckedAt()), asOffset(row.lastSuccessfulAt()), disclosures,
                row.analysisJson() == null ? null : json.readTree(row.analysisJson()), row.lastErrorCode());
    }

    private static OffsetDateTime asOffset(LocalDateTime time) {
        return time == null ? null : time.atZone(ZoneId.of("Asia/Seoul")).toOffsetDateTime();
    }

    public CompanyDetailMapper.Original original(long companyId, long sourceId) {
        return mapper.original(companyId, sourceId);
    }
}
