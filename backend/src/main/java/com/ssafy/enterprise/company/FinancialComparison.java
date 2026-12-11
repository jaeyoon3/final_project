package com.ssafy.enterprise.company;

import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;
import tools.jackson.databind.JsonNode;

@Schema(name = "CompanyFinancialComparison")
public record FinancialComparison(String status, String scope, Integer currentYear, Integer previousYear,
                                  List<Metric> metrics) {
    @Schema(name = "CompanyFinancialPoint")
    public record Point(int fiscalYear, String scope, String currency, String unit, LocalDate periodStart,
                        LocalDate periodEnd, String accountName, String amount, String rceptNo, String sourceUrl) {}
    @Schema(name = "CompanyFinancialMetric")
    public record Metric(String key, String label, Point current, Point previous, String difference,
                         String changePercent, String reason) {}

    private enum Account {
        REVENUE("매출액", Set.of("매출액", "매출", "수익(매출액)", "매출액(수익)")),
        OPERATING_PROFIT("영업이익", Set.of("영업이익", "영업손익", "영업이익(손실)"));

        final String label;
        final Set<String> names;
        Account(String label, Set<String> names) { this.label = label; this.names = names; }
    }

    private static final String DATE = "(\\d{4})[./-](\\d{1,2})[./-](\\d{1,2})\\.?";
    private static final Pattern RANGE = Pattern.compile("^\\s*" + DATE + "\\s*[~∼～]\\s*" + DATE + "\\s*$");
    private static final Pattern AMOUNT = Pattern.compile("[+-]?(?:[0-9]+|[0-9]{1,3}(?:,[0-9]{3})+)(?:\\.[0-9]+)?");

    static FinancialComparison from(List<DartReportClient.FinancialYear> years) {
        if (years.isEmpty()) return new FinancialComparison("NO_DATA", null, null, null, List.of());
        var current = years.get(0);
        var previous = years.get(1);
        var consolidated = metrics(current, previous, "CFS");
        var separate = metrics(current, previous, "OFS");
        boolean preferSeparate = comparableCount(consolidated) == 0
                && (comparableCount(separate) > 0 || pointCount(separate) > pointCount(consolidated));
        var selected = preferSeparate ? separate : consolidated;
        int count = comparableCount(selected);
        String status = count == Account.values().length ? "COMPARABLE" : "PARTIAL";
        String scope = pointCount(selected) == 0 ? null : preferSeparate ? "OFS" : "CFS";
        if (count == 0) {
            var alternative = preferSeparate ? consolidated : separate;
            var evidence = new java.util.ArrayList<>(selected);
            for (int i = 0; i < selected.size(); i++) {
                Metric value = selected.get(i);
                Metric other = alternative.get(i);
                Point first = value.current() != null ? value.current() : other.current();
                Point second = value.previous() != null ? value.previous() : other.previous();
                if (first != null && second != null && !first.scope().equals(second.scope())) {
                    evidence.set(i, compare(Account.values()[i], first, second));
                    scope = null;
                }
            }
            selected = List.copyOf(evidence);
        }
        return new FinancialComparison(status, scope, current.year(), previous.year(), selected);
    }

    private static List<Metric> metrics(DartReportClient.FinancialYear current, DartReportClient.FinancialYear previous,
                                        String scope) {
        return java.util.Arrays.stream(Account.values()).map(account ->
                compare(account, point(current, scope, account), point(previous, scope, account))).toList();
    }

    private static int comparableCount(List<Metric> metrics) {
        return (int) metrics.stream().filter(metric -> metric.difference() != null).count();
    }

    private static int pointCount(List<Metric> metrics) {
        return metrics.stream().mapToInt(metric -> (metric.current() == null ? 0 : 1) + (metric.previous() == null ? 0 : 1)).sum();
    }

    private static Point point(DartReportClient.FinancialYear source, String scope, Account account) {
        Point selected = null;
        for (JsonNode row : source.accounts()) {
            String statement = row.path("sj_div").asString("");
            if (!("IS".equals(statement) || "CIS".equals(statement)) || !scope.equals(row.path("fs_div").asString(""))) continue;
            String name = row.path("account_nm").asString("").strip();
            if (!account.names.contains(name.replaceAll("[\\s\\p{Z}]", ""))) continue;
            String amount = row.path("thstrm_amount").asString("").strip();
            if (amount.startsWith("(") && amount.endsWith(")")) amount = "-" + amount.substring(1, amount.length() - 1);
            String receipt = row.path("rcept_no").asString("");
            String currency = row.path("currency").asString("").strip();
            if (!AMOUNT.matcher(amount).matches() || !receipt.matches("[0-9]{14}") || !currency.matches("[A-Z]{3}")) continue;
            var dates = RANGE.matcher(row.path("thstrm_dt").asString(""));
            LocalDate start = null;
            LocalDate end = null;
            if (dates.matches()) {
                try {
                    start = LocalDate.of(Integer.parseInt(dates.group(1)), Integer.parseInt(dates.group(2)), Integer.parseInt(dates.group(3)));
                    end = LocalDate.of(Integer.parseInt(dates.group(4)), Integer.parseInt(dates.group(5)), Integer.parseInt(dates.group(6)));
                } catch (DateTimeException invalidDate) {
                    start = null;
                    end = null;
                }
            }
            var point = new Point(source.year(), scope, currency, currency.equals("KRW") ? "원" : currency, start, end,
                    name, new BigDecimal(amount.replace(",", "")).toPlainString(), receipt,
                    "https://dart.fss.or.kr/dsaf001/main.do?rcpNo=" + receipt);
            // Competing values for a nominally identical metric cannot be attributed unambiguously.
            if (selected != null && !selected.equals(point)) return null;
            selected = point;
        }
        return selected;
    }

    private static Metric compare(Account account, Point current, Point previous) {
        String reason = null;
        BigDecimal difference = null;
        BigDecimal percentage = null;
        if (current == null || previous == null) reason = "MISSING_ACCOUNT_OR_SCOPE";
        else if (!current.scope().equals(previous.scope())) reason = "SCOPE_MISMATCH";
        else if (!current.currency().equals(previous.currency())) reason = "CURRENCY_MISMATCH";
        else if (!fullFiscalYear(current) || !fullFiscalYear(previous)
                || !previous.periodEnd().plusDays(1).equals(current.periodStart())
                || !previous.periodStart().plusYears(1).equals(current.periodStart())) reason = "PERIOD_MISMATCH";
        else {
            BigDecimal before = new BigDecimal(previous.amount());
            difference = new BigDecimal(current.amount()).subtract(before);
            if (before.signum() == 0) reason = "ZERO_BASE";
            else percentage = difference.movePointRight(2).divide(before, 2, RoundingMode.HALF_UP);
        }
        return new Metric(account.name(), account.label, current, previous, decimal(difference), decimal(percentage), reason);
    }

    private static boolean fullFiscalYear(Point point) {
        return point.periodStart() != null && point.periodEnd() != null
                && point.periodEnd().getYear() == point.fiscalYear()
                && point.periodStart().plusYears(1).minusDays(1).equals(point.periodEnd());
    }

    private static String decimal(BigDecimal value) {
        return value == null ? null : value.toPlainString();
    }
}
