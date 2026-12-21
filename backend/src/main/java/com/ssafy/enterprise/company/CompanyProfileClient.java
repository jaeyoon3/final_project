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
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Objects;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@Component
public class CompanyProfileClient {
    static final String DART_GUIDE = "https://opendart.fss.or.kr/guide/detail.do?apiGrpCd=DS001&apiId=2019002";
    static final String FSC_CATALOG = "https://www.data.go.kr/data/15043184/openapi.do";
    private static final String DART_BASE = "https://opendart.fss.or.kr/api/";
    private static final String FSC_BASE = "https://apis.data.go.kr/1160100/service/GetCorpBasicInfoService_V2/";
    private static final DateTimeFormatter BASIC = DateTimeFormatter.BASIC_ISO_DATE;
    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    private static final int PAGE_SIZE = 100;

    public record Profile(String registrationNumber, String legalName, String address, String homepage,
                          String industryCode, String industryName, String mainBusiness, LocalDate establishedOn,
                          LocalDate lastOpenedOn) {}
    record Result(String status, Profile profile) {
        static Result failure(String status) { return new Result(status, null); }
    }
    record Pair(Result dart, Result fsc) {}
    private static final class Failure extends RuntimeException {
        Failure(String code) { super(code); }
    }

    private final Environment environment;
    private final ObjectMapper json;
    private final URI dartBase;
    private final URI fscBase;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5))
            .followRedirects(HttpClient.Redirect.NEVER).build();

    CompanyProfileClient(Environment environment, ObjectMapper json) {
        this.environment = environment;
        this.json = json;
        dartBase = trusted(environment.getProperty("company.dart.base-url", DART_BASE), DART_BASE);
        fscBase = trusted(environment.getProperty("company.fsc.base-url", FSC_BASE), FSC_BASE);
    }

    Pair collect(String corpCode, String knownRegistration) {
        var dart = bounded("DART", () -> dart(corpCode));
        if (dart.profile() != null && knownRegistration != null && !knownRegistration.equals(dart.profile().registrationNumber())) {
            return new Pair(Result.failure("DART_ID_MISMATCH"), Result.failure("FSC_SKIPPED"));
        }
        var fsc = dart.profile() == null ? Result.failure("FSC_SKIPPED")
                : bounded("FSC", () -> fsc(corpCode, dart.profile().registrationNumber()));
        return new Pair(dart, fsc);
    }

    // Report only safe enumerated provider codes. A transport exception may contain a keyed URI.
    private Result bounded(String provider, java.util.concurrent.Callable<Result> work) {
        var task = new FutureTask<>(work);
        Thread.startVirtualThread(task);
        try {
            return task.get(15, TimeUnit.SECONDS);
        } catch (TimeoutException ex) {
            task.cancel(true);
            return Result.failure(provider + "_TIMEOUT");
        } catch (InterruptedException ex) {
            task.cancel(true);
            Thread.currentThread().interrupt();
            return Result.failure(provider + "_INTERRUPTED");
        } catch (ExecutionException ex) {
            if (ex.getCause() instanceof Error error) throw error;
            return Result.failure(ex.getCause() instanceof Failure fail ? fail.getMessage() : provider + "_INVALID_RESPONSE");
        }
    }

    private Result dart(String corpCode) throws IOException {
        if (corpCode == null || !corpCode.matches("[0-9]{8}")) return Result.failure("DART_CORP_CODE_MISSING");
        String endpoint = "company.json?crtfc_key=" + key("OPENDART_API_KEY", "DART") + "&corp_code=" + corpCode;
        JsonNode row = read(dartBase.resolve(endpoint), "DART");
        String status = text(row, "status");
        if (!"000".equals(status)) return Result.failure(safeCode("DART", status));
        String echoed = text(row, "corp_code");
        if (echoed != null && !corpCode.equals(echoed)) return Result.failure("DART_ID_MISMATCH");
        String registration = crno(text(row, "jurir_no"));
        if (registration == null) return Result.failure("DART_REGISTRATION_MISSING");
        String name = text(row, "corp_name");
        if (name == null) return Result.failure("DART_INVALID_RESPONSE");
        Profile profile = new Profile(registration, name, text(row, "adres"), homepage(text(row, "hm_url")),
                text(row, "induty_code"), null, null, date(row, "est_dt", "DART"), null);
        return new Result("DART_SAVED", profile);
    }

    private Result fsc(String corpCode, String registration) throws IOException {
        String suffix = "?ServiceKey=" + key("FSC_API_KEY", "FSC") + "&resultType=json&numOfRows=" + PAGE_SIZE
                + "&crno=" + registration + "&pageNo=";
        var candidates = new ArrayList<Profile>();
        int read = 0;
        int total = -1;
        for (int page = 1; ; page++) {
            JsonNode envelope = read(fscBase.resolve("getCorpOutline_V2" + suffix + page), "FSC");
            JsonNode response = envelope.has("response") ? envelope.path("response") : envelope;
            String code = text(response.path("header"), "resultCode");
            if (!"00".equals(code)) return Result.failure(safeCode("FSC", code));
            JsonNode body = response.path("body");
            int count = body.path("totalCount").asInt(-1);
            if (count < 0 || (total >= 0 && count != total) || body.path("pageNo").asInt(-1) != page) {
                return Result.failure("FSC_INVALID_RESPONSE");
            }
            total = count;
            JsonNode item = body.path("items").path("item");
            var rows = new ArrayList<JsonNode>();
            if (item.isArray()) item.forEach(rows::add);
            else if (item.isObject()) rows.add(item);
            if ((read < total && rows.isEmpty()) || read + rows.size() > total) return Result.failure("FSC_INVALID_RESPONSE");
            for (JsonNode row : rows) {
                if (!registration.equals(crno(text(row, "crno")))) continue;
                String fssId = text(row, "fssCorpUnqNo");
                if (fssId != null && !fssId.equals(corpCode)) return Result.failure("FSC_ID_MISMATCH");
                String name = text(row, "corpNm");
                if (name == null) return Result.failure("FSC_INVALID_RESPONSE");
                String address = String.join(" ", Objects.toString(text(row, "enpBsadr"), ""),
                        Objects.toString(text(row, "enpDtadr"), "")).strip();
                candidates.add(new Profile(registration, name, address.isEmpty() ? null : address,
                        homepage(text(row, "enpHmpgUrl")), null, text(row, "sicNm"), text(row, "enpMainBizNm"),
                        date(row, "enpEstbDt", "FSC"), date(row, "lastOpegDt", "FSC")));
            }
            read += rows.size();
            if (read == total) break;
        }
        if (candidates.isEmpty()) return Result.failure("FSC_UNMATCHED");
        LocalDate latest = candidates.stream().map(Profile::lastOpenedOn).filter(Objects::nonNull)
                .max(Comparator.naturalOrder()).orElse(null);
        var selected = candidates.stream().filter(p -> Objects.equals(latest, p.lastOpenedOn())).distinct().toList();
        if (selected.size() != 1) return Result.failure("FSC_AMBIGUOUS");
        return new Result("FSC_MATCHED", selected.getFirst());
    }

    private JsonNode read(URI uri, String provider) throws IOException {
        var req = HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(12)).GET().build();
        try {
            var response = http.send(req, HttpResponse.BodyHandlers.ofInputStream());
            try (var stream = response.body()) {
                if (response.statusCode() != 200) throw new Failure(provider + "_HTTP_ERROR");
                int limit = 2 * 1024 * 1024;
                byte[] bytes = stream.readNBytes(limit + 1);
                if (bytes.length > limit) throw new Failure(provider + "_INVALID_RESPONSE");
                return json.readTree(bytes);
            }
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new Failure(provider + "_INTERRUPTED");
        } catch (IOException transport) {
            throw new Failure(provider + "_CONNECTION_FAILED");
        }
    }

    private String key(String name, String provider) {
        String value = environment.getProperty(name, "").strip();
        if (value.isEmpty()) throw new Failure(provider + "_NOT_CONFIGURED");
        if ("DART".equals(provider) && !DART_BASE.equals(dartBase.toString())) value = "test-only";
        if ("FSC".equals(provider) && !FSC_BASE.equals(fscBase.toString())) value = "test+only=/";
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }

    private static String safeCode(String provider, String code) {
        return code != null && code.matches("[0-9]{2,4}") ? provider + "_" + code : provider + "_INVALID_RESPONSE";
    }

    private static String text(JsonNode node, String field) {
        JsonNode child = node.path(field);
        if (child.isNull() || child.isMissingNode()) return null;
        String value = child.asString("").strip();
        return value.isEmpty() ? null : value;
    }

    private static String crno(String value) {
        if (value == null || !value.matches("[0-9]{6}-?[0-9]{7}")) return null;
        String number = value.replace("-", "");
        return "0000000000000".equals(number) ? null : number;
    }

    private static LocalDate date(JsonNode row, String field, String provider) {
        String value = text(row, field);
        if (value == null || value.equals("00000000")) return null;
        try {
            var format = "FSC".equals(provider) && value.matches("[0-9]{4}-[0-9]{2}-[0-9]{2}")
                    ? DateTimeFormatter.ISO_LOCAL_DATE : BASIC;
            LocalDate date = LocalDate.parse(value, format);
            if (date.isAfter(LocalDate.now(SEOUL))) throw new Failure(provider + "_INVALID_DATE");
            return date;
        } catch (DateTimeParseException badDate) {
            throw new Failure(provider + "_INVALID_DATE");
        }
    }

    private static String homepage(String value) {
        if (value == null) return null;
        try {
            URI uri = URI.create(value.contains("://") ? value : "https://" + value);
            if (uri.getHost() == null || uri.getRawUserInfo() != null
                    || !("https".equalsIgnoreCase(uri.getScheme()) || "http".equalsIgnoreCase(uri.getScheme()))) return null;
            return uri.toString();
        } catch (IllegalArgumentException malformed) {
            return null;
        }
    }

    private static URI trusted(String value, String official) {
        URI uri = URI.create(value.endsWith("/") ? value : value + "/");
        if (uri.equals(URI.create(official))) return uri;
        if ("http".equals(uri.getScheme()) && ("127.0.0.1".equals(uri.getHost()) || "[::1]".equals(uri.getHost()))
                && uri.getPort() > 0 && uri.getRawUserInfo() == null && uri.getRawQuery() == null && uri.getRawFragment() == null) return uri;
        throw new IllegalArgumentException("기업개황의 공식 공급처 주소를 확인하세요.");
    }
}
