package com.agricontract.contract.application.dto;

import java.io.InputStream;

public record EvidenceFileContent(String contentType, long contentLength, InputStream body) {
}
