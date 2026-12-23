package com.ssafy.enterprise.company;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.regex.Pattern;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@Component
public class DartReportClient {
    public record Report(DartReportMapper.Filing filing, int byteLength, String sha256,
                         String archiveMember, String heading, String excerpt) {}

    record Entry(String receipt, String title, LocalDate filedOn, String subtype, String period) {
        boolean newerThan(Entry other) {
            int date = filedOn.compareTo(other.filedOn);
            return date > 0 || (date == 0 && receipt.compareTo(other.receipt) > 0);
        }
    }

    record Check(Entry latest, Report downloaded) {}

    public static final class Failure extends IOException {
        private final String code;

        private Failure(String code, String message) {
            super(message);
            this.code = code;
        }

        public String code() { return code; }

        private static Failure provider(String status) {
            if (!status.matches("[0-9]{3}")) {
                return new Failure("DART_INVALID_RESPONSE", "OpenDART 응답 코드 형식 오류");
            }
            return new Failure("DART_" + status, "OpenDART 응답 코드 " + status);
        }
    }

    private static final URI DART_API = URI.create("https://opendart.fss.or.kr/api/");
    private static final Duration DEADLINE = Duration.ofSeconds(30);
    private static final DateTimeFormatter BASIC = DateTimeFormatter.BASIC_ISO_DATE;
    private static final Pattern PERIOD = Pattern.compile("\\((\\d{4})\\.(0[1-9]|1[0-2])\\)");
    private static final int ZIP_LIMIT = 40 * 1024 * 1024;

