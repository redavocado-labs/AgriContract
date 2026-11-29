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

    /** status is file-service's: PROCESSING, READY or FAILED. */
    record StoredFile(String fileId, String status) {
    }
}
