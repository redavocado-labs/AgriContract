package com.agricontract.audit.application.usecase;

import com.agricontract.audit.application.dto.AuditIngestCommand;
import com.agricontract.audit.application.dto.DocumentSigningCertificate;
import com.agricontract.audit.application.port.AuditNotificationPublisher;
import com.agricontract.audit.application.port.TransactionRunner;
import com.agricontract.audit.domain.model.StoredAuditRecord;
import com.agricontract.audit.domain.model.SubjectType;
import com.agricontract.audit.domain.repository.AuditRecordRepository;
import lombok.extern.slf4j.Slf4j;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Hash-chain §4.7 (D154, the key is fixed): at start-up the chain records the PDF signing certificate once. When the
 * chain has no DOCUMENT_SIGNING_KEY_REGISTERED record yet, one is written; when it has one, nothing is written, even
 * for another fingerprint, so a key swapped on the server is never taken in: start-up alerts ADMIN and the software
 * buyers at once (§5.2) and {@link RunScheduledChainVerificationUseCase} keeps reporting it every week. The check and the insert run under the chain lock, so restarts
 * and replicas starting together still give one record; sourceEventId = UUIDv5(fingerprint) backs that with the
 * UNIQUE key. Wired in infrastructure.config.
 */
@Slf4j
public class RegisterDocumentSigningKeyUseCase {

    public static final String SOURCE_TYPE = "DOCUMENT_SIGNING_KEY_REGISTERED";
    static final String SOURCE_EVENT_TYPE = "audit.document_signing_key_registered";
    static final String SYSTEM = "SYSTEM";
    static final String KEY_MISMATCH = "DOCUMENT_SIGNING_KEY_MISMATCH";
    /** Self-chosen namespace for the UUIDv5 source event ids of this record type. */
    private static final UUID NAMESPACE = UUID.fromString("5e0f2b8a-6c1d-4f7e-9a3b-d41c2e8f7a10");

    private final AuditRecordRepository records;
    private final IngestAuditEventUseCase ingest;
    private final TransactionRunner transactions;
    private final AuditNotificationPublisher notifications;
    private final DocumentSigningCertificate certificate;
    private final Clock clock;

    public RegisterDocumentSigningKeyUseCase(AuditRecordRepository records, IngestAuditEventUseCase ingest,
                                             TransactionRunner transactions, AuditNotificationPublisher notifications,
                                             DocumentSigningCertificate certificate, Clock clock) {
        this.records = records;
        this.ingest = ingest;
        this.transactions = transactions;
        this.notifications = notifications;
        this.certificate = certificate;
        this.clock = clock;
    }

    public void execute() {
        transactions.inTransaction(() -> {
            records.lockChain();
            Optional<StoredAuditRecord> registered = records.findFirst(SubjectType.SYSTEM, SYSTEM, SOURCE_TYPE);
            if (registered.isPresent()) {
                String recorded = recordedFingerprint(registered.get());
                if (certificate.fingerprint().equals(recorded)) {
                    log.info("event=document_signing_key_already_registered fingerprint={}", recorded);
                } else {
                    // Not written. Alerted now, in this transaction (outbox), and again by every weekly check.
                    log.warn("event=document_signing_key_differs registeredFingerprint={} configuredFingerprint={}",
                            recorded, certificate.fingerprint());
                    notifications.signingKeyMismatch(KEY_MISMATCH, registered.get().recordId(), recorded,
                            certificate.fingerprint());
                }
                return null;
            }
            ingest.execute(command());
            log.info("event=document_signing_key_registered fingerprint={}", certificate.fingerprint());
            return null;
        });
    }

    /** The fingerprint the chain holds, or null when the record cannot be read back. */
    static String recordedFingerprint(StoredAuditRecord stored) {
        return stored.readable() && stored.record().content().get("fingerprint") instanceof String text ? text : null;
    }

    private AuditIngestCommand command() {
        Map<String, Object> content = new LinkedHashMap<>();
        content.put("fingerprint", certificate.fingerprint());
        content.put("subjectDn", certificate.subjectDn());
        content.put("notBefore", certificate.notBefore().toString());
        content.put("notAfter", certificate.notAfter().toString());
        return new AuditIngestCommand(SubjectType.SYSTEM, SYSTEM, SOURCE_TYPE, SOURCE_EVENT_TYPE,
                sourceEventId(certificate.fingerprint()).toString(), null, null, certificate.fingerprintHex(),
                clock.instant(), content);
    }

    /** RFC 4122 version 5 (SHA-1, name-based): the same fingerprint always gives the same id. */
    static UUID sourceEventId(String fingerprint) {
        return uuidV5(NAMESPACE, fingerprint);
    }

    static UUID uuidV5(UUID namespace, String name) {
        try {
            MessageDigest sha1 = MessageDigest.getInstance("SHA-1");
            sha1.update(toBytes(namespace));
            byte[] hash = sha1.digest(name.getBytes(StandardCharsets.UTF_8));
            hash[6] = (byte) ((hash[6] & 0x0f) | 0x50);
            hash[8] = (byte) ((hash[8] & 0x3f) | 0x80);
            long most = 0;
            long least = 0;
            for (int i = 0; i < 8; i++) {
                most = (most << 8) | (hash[i] & 0xff);
                least = (least << 8) | (hash[i + 8] & 0xff);
            }
            return new UUID(most, least);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-1 is missing from the JDK", e);
        }
    }

    private static byte[] toBytes(UUID uuid) {
        byte[] bytes = new byte[16];
        long most = uuid.getMostSignificantBits();
        long least = uuid.getLeastSignificantBits();
        for (int i = 0; i < 8; i++) {
            bytes[i] = (byte) (most >>> (56 - 8 * i));
            bytes[i + 8] = (byte) (least >>> (56 - 8 * i));
        }
        return bytes;
    }
}
