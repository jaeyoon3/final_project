package com.ssafy.enterprise.guide.ai;

import java.io.ByteArrayOutputStream;
import java.io.IOException;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.encryption.AccessPermission;
import org.apache.pdfbox.pdmodel.encryption.StandardProtectionPolicy;

/** Real, blank PDFs for metadata and transport tests; never contains user data. */
public final class GuideTestPdf {

    private GuideTestPdf() {
    }

    public static byte[] bytes(int pages) {
        return bytes(pages, false);
    }

    static byte[] bytes(int pages, boolean encrypted) {
        try (var document = new PDDocument(); var output = new ByteArrayOutputStream()) {
            for (int page = 0; page < pages; page++) document.addPage(new PDPage());
            if (encrypted) {
                var protection = new StandardProtectionPolicy("owner-password", "user-password", new AccessPermission());
                protection.setEncryptionKeyLength(128);
                document.protect(protection);
            }
            document.save(output);
            return output.toByteArray();
        }
        catch (IOException exception) {
            throw new IllegalStateException("Cannot create a test PDF", exception);
        }
    }
}
