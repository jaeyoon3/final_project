package com.ssafy.enterprise.guide.ai;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.annotation.Transactional;

import com.ssafy.enterprise.guide.dto.GuideGenerationInput.UserDocument;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@Tag("integration")
@SpringBootTest(properties = {
        "integration.guide.linked-document=true",
        "spring.datasource.url=jdbc:h2:mem:guide_link_test;MODE=MySQL;DB_CLOSE_DELAY=-1"
})
@ActiveProfiles("test")
@Transactional
class LinkedGuideDocumentTests {

    @TempDir
    static Path directory;

    @DynamicPropertySource
    static void storageDirectory(DynamicPropertyRegistry registry) {
        registry.add("app.documents.directory", () -> directory.resolve("uploads").toString());
    }

    @BeforeAll
    static void createApplicationTables(@Autowired JdbcTemplate db) {
        db.execute("CREATE TABLE applications (application_id BIGINT PRIMARY KEY, user_id BIGINT NOT NULL)");
        db.execute("""
                CREATE TABLE application_documents (
                    application_id BIGINT NOT NULL, document_id BIGINT NOT NULL,
                    PRIMARY KEY (application_id, document_id))
                """);
    }

    @Autowired JdbcTemplate db;
    @Autowired LinkedGuideDocumentService links;
    private LocalPdfLoader loader;
    private byte[] uploadedBytes;

    @BeforeEach
    void setUp() throws IOException {
        var uploads = Files.createDirectories(directory.resolve("uploads"));
        uploadedBytes = GuideTestPdf.bytes(2);
        var stored = Files.createTempFile(uploads, "career-pdf-", ".pdf");
        Files.write(stored, uploadedBytes);
        db.update("""
                INSERT INTO users (user_id, email, password_hash, name)
                VALUES (1, 'owner@example.test', 'fixture', 'owner'), (2, 'other@example.test', 'fixture', 'other')
                """);
        db.update("INSERT INTO applications VALUES (31, 1), (32, 1), (33, 2)");
        db.update("""
                INSERT INTO documents (document_id, user_id, document_type, file_name, file_path)
                VALUES (17, 1, 'PDF', 'portfolio.pdf', ?)
                """, stored.getFileName().toString());
        db.update("INSERT INTO application_documents VALUES (31, 17), (33, 17)");
        loader = new LocalPdfLoader(directory.resolve("standalone-demo").toString(), Optional.of(links));
    }

    @Test
    void readsStoredBytesAndOriginalDisplayNameUsingOnlyIds() {
        var pdf = loader.load(31, new UserDocument(17L, null, null, 2, "F1"));
        assertThat(pdf.bytes()).isEqualTo(uploadedBytes);
        assertThat(pdf.fileName()).isEqualTo("portfolio.pdf");
        assertThat(pdf.pageCount()).isEqualTo(2);
    }

    @Test
    void ignoresStaleClientFilenameAndPath() {
        var pdf = loader.load(31, new UserDocument(17L, "old-name.pdf", "old-location.pdf", 1, "F1"));
        assertThat(pdf.bytes()).isEqualTo(uploadedBytes);
        assertThat(pdf.fileName()).isEqualTo("portfolio.pdf");
    }

    @Test
    void requiresBothApplicationLinkAndSameOwner() {
        var document = new UserDocument(17L, null, null, null, "F1");
        for (long applicationId : new long[] {32, 33}) {
            assertThatThrownBy(() -> loader.load(applicationId, document))
                    .isInstanceOf(GuideGenerationException.class)
                    .hasMessage("The linked PDF is unavailable for this application.");
        }
    }

    @Test
    void storedFileMustBeInsideUploadDirectory() throws IOException {
        Files.write(directory.resolve("elsewhere.pdf"), uploadedBytes);
        db.update("UPDATE documents SET file_path = ? WHERE document_id = 17", "../elsewhere.pdf");
        assertThatThrownBy(() -> loader.load(31, new UserDocument(17L, null, null, null, "F1")))
                .isInstanceOf(GuideGenerationException.class)
                .hasMessage("The linked PDF is unavailable for this application.");
    }
}
