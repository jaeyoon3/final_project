package com.ssafy.enterprise.company;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

/** A verified snapshot can be read without fetching the report body or invoking the model again. */
@Component
class DisclosureBriefStore {
    record Key(long companyId, int year, String focus, String model, String version, String sourceHash) {}
    record Snapshot(List<String> receipts, List<Item> items) {}
    public record Item(String rceptNo, String title, String publishedOn, String sourceUrl,
                       String section, String quote, String summary, String question) {}
    private record Passage(String receipt, String section, String quote) {}
    private static final String DART_URL = "https://dart.fss.or.kr/dsaf001/main.do?rcpNo=";
    private final DisclosureBriefMapper mapper;
    private final ObjectMapper json;

    DisclosureBriefStore(DisclosureBriefMapper mapper, ObjectMapper json) {
        this.mapper = mapper;
        this.json = json;
    }

    Optional<Snapshot> find(Key key) {
        validate(key);
        var stored = mapper.find(key);
        if (stored == null) return Optional.empty();
        List<String> receipts;
        var items = new ArrayList<Item>();
        try {
            var sources = json.readTree(stored.receipts());
            if (!sources.isArray() || sources.isEmpty() || sources.size() > 4) throw invalid();
            receipts = List.of(json.treeToValue(sources, String[].class));
            if (!sources.equals(json.valueToTree(receipts))) throw invalid();
            var rows = json.readTree(stored.result());
            if (!rows.isArray() || rows.size() > 3) throw invalid();
            for (var row : rows) {
                var item = json.treeToValue(row, Item.class);
                // Reject additional fields and silently coerced numbers/booleans.
                if (item == null || !row.equals(json.valueToTree(item))) throw invalid();
                items.add(item);
            }
        } catch (RuntimeException malformed) {
            // An unreadable snapshot must not trigger a new billable request.
            throw invalid();
        }
        validateSnapshot(key.year(), receipts, items);
        return Optional.of(new Snapshot(receipts, List.copyOf(items)));
    }

    void save(Key key, List<String> receipts, List<Item> items) {
        validate(key);
        validateSnapshot(key.year(), receipts, items);
        mapper.save(key, json.writeValueAsString(receipts), json.writeValueAsString(items));
    }

    private static void validate(Key key) {
        if (key == null || key.companyId() <= 0 || key.year() < 1000 || key.year() > 9999
                || !("BUSINESS".equals(key.focus()) || "INTERVIEW".equals(key.focus()))
                || !text(key.model(), 128) || !text(key.version(), 64)
                || key.sourceHash() == null || !key.sourceHash().matches("[0-9a-f]{64}")) throw invalid();
    }

    private static void validateSnapshot(int year, List<String> receipts, List<Item> items) {
        if (receipts == null || receipts.isEmpty() || receipts.size() > 4
                || items == null || items.size() > 3) throw invalid();
        var reviewed = new HashSet<String>();
        for (String receipt : receipts) {
            if (receipt == null || !receipt.matches("[0-9]{14}") || !reviewed.add(receipt)) throw invalid();
            try {
                if (LocalDate.parse(receipt.substring(0, 8), DateTimeFormatter.BASIC_ISO_DATE).getYear() != year)
                    throw invalid();
            } catch (DateTimeParseException malformed) {
                throw invalid();
            }
        }
        var passages = new HashSet<Passage>();
        var titles = new HashMap<String, String>();
        for (var item : items) {
            if (item == null || !reviewed.contains(item.rceptNo())
                    || !(DART_URL + item.rceptNo()).equals(item.sourceUrl())
                    || !text(item.publishedOn(), 10) || !text(item.title(), 1000)
                    || !text(item.section(), 180) || !text(item.quote(), 700)
                    || !DisclosureInterpreter.validText(item.summary(), item.question())) throw invalid();
            try {
                var day = LocalDate.parse(item.publishedOn());
                if (day.getYear() != year || !item.rceptNo().startsWith(day.format(DateTimeFormatter.BASIC_ISO_DATE)))
                    throw invalid();
            } catch (DateTimeParseException malformed) {
                throw invalid();
            }
            // Multiple paragraphs in one report are allowed, with a consistent source identity.
            String title = titles.putIfAbsent(item.rceptNo(), item.title());
            if (title != null && !title.equals(item.title())) throw invalid();
            if (!passages.add(new Passage(item.rceptNo(), item.section(), item.quote()))) throw invalid();
        }
    }

    private static boolean text(String value, int limit) {
        return value != null && !value.isBlank() && value.length() <= limit;
    }

    private static IllegalStateException invalid() {
        return new IllegalStateException("공시 분석 결과와 인용 출처를 확인할 수 없습니다.");
    }
}
