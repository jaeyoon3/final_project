package com.ssafy.enterprise.document;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.http.HttpStatus;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.web.server.ResponseStatusException;

class DocumentFileServiceTests {
    @TempDir Path directory;

    @Test
    void rejectsRelativeAndAbsolutePathsOutsideTheConfiguredStorage() throws IOException {
        Path storage = Files.createDirectory(directory.resolve("uploads"));
        Path outside = directory.resolve("outside.pdf");
        try (var pdf = new PDDocument()) {
            pdf.addPage(new PDPage());
            pdf.save(outside.toFile());
        }
        assertUnavailable(storage, "../outside.pdf");
        assertUnavailable(storage, outside.toAbsolutePath().toString());
    }

    @Test
    void rejectsDamagedOrOversizeCopiesBeforeReturningBytes() throws IOException {
        Path file = directory.resolve("document.pdf");
        Files.writeString(file, "%PDF-1.4\ninvalid");
        assertUnavailable(directory, "document.pdf");
        Files.write(file, new byte[10 * 1024 * 1024 + 1]);
        assertUnavailable(directory, "document.pdf");
    }

    private static void assertUnavailable(Path storage, String filePath) {
        var documents = mock(DocumentMapper.class);
        when(documents.findPdfByIdAndOwner(7L, 12L))
                .thenReturn(new DocumentMapper.StoredPdf("resume.pdf", filePath));
        var environment = new MockEnvironment().withProperty("app.documents.directory", storage.toString());
        var files = new DocumentFileService(documents, new PdfUploadService(), environment);
        assertThatExceptionOfType(ResponseStatusException.class)
                .isThrownBy(() -> files.readOwnedPdf(7L, 12L))
                .satisfies(ex -> assertThat(ex.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND));
    }
}
