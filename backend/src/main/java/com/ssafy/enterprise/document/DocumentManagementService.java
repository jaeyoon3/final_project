package com.ssafy.enterprise.document;

import java.io.IOException;
import java.nio.file.Files;
import java.util.HashMap;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;

/** Serialize upload/delete for one owner across server processes via a database row lock. */
@Service
class DocumentManagementService {
    private final DocumentMapper documents;
    private final DocumentFileService files;
    private final int limit;
    DocumentManagementService(DocumentMapper documents,DocumentFileService files,
                              @Value("${app.documents.max-per-user:10}") int limit){
        if(limit<1)throw new IllegalArgumentException("app.documents.max-per-user must be positive");
        this.documents=documents;this.files=files;this.limit=limit;
    }
    record Quota(int count,int maxDocuments,int remaining){}
    Quota quota(long owner){
        int count=documents.countActive(owner);
        return new Quota(count,limit,Math.max(0,limit-count));
    }
    @Transactional(rollbackFor=IOException.class)
    public DocumentMapper.DocumentSummary upload(long owner,MultipartFile file)throws IOException{
        String name=file.getOriginalFilename();
        if(name==null||name.isBlank()||name.length()>255)
            throw new DocumentPolicyException(HttpStatus.BAD_REQUEST,"INVALID_FILE_NAME","올바른 파일명이 필요합니다.");
        lockOwner(owner);
        if(documents.countActive(owner)>=limit)
            throw new DocumentPolicyException(HttpStatus.CONFLICT,"DOCUMENT_LIMIT_REACHED",
                    "PDF는 최대 "+limit+"개까지 보관할 수 있습니다. 기존 문서를 삭제한 후 등록해 주세요.");
        var stored=files.storePdf(file);
        // A DB rollback must not leave a new unattached private PDF behind.
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization(){
            @Override public void afterCompletion(int status){
                if(status==STATUS_ROLLED_BACK)try{Files.deleteIfExists(stored);}catch(IOException ignored){
                    // Do not include private paths in logs. The storage administrator can inspect orphan files.
                }
            }
        });
        Map<String,Object> row=new HashMap<>();
        row.put("userId",owner);row.put("fileName",name);row.put("filePath",stored.getFileName().toString());
        documents.insert(row);
        return new DocumentMapper.DocumentSummary(((Number)row.get("documentId")).longValue(),name);
    }
    @Transactional(rollbackFor=IOException.class)
    public void delete(long owner,long id)throws IOException{
        lockOwner(owner);
        var stored=documents.lockPdf(id,owner);
        if(stored==null)throw new DocumentPolicyException(HttpStatus.NOT_FOUND,"DOCUMENT_NOT_FOUND","문서를 찾을 수 없습니다.");
        if(documents.isDeleted(id)!=0)return; // Repeated delete by its owner is safe.
        documents.markDeleted(id);
        try{files.deleteStoredPdf(stored.filePath());}
        catch(IOException ex){
            throw new DocumentPolicyException(HttpStatus.SERVICE_UNAVAILABLE,"DOCUMENT_DELETE_FAILED",
                    "PDF 원본을 삭제하지 못했습니다. 잠시 후 다시 시도해 주세요.");
        }
    }
    private void lockOwner(long owner){
        if(documents.lockOwner(owner)==null)throw new DocumentPolicyException(HttpStatus.NOT_FOUND,"DOCUMENT_NOT_FOUND","문서를 찾을 수 없습니다.");
    }
    static class DocumentPolicyException extends RuntimeException{
        final HttpStatus status;final String code;
        DocumentPolicyException(HttpStatus status,String code,String message){super(message);this.status=status;this.code=code;}
    }
}
