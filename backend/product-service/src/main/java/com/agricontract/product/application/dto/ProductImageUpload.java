package com.agricontract.product.application.dto;

import java.io.InputStream;

/** One raw product image upload as received (D60: no multipart, Content-Length required). */
public record ProductImageUpload(String sellerId, String idempotencyKey, String contentType, long contentLength,
                                 InputStream body) {
}
