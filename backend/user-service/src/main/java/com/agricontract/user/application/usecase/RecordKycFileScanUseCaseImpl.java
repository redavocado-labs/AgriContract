package com.agricontract.user.application.usecase;

import com.agricontract.user.application.dto.KycFileScan;
import com.agricontract.user.application.port.TransactionRunner;
import com.agricontract.user.domain.model.KycDocument;
import com.agricontract.user.domain.repository.KycDocumentRepository;
import com.agricontract.user.domain.repository.ProcessedFileEventRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Optional;

/**
 * file.ready / file.failed for KYC documents (#748). The event is recorded, with its result, in one transaction with
 * its effect. The document row is read with a lock first, the same order the upload writes in, so an event for a
 * file whose upload has not recorded it yet is kept and applied by that upload. Files of other services only leave
 * the record.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class RecordKycFileScanUseCaseImpl implements RecordKycFileScanUseCase {

    private final KycDocumentRepository documents;
    private final ProcessedFileEventRepository processedFileEvents;
    private final TransactionRunner transactionRunner;
    private final Clock clock;

    @Override
    public void execute(KycFileScan scan) {
        transactionRunner.inTransaction(() -> {
            Optional<KycDocument> document = documents.lockById(scan.fileId());
            if (!processedFileEvents.record(scan.eventId(), scan.eventType(), scan.fileId(), scan.failureReason())) {
                log.info("event=kyc_file_scan_duplicate eventId={} fileId={}", scan.eventId(), scan.fileId());
                return;
            }
            if (document.isEmpty()) {
                return;
            }
            KycDocument found = document.get();
            if (found.scanned(scan.ready(), scan.failureReason(), Instant.now(clock).truncatedTo(ChronoUnit.MICROS))) {
                documents.update(found);
                log.info("event=kyc_document_scanned documentId={} status={}", found.getDocumentId(),
                        found.getStatus());
            } else {
                log.warn("event=kyc_document_scanned_twice documentId={} status={} ready={}", found.getDocumentId(),
                        found.getStatus(), scan.ready());
            }
        });
    }
}
