package com.agricontract.product.application.dto;

import java.io.InputStream;

/** The bytes of a READY product image; the caller closes the stream. */
public record ProductImageContent(String contentType, long contentLength, InputStream body) {
}
