package com.ssafy.enterprise.company;

import com.ssafy.enterprise.company.DartCalendarClient.Filing;
import com.ssafy.enterprise.company.DartCalendarClient.MarketDay;
import java.io.IOException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;

// Complete the three feeds outside a database transaction, both online and during backfill.
final class DisclosureDayCollector {
    static final int MAX_FILINGS = 10_000;
    private static final int PAGE_SIZE = 100;

    @FunctionalInterface
    interface BeforeRequest { void check() throws IOException; }

    private final DartCalendarClient dart;
    private final BeforeRequest beforeRequest;

    DisclosureDayCollector(DartCalendarClient dart) {
        this(dart, () -> {});
    }

    DisclosureDayCollector(DartCalendarClient dart, BeforeRequest beforeRequest) {
        this.dart = dart;
        this.beforeRequest = beforeRequest;
    }

    MarketDay collect(String key, LocalDate date, boolean today) throws IOException, InterruptedException {
        var all = feed(key, date, null, null);
        if (all.isEmpty()) return new MarketDay(date, 0, List.of());
        var excluded = new HashSet<String>();
        for (var row : feed(key, date, "D", null)) excluded.add(row.rceptNo());
        for (var row : feed(key, date, "I", "I004")) excluded.add(row.rceptNo());
        if (today) {
            var first = page(key, date, null, null, 1);
            if (first.count() != all.size() ||
                    !first.filings().equals(all.subList(0, Math.min(PAGE_SIZE, all.size())))) throw new IOException();
        }
        // Remove each excluded receipt once, even if both classifications report it.
        all.removeIf(row -> excluded.remove(row.rceptNo()));
        if (!excluded.isEmpty()) throw new IOException();
        return new MarketDay(date, all.size(), List.copyOf(all));
    }

    private List<Filing> feed(String key, LocalDate date, String type, String detail)
            throws IOException, InterruptedException {
        var rows = new ArrayList<Filing>();
        var seen = new HashSet<String>();
        int total = -1;
        for (int number = 1; number == 1 || rows.size() < total; number++) {
            var result = page(key, date, type, detail, number);
            if (number == 1) total = result.count();
            if (total > MAX_FILINGS || result.count() != total) throw new IOException();
            for (var filing : result.filings()) {
                if (!seen.add(filing.rceptNo())) throw new IOException();
                rows.add(filing);
            }
        }
        return rows;
    }

    private MarketDay page(String key, LocalDate date, String type, String detail, int number)
            throws IOException, InterruptedException {
        if (Thread.currentThread().isInterrupted()) throw new InterruptedException();
        beforeRequest.check();
        var uri = DartCalendarClient.rangeEndpoint(key, null, date, date, type, detail, number);
        return dart.parseMarketDay(date, dart.read(uri), number, PAGE_SIZE);
    }
}
