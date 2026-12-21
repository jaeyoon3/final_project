package com.ssafy.enterprise.company;

import com.ssafy.enterprise.company.DisclosureChangeController.Highlight;
import com.ssafy.enterprise.company.DisclosureInterpretationController.Item;
import com.ssafy.enterprise.company.DisclosureInterpretationMapper.Key;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

@Component
class DisclosureInterpretationStore {
    // Quotes, sections and labels always come from the current server evidence, never the AI.
    private record Entry(int id, String interpretation, String question) {}
    private final DisclosureInterpretationMapper mapper;
    private final ObjectMapper json;

    DisclosureInterpretationStore(DisclosureInterpretationMapper mapper, ObjectMapper json) {
        this.mapper = mapper;
        this.json = json;
    }

    Optional<List<Item>> find(long companyId, String previous, String current, String model, String version,
                              List<Highlight> evidence) {
        var stored = mapper.find(key(companyId, previous, current, model, version, evidence));
        if (stored == null) return Optional.empty();
        var entries = json.readTree(stored);
        if (!entries.isArray() || entries.size() < 1 || entries.size() > 3) throw invalid();
        var seen = new HashSet<Integer>();
        var items = new ArrayList<Item>();
        for (var row : entries) {
            if (row.size() != 3 || !row.path("id").isInt() || !row.path("interpretation").isString()
                    || !row.path("question").isString()) throw invalid();
            int id = row.path("id").asInt();
            String interpretation = row.path("interpretation").asString();
            String question = row.path("question").asString();
            if (id < 1 || id > evidence.size() || !seen.add(id)
                    || !DisclosureInterpreter.validText(interpretation, question)) throw invalid();
            items.add(item(evidence.get(id - 1), interpretation, question));
        }
        return Optional.of(List.copyOf(items));
    }

    void save(long companyId, String previous, String current, String model, String version,
              List<Highlight> evidence, List<Item> items) {
        if (items.isEmpty() || items.size() > 3) throw invalid();
        var seen = new HashSet<Integer>();
        var entries = new ArrayList<Entry>();
        for (var value : items) {
            if (!DisclosureInterpreter.validText(value.interpretation(), value.question())) throw invalid();
            int index = 0;
            while (index < evidence.size()
                    && !value.equals(item(evidence.get(index), value.interpretation(), value.question()))) index++;
            if (index == evidence.size() || !seen.add(index)) throw invalid();
            entries.add(new Entry(index + 1, value.interpretation(), value.question()));
        }
        mapper.save(key(companyId, previous, current, model, version, evidence), json.writeValueAsString(entries));
    }

    private static Item item(Highlight source, String interpretation, String question) {
        return new Item(source.topic(), source.kind(), source.section(), source.previousQuote(), source.currentQuote(),
                interpretation, question);
    }

    private Key key(long companyId, String previous, String current, String model, String version, List<Highlight> evidence) {
        return new Key(companyId, previous, current, model, version, DartReportXml.sha256(json.writeValueAsBytes(evidence)));
    }

    // A damaged row is not a cache miss. Do not trigger a paid call in its place.
    private static IllegalStateException invalid() {
        return new IllegalStateException("공시 해석의 원문 근거를 확인할 수 없습니다.");
    }
}
