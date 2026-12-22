package com.ssafy.enterprise.document;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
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
@SecurityRequirement(name = "memberJwt")
class DocumentController {

    private final DocumentFileService files;
    private final DocumentMapper documents;
    private final DocumentManagementService library;

    DocumentController(DocumentFileService files, DocumentMapper documents, DocumentManagementService library) {
        this.files = files;
        this.documents = documents;
        this.library = library;
    }

    /**
     * multipart/form-data의 file 항목을 받아 PDF 원본과 문서 정보를 저장한다.
     * 응답에는 생성된 문서 ID와 화면에 표시할 원본 파일명을 담는다.
     */
    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    DocumentMapper.DocumentSummary upload(@AuthenticationPrincipal Jwt jwt, @RequestParam("file") MultipartFile file)
            throws IOException {
        // 요청 본문에서 소유자 ID를 받지 않는다. Spring Security가 확인한 JWT의 회원 ID를 사용한다.
        long userId = Long.parseLong(jwt.getSubject());
        String fileName = file.getOriginalFilename();
        if (fileName == null || fileName.isBlank() || fileName.length() > 255) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "올바른 파일명이 필요합니다.");
        }

        Path storedPdf = files.storePdf(file);
        Map<String, Object> row = new HashMap<>();
        try {
            // 파일명은 화면 표시용으로만 쓴다. 저장 경로와 소유자 ID는 서버에서 결정한다.
            row.put("userId", userId);
            row.put("fileName", fileName);
            // 절대 경로 대신 설정된 저장 폴더를 기준으로 한 상대 경로를 기록한다.
            row.put("filePath", storedPdf.getFileName().toString());
            documents.insert(row);
        } catch (RuntimeException exception) {
            // DB 저장이 실패하면 문서 ID와 연결되지 않은 원본 파일도 정리한다.
            try {
                Files.deleteIfExists(storedPdf);
            } catch (IOException cleanupException) {
                exception.addSuppressed(cleanupException);
            }
            throw exception;
        }
        // INSERT가 끝나면 MyBatis가 MySQL에서 발급된 기본 키를 documentId에 채운다.
        long documentId = ((Number) row.get("documentId")).longValue();
        return new DocumentMapper.DocumentSummary(documentId, fileName);
    }

    @Operation(summary = "내 PDF 목록", description = "등록 시각과 현재·이전 버전에서 이 PDF를 사용한 지원 건 수를 함께 반환합니다.")
    @GetMapping
    List<DocumentManagementService.Entry> list(@AuthenticationPrincipal Jwt jwt) {
        return library.list(Long.parseLong(jwt.getSubject()));
    }

    record RenameRequest(String fileName) {}

    @Operation(summary = "내 PDF 이름 변경", description = "확장자를 포함한 표시 이름만 변경하며 원본 경로와 지원 연결은 유지합니다.")
    @PatchMapping(value = "/{documentId}", consumes = MediaType.APPLICATION_JSON_VALUE)
    DocumentMapper.DocumentSummary rename(@AuthenticationPrincipal Jwt jwt, @PathVariable long documentId,
                                          @RequestBody RenameRequest request) {
        return library.rename(documentId, Long.parseLong(jwt.getSubject()), request.fileName());
    }

    @Operation(summary = "내 PDF 삭제", description = "다른 회원의 자료는 404, 지원 이력에 사용된 PDF는 409입니다. 미사용 PDF만 삭제합니다.")
    @DeleteMapping("/{documentId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(@AuthenticationPrincipal Jwt jwt, @PathVariable long documentId) {
        library.delete(documentId, Long.parseLong(jwt.getSubject()));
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

    @Operation(summary = "로그인한 회원의 PDF 원본 읽기", description = "기존 문서를 지원 준비에서 다시 사용합니다. 다른 회원의 문서와 없는 원본은 모두 404입니다.")
    @GetMapping(value = "/{documentId}/content", produces = MediaType.APPLICATION_PDF_VALUE)
    ResponseEntity<byte[]> content(@AuthenticationPrincipal Jwt jwt, @PathVariable("documentId") long documentId) {
        byte[] pdf = files.readOwnedPdf(documentId, Long.parseLong(jwt.getSubject()));
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .cacheControl(CacheControl.noStore())
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"document.pdf\"")
                .body(pdf);
    }

    @ExceptionHandler(PdfUploadService.InvalidPdfException.class)
    ResponseEntity<Map<String, String>> invalidPdf(PdfUploadService.InvalidPdfException exception) {
        return ResponseEntity.badRequest().body(Map.of("code", exception.code(), "message", exception.getMessage()));
    }
}
