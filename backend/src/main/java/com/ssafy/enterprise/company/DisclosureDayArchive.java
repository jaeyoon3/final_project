package com.ssafy.enterprise.company;

import com.ssafy.enterprise.company.DartCalendarClient.Filing;
import com.ssafy.enterprise.company.DartCalendarClient.MarketDay;
import com.ssafy.enterprise.company.DisclosureDayMapper.DayRow;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

@Service
class DisclosureDayArchive {
    record Header(LocalDate date, int count, Instant checkedAt, String version) {}
    record Snapshot(MarketDay day, Instant checkedAt, String version) {}

    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    private static final String DART_URL = "https://dart.fss.or.kr/dsaf001/main.do?rcpNo=";
    private static final int INSERT_SIZE = 200;
    private final DisclosureDayMapper mapper;
    private final TransactionTemplate transactions;

    DisclosureDayArchive(DisclosureDayMapper mapper, TransactionTemplate transactions) {
        this.mapper = mapper;
        this.transactions = transactions;
    }

    Map<LocalDate, Header> headers(LocalDate start, LocalDate end) {
        var days = new LinkedHashMap<LocalDate, Header>();
        for (var row : mapper.range(start, end)) {
            days.put(row.date(), new Header(row.date(), row.count(), row.checkedAt().toInstant(ZoneOffset.UTC), row.version()));
        }
        return days;
    }

    Optional<Snapshot> find(LocalDate date) {
        return transactions.execute(tx -> Optional.ofNullable(mapper.header(date)).map(this::read));
    }

    private Snapshot read(DayRow header) {
        var rows = mapper.filings(header.date());
        if (rows.size() != header.count()) throw new IllegalStateException("저장한 공시 목록과 집계가 일치하지 않습니다.");
        var filings = new ArrayList<Filing>(rows.size());
        for (var row : rows) {
            if (row.position() != filings.size() + 1) throw new IllegalStateException("저장한 공시 순번이 누락됐습니다.");
            filings.add(new Filing(row.corpCode(), row.companyName(), row.title(), row.rceptNo(), DART_URL + row.rceptNo()));
        }
        return new Snapshot(new MarketDay(header.date(), header.count(), List.copyOf(filings)),
                header.checkedAt().toInstant(ZoneOffset.UTC), header.version());
    }

    // All provider calls and validation finish before the database transaction starts.
    Snapshot save(MarketDay day, Instant checkedAt) {
        var complete = new MarketDay(day.date(), day.count(), List.copyOf(day.filings()));
        validate(complete, checkedAt);
        var started = checkedAt.truncatedTo(ChronoUnit.MICROS);
        return transactions.execute(tx -> publish(complete, started));
    }

    private Snapshot publish(MarketDay day, Instant started) {
        var stamp = LocalDateTime.ofInstant(started, ZoneOffset.UTC);
        String version = UUID.randomUUID().toString();
        var next = new DayRow(day.date(), day.count(), stamp, version);
        mapper.claim(next);
        var current = mapper.header(day.date());
        if (!version.equals(current.version())) {
            var saved = read(current);
            if (!started.isAfter(saved.checkedAt())) return saved;
            if (day.equals(saved.day())) {
                mapper.update(new DayRow(day.date(), day.count(), stamp, saved.version()));
                return new Snapshot(day, started, saved.version());
            }
            mapper.clear(day.date());
            mapper.update(next);
        }
        for (int offset = 0; offset < day.count(); offset += INSERT_SIZE) {
            var part = day.filings().subList(offset, Math.min(day.count(), offset + INSERT_SIZE));
            if (mapper.insert(day.date(), offset + 1, part) != part.size())
                throw new IllegalStateException("공시 목록 일부만 저장됐습니다.");
        }
        return new Snapshot(day, started, version);
    }

    static void validate(MarketDay day, Instant checkedAt) {
        if (!day.date().isBefore(checkedAt.atZone(SEOUL).toLocalDate())
                || day.count() != day.filings().size() || day.count() > DisclosureDayCollector.MAX_FILINGS)
            throw new IllegalArgumentException("마감된 날짜의 전체 공시만 보관할 수 있습니다.");
        var receipts = new HashSet<String>();
        for (var row : day.filings()) {
            if (!row.rceptNo().matches("[0-9]{14}") || !receipts.add(row.rceptNo())
                    || !row.corpCode().matches("[0-9]{8}") || !(DART_URL + row.rceptNo()).equals(row.sourceUrl())
                    || row.companyName().isBlank() || row.companyName().length() > 300
                    || row.title().isBlank() || row.title().length() > 1000)
                throw new IllegalArgumentException("공시 접수번호와 원문 정보를 확인하세요.");
        }
    }
}
