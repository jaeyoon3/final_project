package com.ssafy.enterprise.document;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

/**
 * 로그인한 회원의 PDF 업로드와 문서 정보 조회를 처리한다.
 * 파일은 DocumentFileService에 맡기고, 문서 소유자와 저장 위치는 DocumentMapper가 DB에 기록한다.
 */
@RestController
@RequestMapping("/api/documents")
class DocumentController {

    private static final int MAX_PDF_BYTES = 10 * 1024 * 1024;

    private final DocumentFileService files;
    private final DocumentMapper documents;

    private final DocumentManagementService management;
    DocumentController(DocumentFileService files, DocumentMapper documents, DocumentManagementService management) {
        this.files = files;
        this.documents = documents;
        this.management = management;
    }

    /**
     * multipart/form-data의 file 항목을 받아 PDF 원본과 문서 정보를 저장한다.
     * 응답에는 생성된 문서 ID와 화면에 표시할 원본 파일명을 담는다.
     */
    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    DocumentMapper.DocumentSummary upload(@AuthenticationPrincipal Jwt jwt, @RequestParam("file") MultipartFile file)
            throws IOException {
        return management.upload(Long.parseLong(jwt.getSubject()),file);
    }

    @GetMapping("/quota")
    DocumentManagementService.Quota quota(@AuthenticationPrincipal Jwt jwt){
        return management.quota(Long.parseLong(jwt.getSubject()));
    }

    @DeleteMapping("/{documentId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(@AuthenticationPrincipal Jwt jwt,@PathVariable long documentId)throws IOException{
        management.delete(Long.parseLong(jwt.getSubject()),documentId);
    }

    @ExceptionHandler(DocumentManagementService.DocumentPolicyException.class)
    ResponseEntity<Map<String,String>> policy(DocumentManagementService.DocumentPolicyException ex){
        return ResponseEntity.status(ex.status).body(Map.of("code",ex.code,"message",ex.getMessage()));
    }

    /** 로그인한 회원이 소유한 문서의 ID와 파일명만 조회한다. */
    @GetMapping
    List<DocumentMapper.DocumentSummary> list(@AuthenticationPrincipal Jwt jwt) {
        return documents.findAllByOwner(Long.parseLong(jwt.getSubject()));
    }

    @GetMapping("/{documentId}")
    DocumentMapper.DocumentSummary detail(@AuthenticationPrincipal Jwt jwt, @PathVariable("documentId") long documentId) {
        // 소유자가 다르거나 문서가 없으면 동일하게 404로 응답한다.
        DocumentMapper.DocumentSummary document = documents.findByIdAndOwner(documentId, Long.parseLong(jwt.getSubject()));
        if (document == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        return document;
    }

    /** 저장 경로나 타인의 문서 존재 여부를 노출하지 않고 본인 PDF 원본을 반환한다. */
    @GetMapping(value = "/{documentId}/file", produces = MediaType.APPLICATION_PDF_VALUE)
    ResponseEntity<byte[]> original(@AuthenticationPrincipal Jwt jwt, @PathVariable("documentId") long documentId)
            throws IOException {
        long userId = Long.parseLong(jwt.getSubject());
        // 기존 원본 조회 서비스가 소유권과 실제 저장 경로를 검사한다.
        try (var pdf = files.openOwnedPdf(documentId, userId)) {
            byte[] body = pdf.content().readNBytes(MAX_PDF_BYTES + 1);
            if (body.length > MAX_PDF_BYTES) {
                throw new ResponseStatusException(HttpStatus.PAYLOAD_TOO_LARGE, "PDF 원본 크기가 10MB를 초과합니다.");
            }
            String safeName = pdf.fileName().replaceAll("[\\p{Cntrl}/\\\\]", "_");
            return ResponseEntity.ok()
                    .contentType(MediaType.APPLICATION_PDF)
                    .contentLength(body.length)
                    .cacheControl(CacheControl.noStore())
                    .header(HttpHeaders.CONTENT_DISPOSITION,
                            ContentDisposition.inline().filename(safeName, StandardCharsets.UTF_8).build().toString())
                    .header("X-Content-Type-Options", "nosniff")
                    .body(body);
        }
    }

    @ExceptionHandler(PdfUploadService.InvalidPdfException.class)
    ResponseEntity<Map<String, String>> invalidPdf(PdfUploadService.InvalidPdfException exception) {
        return ResponseEntity.badRequest().body(Map.of("code", exception.code(), "message", exception.getMessage()));
    }
}
