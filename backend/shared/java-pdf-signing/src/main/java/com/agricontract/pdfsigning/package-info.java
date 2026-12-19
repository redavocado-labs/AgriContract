/**
 * The platform PDF signature (contract-document §5b, hash-chain §4.7, D141/D154). A service that exports a PDF
 * (#235 contracts, #793 statements, #855 tax lists, #845 EUDR package) wires it once:
 *
 * <pre>{@code
 * @Bean DocumentSigningKey documentSigningKey(@Value("${document-signing.keystore-path:}") String path,
 *                                            @Value("${document-signing.keystore-password:}") String password) {
 *     return DocumentSigningKey.load(path, password);       // missing or wrong: the service does not start
 * }
 * @Bean PdfSigner pdfSigner(DocumentSigningKey key, Clock clock) { return new PdfSigner(key, clock); }
 * }</pre>
 *
 * then signs right after rendering, before storing or returning the bytes, and hashes the signed bytes:
 * {@code byte[] signed = pdfSigner.sign(rendered);}. Events that name the key carry {@link
 * com.agricontract.pdfsigning.DocumentSigningKey#fingerprint()} ({@code signingCertificateFingerprint}).
 * The key comes from DOCUMENT_SIGNING_KEYSTORE_PATH / DOCUMENT_SIGNING_KEYSTORE_PASSWORD, made once by
 * backend/scripts/generate-document-signing-key.sh; it is one key for the whole platform.
 */
package com.agricontract.pdfsigning;
