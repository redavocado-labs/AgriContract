package com.agricontract.product.application.port;

import java.io.InputStream;

/**
 * file-service storeOnBehalfOf (supplementary-services-api.yaml, D60): the raw file streamed with
 * X-Acting-User-Id = the seller and the seller's Idempotency-Key; a repeat returns the same fileId without storing again.
 */
public interface PlotFileStore {

    /**
     * @throws com.agricontract.product.common.exception.FileServiceUnavailableException no answer or a 5xx
     * @throws com.agricontract.product.common.exception.PlotFileInvalidException file-service refused the body (400)
     * @throws com.agricontract.product.common.exception.PlotFileTooLargeException file-service refused the size (413)
     */
    StoredFile store(String actingUserId, String idempotencyKey, String contentType, long contentLength,
                     InputStream body);

    /**
     * getFile: the bytes of a READY file, streamed; the caller closes the stream (#901).
     *
     * @throws com.agricontract.product.common.exception.FileServiceUnavailableException no answer, or any answer
     *         but 200 (a file recorded READY here that file-service does not serve is file-service out of step)
     */
    FileContent open(String fileId);

    record FileContent(String contentType, long contentLength, InputStream body) {
    }

    /** status is file-service's: PROCESSING, READY or FAILED. */
    record StoredFile(String fileId, String status) {
    }
}