    private final Environment environment;
    private final ObjectMapper json;
    private final URI baseUrl;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10))
            .followRedirects(HttpClient.Redirect.NEVER).build();

    DartReportClient(Environment environment, ObjectMapper json) {
        this.environment = environment;
        this.json = json;
        this.baseUrl = trustedBaseUrl(environment.getProperty("company.dart.base-url", DART_API.toString()));
    }

    public Optional<Report> fetchLatest(long companyId, String corpCode) throws IOException {
        String key = supplierKey(corpCode);
        return withinDeadline(() -> {
            var entry = latestFiling(corpCode, key, true, null);
            return entry == null ? Optional.empty() : Optional.of(download(companyId, key, entry));
        });
    }

    record FinancialYear(int year, JsonNode accounts) {}

    List<FinancialYear> financialYears(String corpCode) throws IOException {
        String key = supplierKey(corpCode);
        return withinDeadline(() -> {
            int calendarYear = LocalDate.now(ZoneId.of("Asia/Seoul")).getYear();
            // A company may close its year outside December. Probe annual filings, not calendar quarters.
            for (int year = calendarYear; year >= calendarYear - 2; year--) {
                var current = accounts(corpCode, key, year);
                if (!current.isEmpty()) {
                    return List.of(new FinancialYear(year, current), new FinancialYear(year - 1, accounts(corpCode, key, year - 1)));
                }
            }
            return List.of();
        });
    }

    private JsonNode accounts(String code, String key, int year) throws IOException {
        var response = json.readTree(fetch("fnlttSinglAcnt.json", key,
                "&corp_code=" + code + "&bsns_year=" + year + "&reprt_code=11011", 2 * 1024 * 1024));
        String status = response.path("status").asString("");
        if ("013".equals(status)) return json.createArrayNode();
        if (!"000".equals(status)) throw Failure.provider(status);
        var accounts = response.path("list");
        if (!accounts.isArray() || accounts.isEmpty()) throw new IOException("재무계정 목록의 형식 오류");
        for (var account : accounts) {
            if (account.path("bsns_year").asInt(-1) != year || !"11011".equals(account.path("reprt_code").asString(""))
                    || !code.equals(account.path("corp_code").asString(code))) throw new IOException("재무제표의 법인·기간 불일치");
        }
        return accounts;
    }

    private String supplierKey(String corpCode) throws Failure {
        if (corpCode == null || !corpCode.matches("[0-9]{8}")) {
            throw new Failure("DART_CORP_CODE_MISSING", "DART 법인코드가 없습니다.");
        }
        return supplierKey();
    }

    private String supplierKey() throws Failure {
        // A fixture receives only a placeholder, even if a developer has a real key in .env.local.
        String key = DART_API.equals(baseUrl) ? environment.getProperty("OPENDART_API_KEY", "").strip() : "test-only";
        if (key.isEmpty()) throw new Failure("DART_NOT_CONFIGURED", "OPENDART_API_KEY를 설정하세요.");
        return key;
    }

    private static <T> T withinDeadline(Callable<T> work) throws IOException {
        // One deadline covers all requests, the complete downloads and parsing, including slow bodies.
        var task = new FutureTask<>(work);
        Thread.startVirtualThread(task);
        try {
            return task.get(DEADLINE.toMillis(), TimeUnit.MILLISECONDS);
        } catch (TimeoutException ex) {
            task.cancel(true);
            throw new Failure("DART_TIMEOUT", "OpenDART 자료 확인 제한 시간 초과");
        } catch (InterruptedException ex) {
            task.cancel(true);
            Thread.currentThread().interrupt();
            throw new Failure("DART_INTERRUPTED", "OpenDART 자료 확인이 중단됐습니다.");
        } catch (ExecutionException ex) {
            if (ex.getCause() instanceof Failure failure) throw failure;
            if (ex.getCause() instanceof DartReportXml.ProviderError upstream) throw Failure.provider(upstream.status());
            if (ex.getCause() instanceof Error error) throw error;
            throw new Failure("DART_INVALID_RESPONSE", "OpenDART 응답을 읽을 수 없습니다.");
        }
    }

    Check checkPeriodic(long companyId, String code, DartReportMapper.Head head, boolean verifyOriginal) throws IOException {
        String key = supplierKey(code);
        return withinDeadline(() -> {
            var entry = latestFiling(code, key, false, head);
            if (entry == null) return new Check(null, null);
            // On selection the receipt identifies the immutable stored original.
            // An explicit verification after TTL expiry also checks the provider's original bytes.
            boolean reuse = head != null && head.receipt().equals(entry.receipt()) && !verifyOriginal;
            return new Check(entry, reuse ? null : download(companyId, key, entry));
        });
    }

    record PassagePair(List<DartReportXml.EvidencePassage> previous, List<DartReportXml.EvidencePassage> current) {}

    PassagePair comparisonPassages(String previous, String current) throws IOException {
        String key = supplierKey();
        return withinDeadline(() -> new PassagePair(primary(key, previous, true).comparisonPassages(),
                primary(key, current, true).comparisonPassages()));
    }

    List<DartReportXml.EvidencePassage> earlierPassages(String receipt) throws IOException {
        return primary(supplierKey(), receipt, true).comparisonPassages();
    }

    // Background comparisons must distinguish a real provider failure from missing evidence.
    List<DartReportXml.EvidencePassage> batchPassages(String receipt) throws IOException {
        return withinDeadline(() -> earlierPassages(receipt));
    }

    byte[] noticeXml(String receipt) throws IOException {
        if (!receipt.matches("[0-9]{14}")) throw new IOException("공시 접수번호 형식 오류");
        String key = supplierKey();
        return withinDeadline(() -> DartReportXml.noticeXml(
                fetch("document.xml", key, "&rcept_no=" + receipt, ZIP_LIMIT), receipt));
    }

    private DartReportXml.Primary primary(String key, String receipt, boolean includeTechnology) throws IOException {
        if (!receipt.matches("[0-9]{14}")) throw new IOException("공시 접수번호 형식 오류");
        return DartReportXml.read(fetch("document.xml", key, "&rcept_no=" + receipt, ZIP_LIMIT), receipt, includeTechnology);
    }

    private Report download(long companyId, String key, Entry item) throws IOException {
        var primary = primary(key, item.receipt(), false);
        String viewer = "https://dart.fss.or.kr/dsaf001/main.do?rcpNo=" + item.receipt();
        var evidence = new LinkedHashMap<String, Object>();
        evidence.put("archiveMember", primary.filename());
        evidence.put("sourceSha256", primary.sha256());
        evidence.put("businessHeading", primary.heading());
        evidence.put("businessExcerpt", primary.excerpt());
        evidence.put("rceptDate", item.filedOn().format(BASIC));
        evidence.put("comparisonPassages", primary.comparisonPassages());
        if (item.period() != null) evidence.put("reportPeriod", item.period());
        var filing = new DartReportMapper.Filing(companyId, item.receipt(), item.title(), item.filedOn(), viewer,
                primary.xml(), json.writeValueAsString(evidence), item.subtype());
        byte[] utf8 = primary.xml().getBytes(StandardCharsets.UTF_8);
        return new Report(filing, utf8.length, DartReportXml.sha256(utf8),
                primary.filename(), primary.heading(), primary.excerpt());
    }

    private Entry latestFiling(String code, String key, boolean annualOnly, DartReportMapper.Head head) throws IOException {
        LocalDate end = LocalDate.now(ZoneId.of("Asia/Seoul"));
        LocalDate begin = end.minusYears(2);
        String filter = annualOnly ? "&pblntf_detail_ty=A001&last_reprt_at=Y" : "&last_reprt_at=N";
        String search = "&corp_code=" + code + "&pblntf_ty=A" + filter
                + "&sort=date&sort_mth=desc&page_count=100&bgn_de=" + begin.format(BASIC) + "&end_de=" + end.format(BASIC);
        var entries = new HashMap<String, Entry>();
        var withdrawn = new HashSet<String>();
        for (int page = 1; ; page++) {
            JsonNode response = json.readTree(fetch("list.json", key, search + "&page_no=" + page, 512 * 1024));
            String status = response.path("status").asString("");
            if (page == 1 && "013".equals(status)) return null;
            if (!"000".equals(status)) throw Failure.provider(status);
            int pages = response.path("total_page").asInt(-1);
            if (response.path("page_no").asInt(-1) != page || pages < page || !response.path("list").isArray()) {
                throw new IOException("공시목록 페이지를 확인할 수 없습니다.");
            }
            for (JsonNode item : response.path("list")) {
                String title = item.path("report_nm").asString("").strip();
                if (!code.equals(item.path("corp_code").asString("")) || title.isBlank()) {
                    throw new IOException("공시목록의 법인·보고서명을 확인할 수 없습니다.");
                }
                String receipt = item.path("rcept_no").asString("");
                String rm = item.path("rm").asString("");
                if (rm.contains("철") || title.contains("철회")) {
                    withdrawn.add(receipt);
                    continue;
                }
                String subtype = subtype(title);
                if (subtype == null || (annualOnly && !"A001".equals(subtype))) continue;
                if (!receipt.matches("[0-9]{14}")) throw new IOException("공시 접수번호 형식 오류");
                LocalDate date = LocalDate.parse(item.path("rcept_dt").asString(""), BASIC);
                if (date.isBefore(begin) || date.isAfter(end)) throw new IOException("조회 기간 밖의 접수일입니다.");
                var entry = new Entry(receipt, title, date, subtype, period(title));
                var duplicate = entries.putIfAbsent(receipt, entry);
                if (duplicate != null && !entry.equals(duplicate)) {
                    throw new IOException("같은 접수번호의 공시목록 정보가 서로 다릅니다.");
                }
            }
            if (page == pages) break;
        }
        Entry best = null;
        for (var entry : entries.values()) {
            if (!withdrawn.contains(entry.receipt()) && (best == null || entry.newerThan(best))) best = entry;
        }
        if (head != null && (best == null || head.isNewerThan(best))) {
            if (withdrawn.contains(head.receipt())) throw new Failure("DART_WITHDRAWN", "마지막 보관 공시의 철회가 확인됐습니다.");
            if (best != null) throw new Failure("DART_STALE_LIST", "목록이 마지막 보관 공시보다 오래되었습니다.");
        }
        return best;
    }

    static String subtype(String title) {
        // Notices, withdrawal reports and attachment-only revisions are not revisions of the report body.
        String name = title.replace(" ", "");
        if (name.startsWith("[기재정정]")) name = name.substring("[기재정정]".length());
        if (name.startsWith("사업보고서")) return "A001";
        if (name.startsWith("반기보고서")) return "A002";
        if (name.startsWith("분기보고서")) return "A003";
        return null;
    }

    static String period(String title) {
        var m = PERIOD.matcher(title.replace(" ", ""));
        return m.find() ? m.group(1) + "." + m.group(2) : null;
    }

    private byte[] fetch(String resource, String key, String params, int limit) throws IOException {
        var uri = baseUrl.resolve(resource + "?crtfc_key=" + URLEncoder.encode(key, StandardCharsets.UTF_8) + params);
        var request = HttpRequest.newBuilder(uri).timeout(DEADLINE).GET().build();
        HttpResponse<InputStream> response;
        try {
            response = http.send(request, HttpResponse.BodyHandlers.ofInputStream());
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new Failure("DART_INTERRUPTED", "OpenDART 자료 확인이 중단됐습니다.");
        } catch (HttpTimeoutException ex) {
            throw new Failure("DART_TIMEOUT", "OpenDART 자료 확인 제한 시간 초과");
        } catch (IOException ex) {
            // Some transport exceptions contain the key-bearing URI.
            throw new Failure("DART_CONNECTION_FAILED", "OpenDART " + resource + " 연결 실패");
        }
        try (var stream = response.body()) {
            if (response.statusCode() == 429) throw Failure.provider("020");
            if (response.statusCode() != 200) {
                throw new Failure("DART_HTTP_ERROR", "OpenDART " + resource + " HTTP " + response.statusCode());
            }
            byte[] bytes;
            try {
                bytes = stream.readNBytes(limit + 1);
            } catch (IOException ex) {
                throw new Failure("DART_CONNECTION_FAILED", "OpenDART " + resource + " 응답 본문 수신 실패");
            }
            if (bytes.length > limit) throw new IOException("OpenDART 응답 크기 한도 초과");
            return bytes;
        }
    }

    private static URI trustedBaseUrl(String value) {
        var base = URI.create(value.endsWith("/") ? value : value + "/");
        if (DART_API.equals(base)) return base;
        // Only a server-local fixture can replace the official supplier.
        boolean loopback = "127.0.0.1".equals(base.getHost()) || "[::1]".equals(base.getHost());
        if ("http".equals(base.getScheme()) && loopback && base.getPort() > 0
                && base.getRawUserInfo() == null && base.getRawQuery() == null && base.getRawFragment() == null) return base;
        throw new IllegalArgumentException("OpenDART 공급처 주소를 확인하세요.");
    }
}
