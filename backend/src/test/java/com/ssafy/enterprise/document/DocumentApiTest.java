package com.ssafy.enterprise.document;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.awt.image.BufferedImage;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.graphics.image.LosslessFactory;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.MockMvcPrint;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.ObjectMapper;

@Tag("integration")
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:document_api_test;MODE=MySQL;DB_CLOSE_DELAY=-1",
        "spring.sql.init.schema-locations=classpath:auth-pdf-test.sql,classpath:application-api-test.sql"})
@AutoConfigureMockMvc(print = MockMvcPrint.NONE)
@ActiveProfiles("test")
class DocumentApiTest {

    @TempDir
    static Path testDirectory;

    @DynamicPropertySource
    static void storageDirectory(DynamicPropertyRegistry registry) {
        registry.add("app.documents.directory", () -> testDirectory.resolve("documents").toString());
    }

    @Autowired
    MockMvc mvc;

    @Autowired
    ObjectMapper json;

    @Autowired
    DocumentFileService documentFiles;

    @Autowired
    DocumentManagementService library;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    PlatformTransactionManager transactions;

    @Test
    void savesRealUploadForAuthenticatedOwnerAndHidesItFromOtherAccount() throws Exception {
        String ownerToken = signupAndLogin("owner@example.com");
        String otherToken = signupAndLogin("other@example.com");
        Path pdf = createImageOnlyPdf();
        byte[] originalBytes = Files.readAllBytes(pdf);
        MockMultipartFile file = new MockMultipartFile("file", "portfolio.pdf", "application/pdf", originalBytes);

        String ownerJson = mvc.perform(get("/api/users/me").header(HttpHeaders.AUTHORIZATION, ownerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value("owner@example.com"))
                .andReturn().getResponse().getContentAsString();
        long ownerId = json.readTree(ownerJson).path("userId").asLong();
        String otherJson = mvc.perform(get("/api/users/me").header(HttpHeaders.AUTHORIZATION, otherToken))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        long otherUserId = json.readTree(otherJson).path("userId").asLong();
        assertThat(ownerId).isPositive().isNotEqualTo(otherUserId);
        mvc.perform(multipart("/api/documents").file(file)).andExpect(status().isUnauthorized());
        MockMultipartFile invalidFile = new MockMultipartFile("file", "invalid.pdf", "application/pdf",
                "not a PDF".getBytes(StandardCharsets.UTF_8));
        mvc.perform(multipart("/api/documents").file(invalidFile).header(HttpHeaders.AUTHORIZATION, ownerToken))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_PDF"));

        // 추출할 글자가 없는 스캔 PDF도 원본을 바꾸지 않고 보관하며, 본인만 조회할 수 있어야 한다.
        String response = mvc.perform(multipart("/api/documents").file(file)
                        .header(HttpHeaders.AUTHORIZATION, ownerToken))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.fileName").value("portfolio.pdf"))
                .andExpect(jsonPath("$.pages").doesNotExist())
                .andReturn().getResponse().getContentAsString();
        long id = json.readTree(response).path("documentId").asLong();
        assertThat(id).isPositive();

        mvc.perform(get("/api/documents/{id}", id).header(HttpHeaders.AUTHORIZATION, ownerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.documentId").value(id))
                .andExpect(jsonPath("$.fileName").value("portfolio.pdf"))
                .andExpect(jsonPath("$.filePath").doesNotExist());
        mvc.perform(get("/api/documents").header(HttpHeaders.AUTHORIZATION, ownerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].fileName").value("portfolio.pdf"));
        mvc.perform(get("/api/documents/{id}", id).header(HttpHeaders.AUTHORIZATION, otherToken))
                .andExpect(status().isNotFound());
        mvc.perform(get("/api/documents").header(HttpHeaders.AUTHORIZATION, otherToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));

        String contentUrl = "/api/documents/{id}/content";
        mvc.perform(get(contentUrl, id)).andExpect(status().isUnauthorized());
        mvc.perform(get(contentUrl, id).header(HttpHeaders.AUTHORIZATION, otherToken))
                .andExpect(status().isNotFound());
        mvc.perform(get(contentUrl, Long.MAX_VALUE).header(HttpHeaders.AUTHORIZATION, ownerToken))
                .andExpect(status().isNotFound());
        // 새 로그인에서도 같은 ID로 원본을 읽고 추가 파일을 만들지 않는다.
        mvc.perform(get(contentUrl, id).header(HttpHeaders.AUTHORIZATION, login("owner@example.com")))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.APPLICATION_PDF))
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
                .andExpect(header().string(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"document.pdf\""))
                .andExpect(content().bytes(originalBytes));

        // D가 호출할 내부 서비스로 원본을 열고, 업로드한 바이트와 일치하는지 확인한다.
        try (var original = documentFiles.openOwnedPdf(id, ownerId)) {
            assertThat(original.fileName()).isEqualTo("portfolio.pdf");
            assertThat(original.content().readAllBytes()).isEqualTo(originalBytes);
        }
        assertPdfNotFound(id, otherUserId);
        assertPdfNotFound(Long.MAX_VALUE, ownerId);

        Path storedFile = storedPath(id);
        assertThat(storedFile).isRegularFile();
        // DB 문서 행은 그대로 두고 테스트 파일만 지워, 디스크에서 원본이 사라진 상황을 재현한다.
        Files.delete(storedFile);
        assertPdfNotFound(id, ownerId);
        mvc.perform(get(contentUrl, id).header(HttpHeaders.AUTHORIZATION, ownerToken))
                .andExpect(status().isNotFound());
        mvc.perform(delete("/api/documents/{id}", id).header(HttpHeaders.AUTHORIZATION, ownerToken))
                .andExpect(status().isNoContent());
    }

    @Test
    void onlyOwnerMayRenameAndDeleteAndTheDisplayNameDoesNotChangeThePdf() throws Exception {
        String owner = signupAndLogin("manager@example.com");
        String other = signupAndLogin("bystander@example.com");
        long id = upload(owner);
        Path path = storedPath(id);
        byte[] original = Files.readAllBytes(path);
        jdbc.update("UPDATE documents SET created_at='2026-12-21 17:04:05' WHERE document_id=?", id);
        String url = "/api/documents/{id}";
        String body = json.writeValueAsString(Map.of("fileName", " 새 포트폴리오.PDF "));
        mvc.perform(patch(url, id).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isUnauthorized());
        mvc.perform(delete(url, id)).andExpect(status().isUnauthorized());
        for (long target : List.of(id, Long.MAX_VALUE)) {
            mvc.perform(patch(url, target).header(HttpHeaders.AUTHORIZATION, other)
                            .contentType(MediaType.APPLICATION_JSON).content(body))
                    .andExpect(status().isNotFound());
            mvc.perform(delete(url, target).header(HttpHeaders.AUTHORIZATION, other)).andExpect(status().isNotFound());
        }
        mvc.perform(patch(url, id).header(HttpHeaders.AUTHORIZATION, owner)
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.documentId").value(id))
                .andExpect(jsonPath("$.fileName").value("새 포트폴리오.PDF"))
                .andExpect(jsonPath("$.filePath").doesNotExist());
        mvc.perform(get("/api/documents").header(HttpHeaders.AUTHORIZATION, login("manager@example.com")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].fileName").value("새 포트폴리오.PDF"))
                .andExpect(jsonPath("$[0].createdAt").value("2026-12-22T02:04:05+09:00"))
                .andExpect(jsonPath("$[0].applicationCount").value(0))
                .andExpect(jsonPath("$[0].filePath").doesNotExist());
        assertThat(storedPath(id)).isEqualTo(path);
        assertThat(Files.readAllBytes(path)).isEqualTo(original);
        mvc.perform(delete(url, id).header(HttpHeaders.AUTHORIZATION, owner)).andExpect(status().isNoContent());
        assertThat(path).doesNotExist();
        try (var files = Files.list(path.getParent())) {
            assertThat(files.filter(file -> file.getFileName().toString().startsWith(".removing-"))).isEmpty();
        }
        mvc.perform(delete(url, id).header(HttpHeaders.AUTHORIZATION, owner)).andExpect(status().isNotFound());
        mvc.perform(get(url + "/content", id).header(HttpHeaders.AUTHORIZATION, owner)).andExpect(status().isNotFound());
        mvc.perform(get("/api/documents").header(HttpHeaders.AUTHORIZATION, owner))
                .andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void invalidNamesCannotChangeTheOriginal() throws Exception {
        String owner = signupAndLogin("invalid-name@example.com");
        long id = upload(owner);
        for (String name : List.of("", ".pdf", "...pdf", "a/b.pdf", "a\\b.pdf", "a.txt", "a\nb.pdf", "a".repeat(252) + ".pdf")) {
            mvc.perform(patch("/api/documents/{id}", id).header(HttpHeaders.AUTHORIZATION, owner)
                            .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(Map.of("fileName", name))))
                    .andExpect(status().isBadRequest());
        }
        mvc.perform(get("/api/documents/{id}", id).header(HttpHeaders.AUTHORIZATION, owner))
                .andExpect(jsonPath("$.fileName").value("sample.pdf"));
    }

    @Test
    void countsDistinctApplicationsAndPreservesDocumentsInOlderRevisions() throws Exception {
        String owner = signupAndLogin("applicant@example.com");
        long id = upload(owner);
        long userId = ownerOf(id);
        Path path = storedPath(id);
        jdbc.update("INSERT INTO companies(company_id,name) VALUES(123,'기업')");
        jdbc.update("INSERT INTO applications(application_id,user_id,company_id,job_title) VALUES(501,?,123,'서버'),(502,?,123,'웹')",
                userId, userId);
        jdbc.update("INSERT INTO application_documents VALUES(501,?), (502,?)", id, id);
        jdbc.update("INSERT INTO application_revisions(application_id,revision,posting_version,document_ids) VALUES(501,1,1,?),(501,2,1,?)",
                "[" + id + "]", "[9999," + id + "]");
        mvc.perform(get("/api/documents").header(HttpHeaders.AUTHORIZATION, owner))
                .andExpect(jsonPath("$[0].applicationCount").value(2));
        mvc.perform(delete("/api/documents/{id}", id).header(HttpHeaders.AUTHORIZATION, owner))
                .andExpect(status().isConflict());
        jdbc.update("DELETE FROM application_documents WHERE document_id=?", id);
        mvc.perform(get("/api/documents").header(HttpHeaders.AUTHORIZATION, owner))
                .andExpect(jsonPath("$[0].applicationCount").value(1));
        mvc.perform(delete("/api/documents/{id}", id).header(HttpHeaders.AUTHORIZATION, owner))
                .andExpect(status().isConflict());
        assertThat(path).isRegularFile();
        jdbc.update("DELETE FROM applications WHERE application_id IN (501,502)");
        mvc.perform(delete("/api/documents/{id}", id).header(HttpHeaders.AUTHORIZATION, owner))
                .andExpect(status().isNoContent());
    }

    @Test
    void restoresOriginalOnRollbackAndNeverRemovesFilesOutsideStorage() throws Exception {
        String owner = signupAndLogin("rollback@example.com");
        long id = upload(owner);
        long userId = ownerOf(id);
        Path original = storedPath(id);
        byte[] bytes = Files.readAllBytes(original);
        new TransactionTemplate(transactions).executeWithoutResult(status -> {
            library.delete(id, userId);
            assertThat(original).doesNotExist();
            status.setRollbackOnly();
        });
        assertThat(Files.readAllBytes(storedPath(id))).isEqualTo(bytes);
        Path outside = createImageOnlyPdf();
        jdbc.update("UPDATE documents SET file_path=? WHERE document_id=?", "../" + outside.getFileName(), id);
        mvc.perform(delete("/api/documents/{id}", id).header(HttpHeaders.AUTHORIZATION, owner))
                .andExpect(status().isNotFound());
        assertThat(ownerOf(id)).isEqualTo(userId);
        assertThat(outside).isRegularFile();
        assertThat(original).isRegularFile();
    }

    private long upload(String token) throws Exception {
        var pdf = new MockMultipartFile("file", "sample.pdf", "application/pdf", Files.readAllBytes(createImageOnlyPdf()));
        String response = mvc.perform(multipart("/api/documents").file(pdf).header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return json.readTree(response).path("documentId").asLong();
    }

    private Path storedPath(long id) {
        return testDirectory.resolve("documents").resolve(jdbc.queryForObject(
                "SELECT file_path FROM documents WHERE document_id=?", String.class, id));
    }

    private long ownerOf(long id) {
        return jdbc.queryForObject("SELECT user_id FROM documents WHERE document_id=?", Long.class, id);
    }

    private void assertPdfNotFound(long documentId, long userId) {
        assertThatExceptionOfType(ResponseStatusException.class)
                .isThrownBy(() -> {
                    try (var original = documentFiles.openOwnedPdf(documentId, userId)) {
                        // 예상과 달리 파일이 열려도 테스트가 종료될 때 리소스를 닫는다.
                        original.content().read();
                    }
                })
                .satisfies(exception -> assertThat(exception.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND));
    }

    @Test
    void updatesProfileRevokesOneTokenAndBlocksAllAccessAfterDeactivation() throws Exception {
        String email = "profile@example.com";
        String firstToken = signupAndLogin(email);
        String secondToken = login(email);
        String request = json.writeValueAsString(java.util.Map.of("name", "수정한 이름"));

        mvc.perform(patch("/api/users/me").contentType(MediaType.APPLICATION_JSON).content(request))
                .andExpect(status().isUnauthorized());
        mvc.perform(patch("/api/users/me").header(HttpHeaders.AUTHORIZATION, firstToken)
                        .contentType(MediaType.APPLICATION_JSON).content(request))
                .andExpect(status().isNoContent());
        mvc.perform(get("/api/users/me").header(HttpHeaders.AUTHORIZATION, secondToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("수정한 이름"))
                .andExpect(jsonPath("$.email").value(email));

        // 첫 번째 토큰만 폐기한다. 같은 회원이 다른 로그인에서 받은 토큰은 아직 유효하다.
        mvc.perform(post("/api/auth/logout").header(HttpHeaders.AUTHORIZATION, firstToken))
                .andExpect(status().isNoContent());
        mvc.perform(get("/api/users/me").header(HttpHeaders.AUTHORIZATION, firstToken))
                .andExpect(status().isUnauthorized());
        mvc.perform(get("/api/documents").header(HttpHeaders.AUTHORIZATION, secondToken))
                .andExpect(status().isOk());

        // 탈퇴가 처리되면 두 번째 토큰도 사용할 수 없고 올바른 비밀번호로도 다시 로그인할 수 없다.
        mvc.perform(delete("/api/users/me").header(HttpHeaders.AUTHORIZATION, secondToken))
                .andExpect(status().isNoContent());
        mvc.perform(get("/api/documents").header(HttpHeaders.AUTHORIZATION, secondToken))
                .andExpect(status().isUnauthorized());
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(new Login(email, "test-password"))))
                .andExpect(status().isUnauthorized());
    }

    private Path createImageOnlyPdf() throws Exception {
        Path path = Files.createTempFile(testDirectory, "scan-", ".pdf");
        try (PDDocument pdf = new PDDocument()) {
            PDPage page = new PDPage();
            pdf.addPage(page);
            var image = LosslessFactory.createFromImage(pdf, new BufferedImage(10, 10, BufferedImage.TYPE_INT_RGB));
            try (PDPageContentStream content = new PDPageContentStream(pdf, page)) {
                content.drawImage(image, 40, 40, 100, 100);
            }
            pdf.save(path.toFile());
        }
        return path;
    }

    private String signupAndLogin(String email) throws Exception {
        mvc.perform(post("/api/auth/signup").contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(new Signup(email, "test-password", "Test User"))))
                .andExpect(status().isCreated());
        return login(email);
    }

    private String login(String email) throws Exception {
        String response = mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(new Login(email, "test-password"))))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return "Bearer " + json.readTree(response).path("accessToken").asString();
    }

    private record Signup(String email, String password, String name) {
    }

    private record Login(String email, String password) {
    }
}
