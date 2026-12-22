package com.agricontract.audit.application.usecase;

import com.agricontract.audit.application.dto.DocumentSigningCertificate;
import com.agricontract.audit.application.exception.SigningCertificateUnavailableException;
import com.agricontract.audit.domain.model.StoredAuditRecord;
import com.agricontract.audit.domain.model.SubjectType;
import com.agricontract.audit.domain.repository.AuditRecordRepository;

/**
 * getDocumentSigningCertificate (D141, hash-chain §4.7): the certificate that signs every exported PDF, with the
 * recordHash of the DOCUMENT_SIGNING_KEY_REGISTERED record that holds its fingerprint. Served only when that record
 * holds this instance's certificate (D154 fixes the key; D165). Wired in infrastructure.config.
 */
public class GetDocumentSigningCertificateUseCase {

    /** The certificate and the chain record that registered it. */
    public record Published(DocumentSigningCertificate certificate, String registeredRecordHash) {
    }

    private final AuditRecordRepository records;
    private final DocumentSigningCertificate certificate;

    public GetDocumentSigningCertificateUseCase(AuditRecordRepository records, DocumentSigningCertificate certificate) {
        this.records = records;
        this.certificate = certificate;
    }

    public Published execute() {
        StoredAuditRecord registered = records.findFirst(SubjectType.SYSTEM, RegisterDocumentSigningKeyUseCase.SYSTEM,
                        RegisterDocumentSigningKeyUseCase.SOURCE_TYPE)
                .orElseThrow(() -> new SigningCertificateUnavailableException(
                        "The signing certificate is not registered in the evidence chain yet"));
        if (!certificate.fingerprint().equals(RegisterDocumentSigningKeyUseCase.recordedFingerprint(registered))) {
            throw new SigningCertificateUnavailableException(
                    "The configured signing certificate is not the one the evidence chain registered");
        }
        return new Published(certificate, registered.recordHash());
    }
}
