package com.ssafy.enterprise.guide.ai;

import java.io.IOException;

import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import com.ssafy.enterprise.document.DocumentFileService;
import com.ssafy.enterprise.guide.persistence.GuideDocumentLinkMapper;

@Service
class LinkedGuideDocumentService {

    private final GuideDocumentLinkMapper links;
    private final DocumentFileService files;

    LinkedGuideDocumentService(GuideDocumentLinkMapper links, DocumentFileService files) {
        this.links = links;
        this.files = files;
    }

    // Called by the server-side guide job for a selected application.
    DocumentFileService.OwnedPdf open(long applicationId, long documentId) throws IOException {
        return open(applicationId, documentId, null);
    }

    DocumentFileService.OwnedPdf open(long applicationId, long documentId, Long authenticatedOwner) throws IOException {
        try {
            Long ownerId = links.findLinkedOwner(applicationId, documentId);
            if (ownerId == null || (authenticatedOwner != null && !authenticatedOwner.equals(ownerId))) {
                throw unavailable(authenticatedOwner);
            }
            return files.openOwnedPdf(documentId, ownerId);
        }
        catch (ResponseStatusException exception) {
            throw unavailable(authenticatedOwner);
        }
        catch (DataAccessException exception) {
            throw new GuideGenerationException("ERR_DB_UNAVAILABLE", "Could not look up the linked document.");
        }
    }

    private static GuideGenerationException unavailable(Long authenticatedOwner) {
        if (authenticatedOwner != null) {
            return new GuideGenerationException("ERR_NOT_FOUND", "Linked document does not exist for this application.");
        }
        return new GuideGenerationException("ERR_INVALID_INPUT", "The linked PDF is unavailable for this application.");
    }
}
