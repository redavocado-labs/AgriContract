package com.agricontract.audit.application.usecase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.agricontract.audit.application.dto.DocumentSigningCertificate;
import com.agricontract.audit.application.exception.SigningCertificateUnavailableException;
import com.agricontract.audit.domain.model.AuditRecord;
import com.agricontract.audit.domain.model.ChainedAuditRecord;
import com.agricontract.audit.domain.model.StoredAuditRecord;
import com.agricontract.audit.domain.model.SubjectType;
import com.agricontract.audit.domain.repository.AuditRecordRepository;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** getDocumentSigningCertificate (D141, D154, D165): served only when the chain registered this certificate. */
class GetDocumentSigningCertificateUseCaseTest {
    private static final DocumentSigningCertificate CONFIGURED = DocumentSigningKeyChainTest.certificate("AB", "ab");

    private final AuditRecordRepository records = mock(AuditRecordRepository.class);
    private final GetDocumentSigningCertificateUseCase useCase =
            new GetDocumentSigningCertificateUseCase(records, CONFIGURED);

    @Test
    void theRegisteredCertificate_comesWithTheRecordHashThatRegisteredIt() {
        StoredAuditRecord registered = registered(CONFIGURED.fingerprint());
        when(records.findFirst(SubjectType.SYSTEM, "SYSTEM", "DOCUMENT_SIGNING_KEY_REGISTERED"))
                .thenReturn(Optional.of(registered));

        var published = useCase.execute();

        assertThat(published.certificate()).isEqualTo(CONFIGURED);
        assertThat(published.registeredRecordHash()).isEqualTo(registered.recordHash());
    }

    @Test
    void notRegisteredYet_orAnotherKeyRegistered_isUnavailable() {
        when(records.findFirst(SubjectType.SYSTEM, "SYSTEM", "DOCUMENT_SIGNING_KEY_REGISTERED"))
                .thenReturn(Optional.empty());
        assertThatThrownBy(useCase::execute).isInstanceOf(SigningCertificateUnavailableException.class)
                .hasMessageContaining("not registered");

        when(records.findFirst(SubjectType.SYSTEM, "SYSTEM", "DOCUMENT_SIGNING_KEY_REGISTERED"))
                .thenReturn(Optional.of(registered(DocumentSigningKeyChainTest.certificate("CD", "cd").fingerprint())));
        assertThatThrownBy(useCase::execute).isInstanceOf(SigningCertificateUnavailableException.class)
                .hasMessageContaining("not the one");
    }

    private static StoredAuditRecord registered(String fingerprint) {
        AuditRecord record = new AuditRecord(UUID.randomUUID().toString(), SubjectType.SYSTEM, "SYSTEM",
                "DOCUMENT_SIGNING_KEY_REGISTERED", "audit.document_signing_key_registered",
                UUID.randomUUID().toString(), null, null, null, Instant.parse("2026-12-01T00:00:00Z"),
                Map.of("fingerprint", fingerprint), Instant.parse("2026-12-01T00:00:01Z"));
        ChainedAuditRecord chained = ChainedAuditRecord.chain(record, null, null);
        return new StoredAuditRecord(record.recordId(), 1, chained.recordHash(), null, null, chained);
    }
}
