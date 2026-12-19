package com.agricontract.user.application.port;

import java.io.InputStream;

/**
 * file-service for KYC documents (supplementary-services-api.yaml storeOnBehalfOf, getFile, deleteFile,
 * confirmAttached). Every method throws FileServiceUnavailableException when file-service does not answer or answers
 * 5xx; the caller may retry.
 */
public interface KycFileStore {

    /**
     * Streams the raw body with X-Acting-User-Id = the owner. A repeat of (owner, key) returns the same fileId and its
     * current status without storing again.
     *
     * @throws com.agricontract.user.application.exception.KycFileInvalidException file-service refused the body (400)
     * @throws com.agricontract.user.application.exception.KycFileTooLargeException file-service refused the size (413)
     */
    StoredFile store(String actingUserId, String idempotencyKey, String contentType, long contentLength,
                     InputStream body);

    /** Marks the file attached so file-service never orphan-cleans it. Idempotent. */
    void confirmAttached(String fileId);

    /** The bytes of a READY file; the caller closes the stream. */
    FileContent open(String fileId);

    /**
     * Tombstones the file and removes its bytes. Idempotent.
     *
     * @throws com.agricontract.user.domain.exception.KycDocumentConflictException LEGAL_HOLD_ACTIVE
     */
    void delete(String fileId);

    /** status is file-service's: PROCESSING, READY or FAILED. */
    record StoredFile(String fileId, String status) {
    }

    record FileContent(String contentType, long contentLength, InputStream body) {
    }
}
