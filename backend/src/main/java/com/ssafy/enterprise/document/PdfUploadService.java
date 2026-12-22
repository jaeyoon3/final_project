package com.ssafy.enterprise.document;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.encryption.InvalidPasswordException;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

@Service
public class PdfUploadService {

    /**
     * 업로드한 바이트를 원본 그대로 보관하고, PDFBox가 열 수 있는지 확인한다.
     * 검증에 실패하면 방금 만든 파일을 정리한다. 성공 시 호출자가 반환된 경로를 DB 문서 정보에 연결한다.
     */
    Path storePdf(MultipartFile file, Path directory) throws IOException {
        if (file.isEmpty()) {
            throw new InvalidPdfException("EMPTY_FILE", "업로드한 파일이 비어 있습니다.");
        }

        // 원본 파일명에는 경로 문자열이 들어올 수 있다. 서버가 생성한 이름으로 요청별 파일을 분리한다.
        Files.createDirectories(directory);
        // createTempFile은 충돌 없는 이름을 생성한다. 검증을 통과하면 이 파일을 원본 보관에 계속 사용한다.
        Path storedPdf = Files.createTempFile(directory, "career-pdf-", ".pdf");
        try {
            // 파일 전체를 자바 바이트 배열에 한 번 더 담지 않고 스트림으로 옮긴다.
            try (InputStream input = file.getInputStream();
                    OutputStream output = Files.newOutputStream(storedPdf)) {
                input.transferTo(output);
            }
            validatePdf(storedPdf);
            return storedPdf;
        } catch (IOException | RuntimeException exception) {
            // 잘못된 PDF가 저장 폴더에 남지 않게 하고, 정리 오류로 최초 실패 원인을 덮지 않는다.
            try {
                Files.deleteIfExists(storedPdf);
            } catch (IOException cleanupException) {
                exception.addSuppressed(cleanupException);
            }
            throw exception;
        }
    }

    private void validatePdf(Path path) throws IOException {
        // 파일명이나 MIME 타입만 믿지 않고 PDFBox로 실제 PDF를 열어본다.
        // 텍스트 추출 결과를 요구하지 않으므로 이미지로만 된 PDF도 보관할 수 있다.
        try (PDDocument pdf = Loader.loadPDF(path.toFile())) {
            if (pdf.getNumberOfPages() == 0) {
                throw new InvalidPdfException("INVALID_PDF", "페이지가 없는 PDF입니다.");
            }
        } catch (InvalidPdfException exception) {
            throw exception;
        } catch (InvalidPasswordException exception) {
            throw new InvalidPdfException("RESTRICTED_PDF", "암호가 설정된 PDF입니다.", exception);
        } catch (IOException exception) {
            throw new InvalidPdfException("INVALID_PDF", "파일을 PDF로 열 수 없습니다.", exception);
        }
    }

    static class InvalidPdfException extends IOException {

        private final String code;

        InvalidPdfException(String code, String message) {
            this(code, message, null);
        }

        InvalidPdfException(String code, String message, Throwable cause) {
            super(message, cause);
            this.code = code;
        }

        String code() {
            return code;
        }
    }
}
