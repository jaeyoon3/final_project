package com.ssafy.enterprise.guide.ai;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

import org.apache.pdfbox.Loader;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import com.ssafy.enterprise.guide.dto.GuideGenerationInput;

@Component
@Profile("gms")
public class LocalPdfLoader {

    private static final int MAX_BYTES = 10 * 1024 * 1024;
    private final Path storageRoot;
    private final LinkedGuideDocumentService linkedDocuments;
    private final boolean useLinkedDocumentForJob;

    @Autowired
    LocalPdfLoader(@Value("${guide.storage-root:./local-data/documents}") String storageRoot,
                   LinkedGuideDocumentService linkedDocuments,
                   @Value("${integration.guide.linked-document:false}") boolean useLinkedDocumentForJob) {
        this.storageRoot = Path.of(storageRoot);
        this.linkedDocuments = linkedDocuments;
        this.useLinkedDocumentForJob = useLinkedDocumentForJob;
    }

    public LocalPdfLoader(String storageRoot) {
        this(storageRoot, null, false);
    }

    public LoadedPdf load(long applicationId, GuideGenerationInput.UserDocument document) {
        if (!useLinkedDocumentForJob) {
            return load(document);
        }
        return loadLinked(applicationId, document, null);
    }

    LoadedPdf loadForOwner(long applicationId, GuideGenerationInput.UserDocument document, long ownerId) {
        return loadLinked(applicationId, document, ownerId);
    }

    private LoadedPdf loadLinked(long applicationId, GuideGenerationInput.UserDocument document, Long ownerId) {
        try (var original = linkedDocuments.open(applicationId, document.documentId(), ownerId)) {
            return readPdf(original.content(), original.fileName(), document.page());
        }
        catch (IOException exception) {
            throw invalid("Cannot read the linked PDF from the configured document storage root.");
        }
    }

    public LoadedPdf load(GuideGenerationInput.UserDocument document) {
        if (document.localFilePath() == null || document.fileName() == null) {
            throw invalid("A local PDF path and filename are required.");
        }
        try {
            Path root = storageRoot.toRealPath();
            Path pdf = Path.of(document.localFilePath()).toRealPath();
            if (!pdf.startsWith(root) || !Files.isRegularFile(pdf)
                    || !pdf.getFileName().toString().equals(document.fileName())) {
                throw invalid("PDF must match its filename and remain inside the document storage root.");
            }
            try (InputStream content = Files.newInputStream(pdf)) {
                return readPdf(content, document.fileName(), document.page());
            }
        }
        catch (IOException | IllegalArgumentException exception) {
            throw invalid("Cannot read the PDF from the configured document storage root.");
        }
    }

    private static LoadedPdf readPdf(InputStream content, String fileName, Integer selectedPage) throws IOException {
        byte[] bytes = content.readNBytes(MAX_BYTES + 1);
        if (bytes.length > MAX_BYTES) {
            throw invalid("PDF exceeds the 10 MiB limit.");
        }
        if (bytes.length < 5 || !new String(bytes, 0, 5, StandardCharsets.US_ASCII).equals("%PDF-")) {
            throw invalid("A PDF file is required.");
        }
        int pageCount;
        try (var pdfDocument = Loader.loadPDF(bytes)) {
            if (pdfDocument.isEncrypted()) {
                throw invalid("Encrypted PDFs are not supported.");
            }
            pageCount = pdfDocument.getNumberOfPages();
        }
        if (pageCount < 1) {
            throw invalid("PDF must contain at least one page.");
        }
        if (selectedPage != null && (selectedPage < 1 || selectedPage > pageCount)) {
            throw invalid("Selected PDF page does not exist.");
        }
        try {
            String hash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
            return new LoadedPdf(bytes, hash, pageCount, fileName);
        }
        catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 unavailable", exception);
        }
    }

    private static GuideGenerationException invalid(String message) {
        return new GuideGenerationException("ERR_INVALID_INPUT", message);
    }

    public record LoadedPdf(byte[] bytes, String sha256, int pageCount, String fileName) {
    }
}
