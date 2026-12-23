package com.ssafy.enterprise.company;

import com.ssafy.enterprise.company.DartCalendarClient.Disclosure;
import java.time.YearMonth;
import java.util.Comparator;
import java.util.List;
import java.util.TreeMap;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/** A filing's reporting period can be much older than its receipt date, especially for amendments. */
record ReportPeriod(Disclosure filing, YearMonth month, String type) {
    private static final Pattern TITLE = Pattern.compile(
            "(?:\\[기재정정])?(사업|반기|분기)보고서\\((\\d{4})\\.(0[1-9]|1[0-2])\\)");
    private static final Pattern BARE = Pattern.compile("(사업|반기|분기)보고서");
    private static final Pattern SPACES = Pattern.compile("[\\s\\p{Z}]+");
    private static final Comparator<ReportPeriod> RECEIVED = Comparator
            .comparing((ReportPeriod r) -> r.filing.publishedOn()).thenComparing(r -> r.filing.rceptNo());

    private static ReportPeriod from(Disclosure filing) {
        String title = SPACES.matcher(filing.title()).replaceAll("");
        var match = TITLE.matcher(title);
        var filed = YearMonth.from(filing.publishedOn());
        if (!match.matches()) {
            // Preserve older bare report names, but never infer the period of a correction or attachment.
            return BARE.matcher(title).matches() ? new ReportPeriod(filing, filed, title) : null;
        }
        var month = YearMonth.of(Integer.parseInt(match.group(2)), Integer.parseInt(match.group(3)));
        if (month.isAfter(filed)) return null;
        return new ReportPeriod(filing, month, match.group(1) + "보고서");
    }

    static List<ReportPeriod> forYear(List<Disclosure> rows, int year) {
        return newestPerMonth(rows.stream().filter(row -> row.publishedOn().getYear() == year)
                .map(ReportPeriod::from).filter(java.util.Objects::nonNull));
    }

    static List<ReportPeriod> extend(List<ReportPeriod> current, List<ReportPeriod> prior) {
        // A previous calendar can fill gaps, but cannot replace the selected year's current filing.
        var anchor = current.getFirst().month;
        return newestPerMonth(Stream.concat(current.stream(), prior.stream().filter(row -> row.month.isBefore(anchor))));
    }

    private static List<ReportPeriod> newestPerMonth(Stream<ReportPeriod> candidates) {
        // Revisions of the same period are never separate time windows.
        var periods = new TreeMap<YearMonth, ReportPeriod>(Comparator.reverseOrder());
        candidates.forEach(row -> periods.merge(row.month, row, (a, b) -> RECEIVED.compare(a, b) >= 0 ? a : b));
        return List.copyOf(periods.values());
    }
}
