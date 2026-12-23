package com.ssafy.enterprise.company;

import com.ssafy.enterprise.company.DeepComparisonMapper.Key;
import com.ssafy.enterprise.company.DisclosureChangeController.Highlight;
import com.ssafy.enterprise.company.DisclosureInterpretationController.Item;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

@Component
class DeepComparisonStore {
    // Bind each answer to its original passage, without persisting a second copy of the report.
    private record Entry(int id, String sourceHash, String interpretation, String question) {}
    private final DeepComparisonMapper mapper;
    private final ObjectMapper json;

    DeepComparisonStore(DeepComparisonMapper mapper, ObjectMapper json) {
        this.mapper = mapper;
        this.json = json;
    }

    boolean exists(long companyId, String previous, String current, String model, String version) {
        return mapper.exists(companyId, previous, current, model, version);
    }

    Optional<List<Item>> find(long companyId, String previous, String current, String model, String version,
                              List<Highlight> evidence) {
        String stored = mapper.find(key(companyId, previous, current, model, version, evidence));
        if (stored == null) return Optional.empty();
        var items = new ArrayList<Item>();
        var seen = new HashSet<Integer>();
        try {
            var entries = json.readTree(stored);
            if (!entries.isArray() || entries.size() > 3) throw invalid();
            for (var row : entries) {
                var entry = json.treeToValue(row, Entry.class);
                // Disallow unknown fields and implicit conversions such as "1" to 1.
                if (entry == null || !row.equals(json.valueToTree(entry))
                        || entry.id() < 1 || entry.id() > evidence.size() || !seen.add(entry.id())
                        || !DisclosureInterpreter.validText(entry.interpretation(), entry.question())) throw invalid();
                var source = evidence.get(entry.id() - 1);
                if (!hash(source).equals(entry.sourceHash())) throw invalid();
                items.add(item(source, entry.interpretation(), entry.question()));
            }
        } catch (RuntimeException malformed) {
            // Never turn an unreadable result into a cache miss that invites another paid call.
            throw invalid();
        }
        // A verified [] is a completed review, distinct from a missing row.
        return Optional.of(List.copyOf(items));
    }

    void save(long companyId, String previous, String current, String model, String version,
              List<Highlight> evidence, List<Item> items) {
        var key = key(companyId, previous, current, model, version, evidence);
        if (items == null || items.size() > 3) throw invalid();
        var entries = new ArrayList<Entry>();
        var seen = new HashSet<Integer>();
        for (var value : items) {
            if (value == null || !DisclosureInterpreter.validText(value.interpretation(), value.question())) throw invalid();
            int index = 0;
            while (index < evidence.size()
                    && !value.equals(item(evidence.get(index), value.interpretation(), value.question()))) index++;
            if (index == evidence.size() || !seen.add(index)) throw invalid();
            entries.add(new Entry(index + 1, hash(evidence.get(index)), value.interpretation(), value.question()));
        }
        mapper.save(key, json.writeValueAsString(entries));
    }

    private Key key(long companyId, String previous, String current, String model, String version,
                    List<Highlight> evidence) {
        if (evidence == null || evidence.isEmpty()) throw invalid();
        for (var source : evidence) {
            if (source == null || blank(source.topic()) || blank(source.kind()) || blank(source.section())
                    || blank(source.previousQuote()) || blank(source.currentQuote())
                    || source.previousQuote().strip().equals(source.currentQuote().strip())) throw invalid();
        }
        return new Key(companyId, previous, current, model, version, hash(evidence));
    }

    private String hash(Object source) {
        return DartReportXml.sha256(json.writeValueAsBytes(source));
    }

    private static boolean blank(String value) {
        return value == null || value.isBlank();
    }

    private static Item item(Highlight source, String interpretation, String question) {
        return new Item(source.topic(), source.kind(), source.section(), source.previousQuote(),
                source.currentQuote(), interpretation, question);
    }

    private static IllegalStateException invalid() {
        return new IllegalStateException("심층 비교 결과와 보고서의 원문 근거를 확인할 수 없습니다.");
    }
}
