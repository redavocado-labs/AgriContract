package com.agricontract.product.application.dto;

import java.io.InputStream;

/** One raw plot file upload as received (D60: no multipart, Content-Length required). */
public record PlotFileUpload(String registryEntryId, String sellerId, String idempotencyKey, String contentType,
                             long contentLength, InputStream body) {
}
