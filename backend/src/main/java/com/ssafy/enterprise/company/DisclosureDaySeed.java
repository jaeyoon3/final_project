package com.ssafy.enterprise.company;

import com.ssafy.enterprise.company.DartCalendarClient.Filing;
import com.ssafy.enterprise.company.DartCalendarClient.MarketDay;
import com.ssafy.enterprise.company.DisclosureBackfill.Input;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import tools.jackson.databind.ObjectMapper;

// Optional, trusted output of frontend/tools/save_opendart.py. DART_RECENT HTML uses
// different exclusions and must never be substituted for this official API series.
final class DisclosureDaySeed implements DisclosureBackfill.Seed {
    private record Count(LocalDate date, Integer count, OffsetDateTime checkedAt) {}
    private record Activity(String source, List<Count> days, LocalDate end) {}
    private record FileDay(String source, LocalDate date, int count, OffsetDateTime checkedAt, List<Filing> filings) {}
    private final Map<LocalDate, Count> counts = new HashMap<>();
    private final Path dir;
    private final ObjectMapper json;
    private final Clock clock;

    DisclosureDaySeed(Path dir, ObjectMapper json, Clock clock) throws IOException {
        this.dir = dir;
        this.json = json;
        this.clock = clock;
        var activity = readFile("activity.json", Activity.class);
        if (!"OPENDART_ACTIVITY".equals(activity.source()) || activity.days().size() != 365) throw new IOException();
        for (var row : activity.days()) {
            if (!row.date().equals(activity.end().minusDays(364 - counts.size())) || row.count() == null || row.count() < 0 ||
                    row.count() > DisclosureDayCollector.MAX_FILINGS || row.checkedAt() == null) throw new IOException();
            counts.put(row.date(), row);
        }
    }

    @Override
    public Optional<Input> read(LocalDate date) {
        var count = counts.get(date);
        if (count == null || !validTime(date, count.checkedAt().toInstant())) return Optional.empty();
        if (count.count() == 0) return Optional.of(new Input(new MarketDay(date, 0, List.of()), count.checkedAt().toInstant()));
        try {
            var row = readFile(date + ".json", FileDay.class);
            if ("OPENDART_DAY".equals(row.source()) && date.equals(row.date()) && count.count() == row.count()
                    && row.count() == row.filings().size() && validTime(date, row.checkedAt().toInstant())) {
                var input = new MarketDay(date, row.count(), row.filings());
                DisclosureDayArchive.validate(input, row.checkedAt().toInstant());
                return Optional.of(new Input(input, row.checkedAt().toInstant()));
            }
        } catch (IOException | RuntimeException ignored) {
            // An incomplete or invalid copy falls through to the normal OpenDART collector.
        }
        return Optional.empty();
    }

    private boolean validTime(LocalDate date, Instant stamp) {
        return date.isBefore(stamp.atZone(clock.getZone()).toLocalDate()) && !stamp.isAfter(clock.instant());
    }

    private <T> T readFile(String name, Class<T> type) throws IOException {
        var path = dir.resolve(name);
        if (!Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS) || Files.size(path) > 24 * 1024 * 1024) throw new IOException();
        return json.readValue(Files.readAllBytes(path), type);
    }
}
