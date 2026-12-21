package com.ssafy.enterprise.company;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import javax.net.ssl.HttpsURLConnection;
import org.springframework.boot.*;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "company.import-source")
public class DirectoryImportCommand implements ApplicationRunner {
    private static final String DART = "https://opendart.fss.or.kr/api/corpCode.xml";
    private final CorpDirectory directory;
    private final Environment environment;

    public DirectoryImportCommand(CorpDirectory directory, Environment environment) {
        this.directory = directory;
        this.environment = environment;
    }

    @Override
    public void run(ApplicationArguments args) throws Exception {
        String source = environment.getRequiredProperty("company.import-source");
        int rows;
        if ("file".equals(source)) {
            rows = directory.importFile(Path.of(environment.getRequiredProperty("company.import-file")));
        } else if ("dart".equals(source)) {
            String key = environment.getProperty("OPENDART_API_KEY", "").strip();
            if (key.isEmpty()) throw new IllegalArgumentException("OPENDART_API_KEY를 설정하세요.");
            Path temp = Files.createTempFile("corp-directory-", ".zip");
            try {
                download(key, temp);
                rows = directory.importFile(temp);
            } finally {
                Files.deleteIfExists(temp);
            }
        } else {
            throw new IllegalArgumentException("company.import-source는 file 또는 dart입니다.");
        }
        System.out.printf("기업 목록 반영 완료 · 입력 %d행 · source=%s%n", rows, source);
    }

    private void download(String key, Path target) throws IOException {
        var url = URI.create(DART + "?crtfc_key=" + URLEncoder.encode(key, StandardCharsets.UTF_8)).toURL();
        var connection = (HttpsURLConnection) url.openConnection();
        connection.setInstanceFollowRedirects(false);
        connection.setConnectTimeout(10_000);
        connection.setReadTimeout(45_000);
        try {
            int status = connection.getResponseCode();
            if (status != 200) throw new DartResponseException("OpenDART HTTP " + status);
            try (var in = connection.getInputStream(); var out = Files.newOutputStream(target)) {
                byte[] buffer = new byte[16384];
                long total = 0;
                int read;
                while ((read = in.read(buffer)) != -1) {
                    total += read;
                    if (total > CorpDirectory.ZIP_LIMIT) throw new DartResponseException("기업 목록 ZIP 용량 한도 초과");
                    out.write(buffer, 0, read);
                }
            }
        } catch (DartResponseException e) {
            throw e;
        } catch (IOException e) {
            // HTTP exceptions may include the request URL, whose query contains the key.
            throw new IOException("OpenDART 기업 목록 다운로드 실패 (" + e.getClass().getSimpleName() + ")");
        } finally {
            connection.disconnect();
        }
    }

    private static class DartResponseException extends IOException {
        DartResponseException(String message) { super(message); }
    }
}
