package com.agricontract.audit.infrastructure.config;

import com.agricontract.audit.application.dto.DocumentSigningCertificate;
import com.agricontract.audit.application.port.AuditNotificationPublisher;
import com.agricontract.audit.application.port.TransactionRunner;
import com.agricontract.audit.application.usecase.GetDocumentSigningCertificateUseCase;
import com.agricontract.audit.application.usecase.IngestAuditEventUseCase;
import com.agricontract.audit.application.usecase.RegisterDocumentSigningKeyUseCase;
import com.agricontract.audit.domain.repository.AuditRecordRepository;
import com.agricontract.pdfsigning.DocumentSigningKey;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.nio.charset.StandardCharsets;
import java.security.cert.CertificateEncodingException;
import java.security.cert.X509Certificate;
import java.time.Clock;
import java.util.Base64;

/**
 * The platform PDF signing key (hash-chain §4.7, D154). Loaded at start-up: missing or unreadable, the service does
 * not start. Its fingerprint is registered in the chain once as start-up ends (ApplicationRunner); a failure there
 * stops the service too. audit-service signs the EUDR evidence package with this key (§8, #845).
 */
@Configuration
public class DocumentSigningConfig {

    @Bean
    DocumentSigningKey documentSigningKey(@Value("${document-signing.keystore-path:}") String path,
                                          @Value("${document-signing.keystore-password:}") String password) {
        return DocumentSigningKey.load(path, password);
    }

    @Bean
    DocumentSigningCertificate documentSigningCertificate(DocumentSigningKey key) {
        return new DocumentSigningCertificate(key.fingerprint(), key.fingerprintHex(), key.subjectDn(),
                key.notBefore(), key.notAfter(), pem(key.certificate()));
    }

    static String pem(X509Certificate certificate) {
        try {
            String body = Base64.getMimeEncoder(64, "\n".getBytes(StandardCharsets.US_ASCII))
                    .encodeToString(certificate.getEncoded());
            return "-----BEGIN CERTIFICATE-----\n" + body + "\n-----END CERTIFICATE-----\n";
        } catch (CertificateEncodingException e) {
            throw new IllegalStateException("The document signing certificate cannot be encoded", e);
        }
    }

    @Bean
    GetDocumentSigningCertificateUseCase getDocumentSigningCertificateUseCase(AuditRecordRepository records,
            DocumentSigningCertificate certificate) {
        return new GetDocumentSigningCertificateUseCase(records, certificate);
    }

    @Bean
    RegisterDocumentSigningKeyUseCase registerDocumentSigningKeyUseCase(AuditRecordRepository records,
            IngestAuditEventUseCase ingest, TransactionRunner transactions, AuditNotificationPublisher notifications,
            DocumentSigningCertificate certificate, Clock clock) {
        return new RegisterDocumentSigningKeyUseCase(records, ingest, transactions, notifications, certificate, clock);
    }

    @Bean
    ApplicationRunner registerDocumentSigningKeyAtStartUp(RegisterDocumentSigningKeyUseCase register) {
        return arguments -> register.execute();
    }
}
