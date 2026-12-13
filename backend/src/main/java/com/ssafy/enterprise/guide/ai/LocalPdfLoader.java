package com.ssafy.enterprise.guide.ai;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

import org.apache.pdfbox.Loader;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import com.ssafy.enterprise.guide.dto.GuideGenerationInput;

@Component
@Profile("gms")
public class LocalPdfLoader {

    private static final long MAX_BYTES = 10 * 1024 * 1024;
    private final Path storageRoot;

    public LocalPdfLoader(@Value("${guide.storage-root:./local-data/documents}") String storageRoot) {
        this.storageRoot = Path.of(storageRoot);
    }

    public LoadedPdf load(GuideGenerationInput.UserDocument document) {
        try {
            Path root = storageRoot.toRealPath();
            Path pdf = Path.of(document.localFilePath()).toRealPath();
            if (!pdf.startsWith(root) || !Files.isRegularFile(pdf)
                    || !pdf.getFileName().toString().equals(document.fileName())) {
                throw invalid("PDF must match its filename and remain inside the document storage root.");
            }
            if (Files.size(pdf) > MAX_BYTES) {
                throw invalid("PDF exceeds the 10 MiB local demo limit.");
            }
            byte[] bytes = Files.readAllBytes(pdf);
            if (bytes.length < 5 || bytes.length > MAX_BYTES
                    || !new String(bytes, 0, 5, StandardCharsets.US_ASCII).equals("%PDF-")) {
                throw invalid("A PDF file is required.");
            }
            int pageCount;
            // Read document structure only. No text extraction, OCR, rendering or PDF rewriting.
            try (var pdfDocument = Loader.loadPDF(bytes)) {
                if (pdfDocument.isEncrypted()) {
                    throw invalid("Encrypted PDFs are not supported.");
                }
                pageCount = pdfDocument.getNumberOfPages();
            }
            if (pageCount < 1) {
                throw invalid("PDF must contain at least one page.");
            }
            if (document.page() != null && (document.page() < 1 || document.page() > pageCount)) {
                throw invalid("Selected PDF page does not exist.");
            }
            String hash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
            return new LoadedPdf(bytes, hash, pageCount);
        }
        catch (IOException | NoSuchAlgorithmException | IllegalArgumentException exception) {
            throw invalid("Cannot read the PDF from the configured document storage root.");
        }
    }

    private static GuideGenerationException invalid(String message) {
        return new GuideGenerationException("ERR_INVALID_INPUT", message);
    }

    public record LoadedPdf(byte[] bytes, String sha256, int pageCount) {
    }
}
