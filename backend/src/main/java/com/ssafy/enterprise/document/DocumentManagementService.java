package com.ssafy.enterprise.document;

import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.ObjectMapper;

@Service
class DocumentManagementService {
    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    private static final Pattern INVALID = Pattern.compile("[\\\\/:*?\"<>|\\p{Cc}]");
    private final DocumentMapper documents;
    private final DocumentFileService files;
    private final ObjectMapper json;

    DocumentManagementService(DocumentMapper documents, DocumentFileService files, ObjectMapper json) {
        this.documents = documents;
        this.files = files;
        this.json = json;
    }

    record Entry(long documentId, String fileName, OffsetDateTime createdAt, int applicationCount) {}

    @Transactional(readOnly = true)
    public List<Entry> list(long owner) {
        var rows = documents.findAllByOwner(owner);
        if (rows.isEmpty()) return List.of();
        var usage = applicationsByDocument(owner);
        // MySQL 세션에서 UTC로 기록한 DATETIME을 한국 시각과 오프셋으로 전달한다.
        return rows.stream().map(row -> new Entry(row.documentId(), row.fileName(),
                row.createdAt().atOffset(ZoneOffset.UTC).atZoneSameInstant(SEOUL).toOffsetDateTime(),
                usage.getOrDefault(row.documentId(), Set.of()).size())).toList();
    }

    @Transactional
    public DocumentMapper.DocumentSummary rename(long id, long owner, String name) {
        String fileName = name == null ? "" : name.strip();
        if (fileName.length() > 255 || !fileName.toLowerCase(Locale.ROOT).endsWith(".pdf")
                || fileName.substring(0, fileName.length() - 4).replace(".", "").isBlank()
                || INVALID.matcher(name).find()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "올바른 PDF 파일명을 입력해 주세요.");
        }
        var pdf = lock(id, owner);
        if (!pdf.fileName().equals(fileName) && documents.rename(id, owner, fileName) != 1) throw missing();
        return new DocumentMapper.DocumentSummary(id, fileName);
    }

    @Transactional
    public void delete(long id, long owner) {
        // 지원 생성·수정에서 사용하는 행 잠금과 동일하다. 잠금을 얻은 뒤 연결을 다시 검사한다.
        var pdf = lock(id, owner);
        if (applicationsByDocument(owner).containsKey(id)) throw linked();
        try {
            if (documents.delete(id, owner) != 1) throw missing();
        } catch (DataIntegrityViolationException conflict) {
            throw linked();
        }
        // 이전 데이터에서 하나의 원본을 여러 문서가 공유하고 있으면 마지막 참조까지 보존한다.
        if (documents.countByPath(pdf.filePath()) == 0) files.stageRemoval(pdf.filePath());
    }

    private DocumentMapper.StoredPdf lock(long id, long owner) {
        var stored = documents.lockOwnedPdf(id, owner);
        if (stored == null) throw missing();
        return stored;
    }

    private Map<Long, Set<Long>> applicationsByDocument(long owner) {
        var usage = new HashMap<Long, Set<Long>>();
        for (var ref : documents.findUsageByOwner(owner)) {
            for (long id : json.readValue(ref.documentIds(), long[].class)) {
                usage.computeIfAbsent(id, ignored -> new HashSet<>()).add(ref.applicationId());
            }
        }
        return usage;
    }

    private static ResponseStatusException missing() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "문서를 찾을 수 없습니다.");
    }

    private static ResponseStatusException linked() {
        return new ResponseStatusException(HttpStatus.CONFLICT, "지원 이력에서 사용한 PDF는 삭제할 수 없습니다.");
    }
}
