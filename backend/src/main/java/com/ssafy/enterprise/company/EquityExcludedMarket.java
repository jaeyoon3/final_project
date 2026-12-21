package com.ssafy.enterprise.company;

import java.io.IOException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;

import com.ssafy.enterprise.company.DartCalendarClient.Filing;
import com.ssafy.enterprise.company.DartCalendarClient.MarketDay;

/** Market totals and previews must exclude the same set of DART receipts. */
final class EquityExcludedMarket {
    private static final int PAGE_SIZE = 100;
    private static final int PREVIEW_SIZE = 10;
    private final DartCalendarClient dart;

    EquityExcludedMarket(DartCalendarClient dart) {
        this.dart = dart;
    }

    MarketDay fetch(String key, LocalDate date, boolean today) throws Exception {
        var first = page(key, date, 1);
        if (first.count() == 0) return first;

        // A receipt may appear in both regulatory disclosure and exchange feeds.
        var excluded = new HashSet<String>();
        for (var row : dart.fetchRange(key, null, date, date, "D", null)) excluded.add(row.rceptNo());
        for (var row : dart.fetchRange(key, null, date, date, "I", "I004")) excluded.add(row.rceptNo());
        int count = first.count() - excluded.size();
        if (count < 0) throw new IOException();

        var seen = new HashSet<String>();
        var preview = new ArrayList<Filing>(PREVIEW_SIZE);
        int kept = 0;
        for (int number = 1; ; number++) {
            if (number > DartCalendarClient.MAX_PAGES) throw new IOException();
            var current = number == 1 ? first : page(key, date, number);
            if (current.count() != first.count()) throw new IOException();
            for (var filing : current.filings()) {
                if (!seen.add(filing.rceptNo())) throw new IOException();
                if (excluded.contains(filing.rceptNo())) continue;
                kept++;
                if (preview.size() < PREVIEW_SIZE) preview.add(filing);
            }
            if (kept > count) throw new IOException();
            if (preview.size() == Math.min(count, PREVIEW_SIZE)) break;
            if (seen.size() >= first.count()) throw new IOException();
        }
        // The current day can change between the unfiltered and equity queries.
        if (today && !first.equals(page(key, date, 1))) throw new IOException();
        return new MarketDay(date, count, List.copyOf(preview));
    }

    private MarketDay page(String key, LocalDate date, int number) throws IOException, InterruptedException {
        var uri = DartCalendarClient.rangeEndpoint(key, null, date, date, null, null, number);
        return dart.parseMarketDay(date, dart.read(uri), number, PAGE_SIZE);
    }
}
