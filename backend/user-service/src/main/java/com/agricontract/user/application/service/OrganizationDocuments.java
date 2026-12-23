package com.agricontract.user.application.service;

import com.agricontract.user.domain.exception.KycDocumentConflictException;
import com.agricontract.user.domain.exception.KycDocumentNotFoundException;
import com.agricontract.user.domain.model.KycDocument;
import com.agricontract.user.domain.model.vo.KycDocumentStatus;
import com.agricontract.user.domain.model.vo.KycDocumentType;
import com.agricontract.user.domain.repository.KycDocumentRepository;

import java.util.List;

/**
 * Documents attached to an organization application are the applicant's own KYC documents (#748), each scanned
 * clean: another user's or a removed document is 404, one still scanning 409 FILE_NOT_READY, one the scan refused
 * 409 FILE_REJECTED.
 */
public final class OrganizationDocuments {

    private OrganizationDocuments() {
    }

    public static void requireReady(KycDocumentRepository documents, String userId, List<String> documentIds) {
        for (String documentId : documentIds) {
            KycDocument document = documents.findActive(userId, documentId)
                    .orElseThrow(() -> new KycDocumentNotFoundException(documentId));
            if (document.getStatus() == KycDocumentStatus.PROCESSING) {
                throw new KycDocumentConflictException(KycDocumentConflictException.FILE_NOT_READY,
                        "Document " + documentId + " is still being scanned");
            }
            if (document.getStatus() == KycDocumentStatus.FAILED) {
                throw new KycDocumentConflictException(KycDocumentConflictException.FILE_REJECTED,
                        "Document " + documentId + " was refused by the scan");
            }
        }
    }

    /** Whether one of the documents (already checked with requireReady) is of this type. */
    public static boolean anyOfType(KycDocumentRepository documents, String userId, List<String> documentIds,
                                    KycDocumentType type) {
        return documentIds.stream().map(id -> documents.findActive(userId, id))
                .anyMatch(d -> d.map(KycDocument::getType).filter(type::equals).isPresent());
    }
}
