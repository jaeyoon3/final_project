package com.ssafy.enterprise.document;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;

import org.apache.pdfbox.Loader;
import org.springframework.core.env.Environment;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

/** 문서 업로드와 원본 조회가 동일한 서버 저장 폴더를 사용하도록 관리한다. */
@Service
public class DocumentFileService {

    private static final int MAX_PDF_BYTES = 10 * 1024 * 1024;
    private final DocumentMapper documents;
    private final PdfUploadService uploads;
    private final Path storageDirectory;

    DocumentFileService(DocumentMapper documents, PdfUploadService uploads, Environment environment) {
        this.documents = documents;
        this.uploads = uploads;
        this.storageDirectory = Path.of(environment.getRequiredProperty("app.documents.directory"))
                .toAbsolutePath().normalize();
    }

    Path storePdf(MultipartFile file) throws IOException {
        return uploads.storePdf(file, storageDirectory);
    }

    /** 지원 준비에서 재사용할 원본만 반환한다. 보관 파일이 바뀌거나 손상된 경우에는 전송하지 않는다. */
    byte[] readOwnedPdf(long documentId, long authenticatedUserId) {
        try (var original = openOwnedPdf(documentId, authenticatedUserId)) {
            byte[] bytes = original.content().readNBytes(MAX_PDF_BYTES + 1);
            if (bytes.length == 0 || bytes.length > MAX_PDF_BYTES) throw documentNotFound();
            try (var pdf = Loader.loadPDF(bytes)) {
                if (pdf.getNumberOfPages() < 1) throw documentNotFound();
            }
            return bytes;
        } catch (IOException exception) {
            throw documentNotFound();
        }
    }

    /**
     * 인증된 회원이 소유한 PDF 원본을 연다.
     * 호출자는 요청에 들어온 사용자 ID 대신 인증에서 확인한 회원 ID를 넘겨야 한다.
     * 반환값은 try-with-resources로 사용해 PDF를 전송한 뒤 파일 스트림을 닫는다.
     */
    public OwnedPdf openOwnedPdf(long documentId, long authenticatedUserId) throws IOException {
        // 파일을 열기 전에 DB에서 문서 ID와 소유자를 함께 확인한다.
        // 문서가 없을 때와 다른 회원의 문서일 때 같은 응답을 사용해 문서 존재 여부를 숨긴다.
        DocumentMapper.StoredPdf storedPdf = documents.findPdfByIdAndOwner(documentId, authenticatedUserId);
        if (storedPdf == null || storedPdf.filePath() == null || storedPdf.filePath().isBlank()) {
            throw documentNotFound();
        }

        try {
            Path relativePath = Path.of(storedPdf.filePath());
            Path candidate = storageDirectory.resolve(relativePath).normalize();
            if (relativePath.isAbsolute() || !candidate.startsWith(storageDirectory)) {
                throw documentNotFound();
            }

            // 저장 폴더 안에서 다른 회원의 파일을 가리키는 링크도 허용하지 않는다.
            Path realDirectory = storageDirectory.toRealPath();
            Path realFile = candidate.toRealPath();
            if (!realFile.startsWith(realDirectory) || !realFile.equals(realDirectory.resolve(relativePath).normalize())
                    || !Files.isRegularFile(realFile, LinkOption.NOFOLLOW_LINKS)) {
                throw documentNotFound();
            }
            return new OwnedPdf(storedPdf.fileName(), Files.newInputStream(realFile, LinkOption.NOFOLLOW_LINKS));
        } catch (NoSuchFileException | InvalidPathException exception) {
            // DB에 문서 정보만 남아 있거나 저장 경로가 유효하지 않으면 원본을 제공할 수 없다.
            throw documentNotFound();
        }
    }

    private ResponseStatusException documentNotFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "PDF 원본을 찾을 수 없습니다.");
    }

    /** AI 분석 요청에 첨부할 원본 파일명과 스트림이다. 서버 경로는 외부에 전달하지 않는다. */
    public record OwnedPdf(String fileName, InputStream content) implements AutoCloseable {

        @Override
        public void close() throws IOException {
            content.close();
        }
    }
}
