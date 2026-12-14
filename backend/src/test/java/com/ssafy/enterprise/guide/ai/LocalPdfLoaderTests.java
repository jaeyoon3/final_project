package com.ssafy.enterprise.guide.ai;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.ssafy.enterprise.guide.dto.GuideGenerationInput;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class LocalPdfLoaderTests {

    @TempDir
    Path storage;

    @Test
    void countsPagesAndPreservesOriginalPdfBytes() throws IOException, NoSuchAlgorithmException {
        byte[] bytes = GuideTestPdf.bytes(3);
        var input = document(bytes, 3);
        var result = new LocalPdfLoader(storage.toString()).load(input);
        assertThat(result.pageCount()).isEqualTo(3);
        assertThat(result.bytes()).isEqualTo(bytes);
        assertThat(result.sha256()).isEqualTo(HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes)));
        assertThat(Files.readAllBytes(Path.of(input.localFilePath()))).isEqualTo(bytes);
    }

    @Test
    void rejectsSelectedPageBeyondActualPageCount() throws IOException {
        var input = document(GuideTestPdf.bytes(3), 4);
        assertThatThrownBy(() -> new LocalPdfLoader(storage.toString()).load(input))
                .isInstanceOf(GuideGenerationException.class).hasMessageContaining("page does not exist")
                .satisfies(error -> assertThat(((GuideGenerationException) error).code()).isEqualTo("ERR_INVALID_INPUT"));
    }

    @Test
    void rejectsBrokenPdfEvenIfItStartsWithPdfHeader() throws IOException {
        var input = document("%PDF-1.4\nbroken".getBytes(StandardCharsets.US_ASCII), null);
        assertInvalid(input);
    }

    @Test
    void rejectsPasswordProtectedPdf() throws IOException {
        assertInvalid(document(GuideTestPdf.bytes(1, true), null));
    }

    @Test
    void rejectsPdfWithoutPages() throws IOException {
        assertInvalid(document(GuideTestPdf.bytes(0), null));
    }

    private void assertInvalid(GuideGenerationInput.UserDocument input) {
        assertThatThrownBy(() -> new LocalPdfLoader(storage.toString()).load(input))
                .isInstanceOf(GuideGenerationException.class)
                .satisfies(error -> assertThat(((GuideGenerationException) error).code()).isEqualTo("ERR_INVALID_INPUT"));
    }

    private GuideGenerationInput.UserDocument document(byte[] bytes, Integer selectedPage) throws IOException {
        Path file = storage.resolve("fixture.pdf");
        Files.write(file, bytes);
        return new GuideGenerationInput.UserDocument(17L, "fixture.pdf", file.toString(), selectedPage, "F1");
    }
}
