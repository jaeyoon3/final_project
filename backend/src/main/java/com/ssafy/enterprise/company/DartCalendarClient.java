package com.ssafy.enterprise.company;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

@Component
class DartCalendarClient {
    public record Disclosure(String rceptNo, String title, LocalDate publishedOn, String sourceUrl) {}
    public record Filing(String corpCode, String companyName, String title, String rceptNo, String sourceUrl) {}
    public record MarketDay(LocalDate date, int count, List<Filing> filings) {}
    static final class QuotaExceeded extends IOException {}

    static final int MAX_PAGES = 50;
    private static final int PAGE_SIZE = 100;
    private static final int MARKET_SIZE = 10;
    private static final int MAX_BYTES = 512 * 1024;
    private static final DateTimeFormatter DATE = DateTimeFormatter.BASIC_ISO_DATE;
    private final ObjectMapper json;
    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(4)).followRedirects(HttpClient.Redirect.NEVER).build();

    DartCalendarClient(ObjectMapper json) {
        this.json = json;
    }

    List<Disclosure> fetch(String key, String code, LocalDate end) throws Exception {
        // The deadline includes slow response bodies and all pages together.
        var job = new FutureTask<>(() -> collect(code, end, page -> read(endpoint(key, code, end, page))));
        Thread.startVirtualThread(job);
        try {
            return job.get(25, TimeUnit.SECONDS);
        } finally {
            job.cancel(true);
        }
    }

    static URI endpoint(String key, String code, LocalDate end, int page) {
        return rangeEndpoint(key, code, end.withDayOfYear(1), end, null, null, page);
    }

    static URI rangeEndpoint(String key, String code, LocalDate start, LocalDate end, String type, String detail, int page) {
        return URI.create("https://opendart.fss.or.kr/api/list.json?crtfc_key="
                + URLEncoder.encode(key, StandardCharsets.UTF_8)
                + (code == null || code.isEmpty() ? "" : "&corp_code=" + code)
                + "&bgn_de=" + start.format(DATE) + "&end_de=" + end.format(DATE)
                + (type == null ? "" : "&pblntf_ty=" + type)
                + (detail == null ? "" : "&pblntf_detail_ty=" + detail)
                + "&sort=date&sort_mth=desc&page_count=" + PAGE_SIZE + "&page_no=" + page);
    }

    List<Disclosure> fetchRange(String key, String code, LocalDate start, LocalDate end,
                                String type, String detail) throws Exception {
        return collect(code, start, end, page -> read(rangeEndpoint(key, code, start, end, type, detail, page)));
    }

    List<Disclosure> withoutEquity(String key, String code, LocalDate end, List<Disclosure> all) throws Exception {
        if (all.isEmpty()) return all;
        var job = new FutureTask<>(() -> {
            var start = end.withDayOfYear(1);
            var excluded = new HashSet<String>();
            for (var row : fetchRange(key, code, start, end, "D", null)) excluded.add(row.rceptNo());
            for (var row : fetchRange(key, code, start, end, "I", "I004")) excluded.add(row.rceptNo());
            // Keep the original order. The two classification feeds can overlap.
            return all.stream().filter(row -> !excluded.contains(row.rceptNo())).toList();
        });
        Thread.startVirtualThread(job);
        try {
            return job.get(25, TimeUnit.SECONDS);
        } finally {
            job.cancel(true);
        }
    }

    static URI marketEndpoint(String key, LocalDate date) {
        var day = date.format(DATE);
        return URI.create("https://opendart.fss.or.kr/api/list.json?crtfc_key="
                + URLEncoder.encode(key, StandardCharsets.UTF_8) + "&bgn_de=" + day + "&end_de=" + day
                + "&sort=date&sort_mth=desc&page_count=" + MARKET_SIZE + "&page_no=1");
    }

    MarketDay fetchMarketDay(String key, LocalDate date) throws IOException, InterruptedException {
        return parseMarketDay(date, read(marketEndpoint(key, date)));
    }

    MarketDay parseMarketDay(LocalDate date, byte[] bytes) throws IOException {
        return parseMarketDay(date, bytes, 1, MARKET_SIZE);
    }

    MarketDay parseMarketDay(LocalDate date, byte[] bytes, int page, int size) throws IOException {
        var data = json.readTree(bytes);
        String status = data.path("status").asString("");
        if ("020".equals(status)) throw new QuotaExceeded();
        if (page == 1 && "013".equals(status)) return new MarketDay(date, 0, List.of());
        var list = data.path("list");
        int total = data.path("total_count").asInt(-1);
        if (!"000".equals(status) || total < 1 || data.path("page_no").asInt(-1) != page
                || data.path("page_count").asInt(-1) != size
                || data.path("total_page").asInt(-1) != 1 + (total - 1) / size
                || !list.isArray() || list.isEmpty() || list.size() != Math.min(total - (page - 1) * size, size)) throw new IOException();

        var filings = new ArrayList<Filing>();
        var receipts = new HashSet<String>();
        for (var item : list) {
            String code = item.path("corp_code").asString("");
            String name = item.path("corp_name").asString("").strip();
            String title = item.path("report_nm").asString("").strip();
            String receipt = item.path("rcept_no").asString("");
            if (!date.format(DATE).equals(item.path("rcept_dt").asString(""))
                    || !code.matches("[0-9]{8}") || !receipt.matches("[0-9]{14}") || !receipts.add(receipt)
                    || name.isBlank() || name.length() > 300 || title.isBlank() || title.length() > 1000) {
                throw new IOException();
            }
            filings.add(new Filing(code, name, title, receipt, "https://dart.fss.or.kr/dsaf001/main.do?rcpNo=" + receipt));
        }
        return new MarketDay(date, total, List.copyOf(filings));
    }

    // A cold annual view reads many dates. Space out market-wide requests, leaving
    // interactive company lookups independent of this queue. Never log provider URLs.
    private long nextMarketRequest;

    private synchronized void paceMarket() throws InterruptedException {
        long now = System.nanoTime();
        if (nextMarketRequest != 0 && nextMarketRequest > now) {
            TimeUnit.NANOSECONDS.sleep(nextMarketRequest - now);
        }
        nextMarketRequest = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(150);
    }

    byte[] read(URI uri) throws IOException, InterruptedException {
        if (!uri.getRawQuery().contains("&corp_code=")) paceMarket();
        var request = HttpRequest.newBuilder(uri)
                .timeout(Duration.ofSeconds(8)).GET().build();
        var response = http.send(request, HttpResponse.BodyHandlers.ofInputStream());
        try (var body = response.body()) {
            if (response.statusCode() == 429) throw new QuotaExceeded();
            if (response.statusCode() != 200) throw new IOException();
            var bytes = body.readNBytes(MAX_BYTES + 1);
            if (bytes.length > MAX_BYTES) throw new IOException();
            return bytes;
        }
    }

    @FunctionalInterface
    interface PageReader {
        byte[] read(int page) throws Exception;
    }

    List<Disclosure> collect(String code, LocalDate end, PageReader reader) throws Exception {
        return collect(code, end.withDayOfYear(1), end, reader);
    }

    private List<Disclosure> collect(String code, LocalDate start, LocalDate end, PageReader reader) throws Exception {
        var unique = new HashMap<String, Disclosure>();
        int pages = 1;
        int total = 0;
        for (int page = 1; page <= pages; page++) {
            var data = json.readTree(reader.read(page));
            var status = data.path("status").asString("");
            if ("020".equals(status)) throw new QuotaExceeded();
            if (page == 1 && "013".equals(status)) return List.of();
            int count = data.path("total_count").asInt(-1);
            int reportedPages = data.path("total_page").asInt(-1);
            var list = data.path("list");
            if (!"000".equals(status) || data.path("page_no").asInt(-1) != page
                    || count < 1 || count > PAGE_SIZE * MAX_PAGES
                    || reportedPages != (count + PAGE_SIZE - 1) / PAGE_SIZE
                    || (page > 1 && count != total) || !list.isArray()
                    || list.size() != Math.min(PAGE_SIZE, count - (page - 1) * PAGE_SIZE)) {
                throw new IOException();
            }
            total = count;
            pages = reportedPages;
            for (var item : list) {
                String receipt = item.path("rcept_no").asString("");
                String title = item.path("report_nm").asString("").strip();
                LocalDate date = LocalDate.parse(item.path("rcept_dt").asString(""), DATE);
                String actual = item.path("corp_code").asString("");
                if (!actual.matches("[0-9]{8}") || (code != null && !code.isEmpty() && !code.equals(actual))
                        || !receipt.matches("[0-9]{14}")
                        || title.isBlank() || title.length() > 1000
                        || date.isBefore(start) || date.isAfter(end)) throw new IOException();
                var row = new Disclosure(receipt, title, date, "https://dart.fss.or.kr/dsaf001/main.do?rcpNo=" + receipt);
                var previous = unique.putIfAbsent(receipt, row);
                if (previous != null && !previous.equals(row)) throw new IOException();
            }
        }
        return unique.values().stream().sorted(Comparator.comparing(Disclosure::publishedOn)
                .thenComparing(Disclosure::rceptNo).reversed()).toList();
    }
}
