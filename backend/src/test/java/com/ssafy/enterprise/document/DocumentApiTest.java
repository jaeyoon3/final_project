package com.ssafy.enterprise.document;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.awt.image.BufferedImage;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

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
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.ObjectMapper;

@Tag("integration")
@SpringBootTest
@AutoConfigureMockMvc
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

    @Test
    void enforcesTenPerMemberAndDeletesOnlySelectedOriginal() throws Exception {
        String token=signupAndLogin("quota-owner@example.com"), other=signupAndLogin("quota-other@example.com");
        byte[] bytes=Files.readAllBytes(createImageOnlyPdf());
        var ids=new java.util.ArrayList<Long>();
        for(int i=0;i<10;i++){
            String response=mvc.perform(multipart("/api/documents").file(new MockMultipartFile("file","quota-"+i+".pdf","application/pdf",bytes))
                    .header(HttpHeaders.AUTHORIZATION,token)).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
            ids.add(json.readTree(response).path("documentId").asLong());
        }
        mvc.perform(get("/api/documents/quota").header(HttpHeaders.AUTHORIZATION,token))
                .andExpect(status().isOk()).andExpect(jsonPath("$.maxDocuments").value(10)).andExpect(jsonPath("$.remaining").value(0));
        mvc.perform(get("/api/documents/quota").header(HttpHeaders.AUTHORIZATION,other))
                .andExpect(jsonPath("$.remaining").value(10));
        mvc.perform(multipart("/api/documents").file(new MockMultipartFile("file","extra.pdf","application/pdf",bytes))
                .header(HttpHeaders.AUTHORIZATION,token)).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("DOCUMENT_LIMIT_REACHED"));
        long id=ids.remove(0);
        mvc.perform(delete("/api/documents/{id}",id).header(HttpHeaders.AUTHORIZATION,other)).andExpect(status().isNotFound());
        mvc.perform(delete("/api/documents/{id}",id)).andExpect(status().isUnauthorized());
        var dir=testDirectory.resolve("documents");
        long before;try(var files=Files.list(dir)){before=files.count();}
        mvc.perform(delete("/api/documents/{id}",id).header(HttpHeaders.AUTHORIZATION,token)).andExpect(status().isNoContent());
        try(var files=Files.list(dir)){assertThat(files.count()).isEqualTo(before-1);}
        mvc.perform(delete("/api/documents/{id}",id).header(HttpHeaders.AUTHORIZATION,token)).andExpect(status().isNoContent());
        mvc.perform(get("/api/documents/{id}/file",id).header(HttpHeaders.AUTHORIZATION,token)).andExpect(status().isNotFound());
        mvc.perform(get("/api/documents/quota").header(HttpHeaders.AUTHORIZATION,token)).andExpect(jsonPath("$.remaining").value(1));
        String response=mvc.perform(multipart("/api/documents").file(new MockMultipartFile("file","replacement.pdf","application/pdf",bytes))
                .header(HttpHeaders.AUTHORIZATION,token)).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        ids.add(json.readTree(response).path("documentId").asLong());
        for(long document:ids)mvc.perform(delete("/api/documents/{id}",document).header(HttpHeaders.AUTHORIZATION,token)).andExpect(status().isNoContent());
    }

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

        // PDF 뷰어에는 소유자 원본만 PDF 바이트로 제공하고 브라우저 캐시에 남기지 않는다.
        mvc.perform(get("/api/documents/{id}/file", id).header(HttpHeaders.AUTHORIZATION, ownerToken))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.APPLICATION_PDF))
                .andExpect(content().bytes(originalBytes))
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"));
        mvc.perform(get("/api/documents/{id}/file", id).header(HttpHeaders.AUTHORIZATION, otherToken))
                .andExpect(status().isNotFound());
        mvc.perform(get("/api/documents/{id}/file", id)).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/documents/{id}/file", Long.MAX_VALUE).header(HttpHeaders.AUTHORIZATION, ownerToken))
                .andExpect(status().isNotFound());

        // D가 호출할 내부 서비스로 원본을 열고, 업로드한 바이트와 일치하는지 확인한다.
        try (var original = documentFiles.openOwnedPdf(id, ownerId)) {
            assertThat(original.fileName()).isEqualTo("portfolio.pdf");
            assertThat(original.content().readAllBytes()).isEqualTo(originalBytes);
        }
        assertPdfNotFound(id, otherUserId);
        assertPdfNotFound(Long.MAX_VALUE, ownerId);

        Path storedFile;
        try (var files = Files.list(testDirectory.resolve("documents"))) {
            var storedFiles = files.toList();
            assertThat(storedFiles).hasSize(1);
            storedFile = storedFiles.getFirst();
        }
        // DB 문서 행은 그대로 두고 테스트 파일만 지워, 디스크에서 원본이 사라진 상황을 재현한다.
        Files.delete(storedFile);
        assertPdfNotFound(id, ownerId);
        mvc.perform(get("/api/documents/{id}/file", id).header(HttpHeaders.AUTHORIZATION, ownerToken))
                .andExpect(status().isNotFound());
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
        Path path = testDirectory.resolve("scan.pdf");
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
