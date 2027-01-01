package com.agricontract.audit.application.usecase;

import com.agricontract.audit.application.dto.ChainVerificationResult;
import com.agricontract.audit.application.dto.ChainVerificationResult.Reason;
import com.agricontract.audit.application.dto.ChainVerificationResult.Violation;
import com.agricontract.audit.application.dto.DocumentSigningCertificate;
import com.agricontract.audit.application.port.AuditNotificationPublisher;
import com.agricontract.audit.application.port.TransactionRunner;
import com.agricontract.audit.domain.model.AuditRecord;
import com.agricontract.audit.domain.model.SubjectType;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;

/** Hash-chain §4.7 (D154): the PDF signing key is registered once and a different key is an alert, never a record. */
class DocumentSigningKeyChainTest {

    static final Instant NOW = Instant.parse("2026-12-20T02:00:00Z");
    static final DocumentSigningCertificate PLATFORM = certificate("AB", "ab");
    static final DocumentSigningCertificate SWAPPED = certificate("CD", "cd");

    final IngestAuditEventUseCaseImplTest.FakeRepository records = new IngestAuditEventUseCaseImplTest.FakeRepository();
    final TransactionRunner transactions = new TransactionRunner() {
        @Override
        public <T> T inTransaction(Supplier<T> work) {
            return work.get();
        }
    };
    final Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
    final IngestAuditEventUseCase ingest = new IngestAuditEventUseCaseImpl(records, transactions, clock,
            (user, event) -> { });
    final List<List<String>> alerts = new ArrayList<>();
    final List<String> digests = new ArrayList<>();
    final List<String> broken = new ArrayList<>();
    final AuditNotificationPublisher notifications = new AuditNotificationPublisher() {
        @Override
        public void digest(String recordHash) {
            digests.add(recordHash);
        }

        @Override
        public void chainBroken(String recordId, String reason) {
            broken.add(recordId + " " + reason);
        }

        @Override
        public void signingKeyMismatch(String reason, String recordId, String registeredFingerprint,
                                       String configuredFingerprint) {
            alerts.add(java.util.Arrays.asList(reason, recordId, registeredFingerprint, configuredFingerprint));
        }
    };
    ChainVerificationResult chain = new ChainVerificationResult(true, 0, List.of());
    final VerifyAuditChainUseCase verifier = new VerifyAuditChainUseCase() {
        @Override
        public ChainVerificationResult verifyGlobal() {
            return chain;
        }

        @Override
        public ChainVerificationResult verifySubject(SubjectType subjectType, String subjectId) {
            throw new UnsupportedOperationException();
        }
    };

    RegisterDocumentSigningKeyUseCase register(DocumentSigningCertificate certificate) {
        return new RegisterDocumentSigningKeyUseCase(records, ingest, transactions, notifications, certificate, clock);
    }

    RunScheduledChainVerificationUseCase verification(DocumentSigningCertificate certificate) {
        return new RunScheduledChainVerificationUseCase(verifier, records, transactions, notifications, certificate);
    }

    @Test
    void emptyChainRecordsTheCertificateOnceAsASystemRecord() {
        register(PLATFORM).execute();

        assertThat(records.rows).hasSize(1);
        AuditRecord row = records.rows.getFirst();
        assertThat(row.subjectType()).isEqualTo(SubjectType.SYSTEM);
        assertThat(row.subjectId()).isEqualTo("SYSTEM");
        assertThat(row.sourceType()).isEqualTo("DOCUMENT_SIGNING_KEY_REGISTERED");
        assertThat(row.sourceEventType()).isEqualTo("audit.document_signing_key_registered");
        assertThat(row.sourceEventId())
                .isEqualTo(RegisterDocumentSigningKeyUseCase.sourceEventId(PLATFORM.fingerprint()).toString());
        assertThat(row.sourceHash()).isEqualTo(PLATFORM.fingerprintHex());
        assertThat(row.occurredAt()).isEqualTo(NOW);
        assertThat(row.content()).containsEntry("fingerprint", PLATFORM.fingerprint())
                .containsEntry("subjectDn", PLATFORM.subjectDn())
                .containsEntry("notBefore", "2026-12-01T00:00:00Z")
                .containsEntry("notAfter", "2036-12-01T00:00:00Z")
                .hasSize(4);
    }

