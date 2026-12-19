package com.agricontract.user.application.dto;

import java.io.InputStream;

// The bytes of one READY KYC document; the controller streams body and closes it. fileName is derived from the
// type and documentId, since the raw upload carries no name.
public record KycDocumentFile(String fileName, String contentType, long contentLength, InputStream body) {
}
