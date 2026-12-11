package com.ssafy.enterprise.company;

import io.swagger.v3.oas.annotations.media.Schema;

import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.Objects;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.ObjectMapper;

@Service
public class CompanyProfileService {
    public record Evidence(long sourceId, String sourceUrl, LocalDateTime fetchedAt, CompanyProfileClient.Profile profile) {}
    @Schema(name = "CompanyProfileView")
    public record View(long companyId, String corpCode, String name, LocalDateTime lastAttemptAt,
                       String dartStatus, String fscStatus, Evidence dart, Evidence fsc) {}

    private static final String DART = "DART_PROFILE", FSC = "FSC_PROFILE";
    private final CompanyProfileMapper mapper;
    private final CompanyProfileClient client;
    private final ObjectMapper json;
    private final TransactionTemplate tx;

    CompanyProfileService(CompanyProfileMapper mapper, CompanyProfileClient client, ObjectMapper json, TransactionTemplate tx) {
        this.mapper = mapper;
        this.client = client;
        this.json = json;
        this.tx = tx;
    }

    @Transactional(readOnly = true)
    public View get(long companyId) {
        var target = mapper.target(companyId);
        return target == null ? null : view(target, mapper.state(companyId));
    }

    public View refresh(long companyId) {
        var target = mapper.target(companyId);
        if (target == null) return null;
        var started = LocalDateTime.now(ZoneId.of("Asia/Seoul")).truncatedTo(ChronoUnit.MICROS);
        var savedState = mapper.state(companyId);
        var known = savedState == null ? null : evidence(companyId, savedState.dartSourceId(), DART);
        var incoming = client.collect(target.corpCode(), known == null ? null : known.profile().registrationNumber());
        return tx.execute(status -> {
            var locked = mapper.lock(companyId);
            if (locked == null) return null;
            var previous = mapper.state(companyId);
            if (!Objects.equals(target.corpCode(), locked.corpCode())
                    || (previous != null && !previous.lastAttemptAt().isBefore(started))) return view(locked, previous);
            return publish(locked, previous, started, incoming);
        });
    }

    private View publish(CompanyProfileMapper.Target target, CompanyProfileMapper.State prior, LocalDateTime started,
                         CompanyProfileClient.Pair incoming) {
        long id = target.companyId();
        Long dartId = prior == null ? null : prior.dartSourceId();
        Long fscId = prior == null ? null : prior.fscSourceId();
        String fscStatus = incoming.fsc().status();
        var dart = incoming.dart().profile();
        var previousDart = evidence(id, dartId, DART);
        if (dart != null && previousDart != null && !dart.registrationNumber().equals(previousDart.profile().registrationNumber())) {
            var conflict = new CompanyProfileMapper.State(dartId, fscId, started, "DART_ID_MISMATCH", "FSC_SKIPPED");
            mapper.saveState(id, conflict);
            return view(target, conflict);
        }
        if (dart != null) {
            dartId = snapshot(id, DART, target.corpCode(), CompanyProfileClient.DART_GUIDE, dart);
            var saved = evidence(id, fscId, FSC);
            if (saved != null && !saved.profile().registrationNumber().equals(dart.registrationNumber())) {
                // A changed legal identity must not inherit another corporation's financial-commission data.
                saved = null;
                fscId = null;
            }
            var candidate = incoming.fsc().profile();
            if (candidate != null) {
                fscStatus = publicationStatus(saved, candidate);
                if ("FSC_MATCHED".equals(fscStatus)) {
                    fscId = snapshot(id, FSC, candidate.registrationNumber(), CompanyProfileClient.FSC_CATALOG, candidate);
                    saved = evidence(id, fscId, FSC);
                }
            }
            var fsc = saved == null ? null : saved.profile();
            mapper.updateDirectory(id, fitting(dart.address(), fsc == null ? null : fsc.address(), 500),
                    fitting(dart.homepage(), fsc == null ? null : fsc.homepage(), 500), fitting(dart.industryCode(), null, 20));
        }
        var current = new CompanyProfileMapper.State(dartId, fscId, started, incoming.dart().status(), fscStatus);
        mapper.saveState(id, current);
        return view(target, current);
    }

    private String publicationStatus(Evidence saved, CompanyProfileClient.Profile candidate) {
        if (saved == null || saved.profile().equals(candidate)) return "FSC_MATCHED";
        var previous = saved.profile().lastOpenedOn();
        var date = candidate.lastOpenedOn();
        if (previous != null && (date == null || date.isBefore(previous))) return "FSC_STALE";
        if (Objects.equals(previous, date)) return "FSC_AMBIGUOUS";
        return "FSC_MATCHED";
    }

    private static String fitting(String primary, String fallback, int length) {
        if (primary != null && primary.codePointCount(0, primary.length()) <= length) return primary;
        return fallback != null && fallback.codePointCount(0, fallback.length()) <= length ? fallback : null;
    }

    private long snapshot(long id, String type, String identifier, String url, CompanyProfileClient.Profile profile) {
        String payload = json.writeValueAsString(profile);
        String key = identifier + ":" + DartReportXml.sha256(payload.getBytes(StandardCharsets.UTF_8));
        mapper.saveSource(id, type, key, type.equals(DART) ? "OpenDART 기업개황" : "금융위원회 기업기본정보", url, payload);
        return mapper.sourceId(id, type, key);
    }

    private Evidence evidence(long companyId, Long sourceId, String type) {
        if (sourceId == null) return null;
        var row = Objects.requireNonNull(mapper.source(companyId, sourceId, type), "기업 개황 출처가 일치하지 않습니다.");
        return new Evidence(row.sourceId(), row.sourceUrl(), row.fetchedAt(),
                json.readValue(row.profileJson(), CompanyProfileClient.Profile.class));
    }

    private View view(CompanyProfileMapper.Target target, CompanyProfileMapper.State state) {
        long id = target.companyId();
        if (state == null) return new View(id, target.corpCode(), target.name(), null, "NOT_CHECKED", "NOT_CHECKED", null, null);
        return new View(id, target.corpCode(), target.name(), state.lastAttemptAt(), state.dartStatus(), state.fscStatus(),
                evidence(id, state.dartSourceId(), DART), evidence(id, state.fscSourceId(), FSC));
    }
}