    @Test
    void theCheckAndTheInsertRunUnderTheChainLock() {
        register(PLATFORM).execute();

        // One lock before the lookup, one more inside the ingest of the same transaction.
        assertThat(records.locks).isEqualTo(2);
    }

    @Test
    void restartWithTheSameKeyWritesNothing() {
        register(PLATFORM).execute();
        register(PLATFORM).execute();

        assertThat(records.rows).hasSize(1);
    }

    @Test
    void restartWithTheSameKeyAlertsNobody() {
        register(PLATFORM).execute();
        register(PLATFORM).execute();

        assertThat(alerts).isEmpty();
    }

    @Test
    void restartWithAnotherKeyWritesNothingAndAlertsAtOnce() {
        register(PLATFORM).execute();
        String recordId = records.rows.getFirst().recordId();

        register(SWAPPED).execute();

        assertThat(records.rows).hasSize(1);
        assertThat(records.rows.getFirst().content()).containsEntry("fingerprint", PLATFORM.fingerprint());
        assertThat(alerts).containsExactly(
                List.of("DOCUMENT_SIGNING_KEY_MISMATCH", recordId, PLATFORM.fingerprint(), SWAPPED.fingerprint()));
    }

    @Test
    void theRegisteredKeyLetsTheDigestGo() {
        register(PLATFORM).execute();

        verification(PLATFORM).execute();

        assertThat(alerts).isEmpty();
        assertThat(digests).containsExactly(records.chained.getLast().recordHash());
    }

    @Test
    void anotherKeyIsAlertedToAdminAndBuyersAndHoldsTheDigest() {
        register(PLATFORM).execute();
        String recordId = records.rows.getFirst().recordId();

        verification(SWAPPED).execute();

        assertThat(alerts).containsExactly(
                List.of("DOCUMENT_SIGNING_KEY_MISMATCH", recordId, PLATFORM.fingerprint(), SWAPPED.fingerprint()));
        assertThat(digests).isEmpty();
    }

    @Test
    void noRegistrationIsAlertedToo() {
        verification(PLATFORM).execute();

        assertThat(alerts).containsExactly(java.util.Arrays.asList(
                "DOCUMENT_SIGNING_KEY_NOT_REGISTERED", null, null, PLATFORM.fingerprint()));
        assertThat(digests).isEmpty();
    }

    @Test
    void aBrokenChainAndAnotherKeyAreTwoAlerts() {
        register(PLATFORM).execute();
        chain = new ChainVerificationResult(false, 1, List.of(new Violation("r1", 1, Reason.HASH_MISMATCH)));

        verification(SWAPPED).execute();

        assertThat(broken).containsExactly("r1 HASH_MISMATCH");
        assertThat(alerts).hasSize(1);
        assertThat(digests).isEmpty();
    }

    @Test
    void sourceEventIdIsAStandardUuidV5() {
        // RFC 4122 appendix B test vector, with the errata: DNS namespace, "www.example.com".
        assertThat(RegisterDocumentSigningKeyUseCase.uuidV5(
                UUID.fromString("6ba7b810-9dad-11d1-80b4-00c04fd430c8"), "www.example.com"))
                .isEqualTo(UUID.fromString("2ed6657d-e927-568b-95e1-2665a8aea6a2"));
        UUID id = RegisterDocumentSigningKeyUseCase.sourceEventId(PLATFORM.fingerprint());
        assertThat(id.version()).isEqualTo(5);
        assertThat(id).isEqualTo(RegisterDocumentSigningKeyUseCase.sourceEventId(PLATFORM.fingerprint()))
                .isNotEqualTo(RegisterDocumentSigningKeyUseCase.sourceEventId(SWAPPED.fingerprint()));
    }

    static DocumentSigningCertificate certificate(String pair, String hexPair) {
        String fingerprint = String.join(":", java.util.Collections.nCopies(32, pair));
        return new DocumentSigningCertificate(fingerprint, hexPair.repeat(32),
                "CN=AgriContract Document Signing,O=AgriContract,C=VN",
                Instant.parse("2026-12-01T00:00:00Z"), Instant.parse("2036-12-01T00:00:00Z"),
                "-----BEGIN CERTIFICATE-----\nMIIB" + pair + "\n-----END CERTIFICATE-----\n");
    }
}
