package com.ssafy.enterprise.guide.ai;

import java.io.ByteArrayOutputStream;
import java.io.IOException;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.apache.pdfbox.pdmodel.encryption.AccessPermission;
import org.apache.pdfbox.pdmodel.encryption.StandardProtectionPolicy;

/** Real PDFs for metadata, transport and citation tests. No user data. */
public final class GuideTestPdf {

    private GuideTestPdf() {
    }

    public static byte[] bytes(int pages) {
        return bytes(pages, false);
    }

    static byte[] withText(String... pages) throws IOException {
        try (var document = new PDDocument(); var output = new ByteArrayOutputStream()) {
            var font = new PDType1Font(Standard14Fonts.FontName.HELVETICA);
            for (var text : pages) {
                var page = new PDPage();
                document.addPage(page);
                try (var content = new PDPageContentStream(document, page)) {
                    content.beginText();
                    content.setFont(font, 12);
                    content.newLineAtOffset(60, 720);
                    content.showText(text);
                    content.endText();
                }
            }
            document.save(output);
            return output.toByteArray();
        }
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
