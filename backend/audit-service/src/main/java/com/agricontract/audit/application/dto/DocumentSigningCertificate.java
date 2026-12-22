package com.agricontract.audit.application.dto;

import java.time.Instant;

/**
 * The platform PDF signing certificate this instance is configured with (hash-chain §4.7): what the chain records and
 * compares, never the private key. {@code fingerprint} is {@code AB:CD:...}, {@code fingerprintHex} the same SHA-256
 * as 64 lowercase hex characters. {@code certificatePem} is the public certificate the public verify page serves
 * (getDocumentSigningCertificate, D141).
 */
public record DocumentSigningCertificate(String fingerprint, String fingerprintHex, String subjectDn,
                                         Instant notBefore, Instant notAfter, String certificatePem) {
}
