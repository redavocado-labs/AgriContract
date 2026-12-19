package com.agricontract.user.application.usecase;

import com.agricontract.user.application.dto.KycDocumentFile;
import com.agricontract.user.application.dto.KycDocumentReadCommand;
import com.agricontract.user.domain.exception.KycDocumentConflictException;
import com.agricontract.user.domain.exception.KycDocumentNotFoundException;
import com.agricontract.user.domain.model.KycDocument;
import com.agricontract.user.domain.model.ReadAuditEntry;
import com.agricontract.user.domain.repository.KycDocumentRepository;
import com.agricontract.user.domain.repository.ReadAuditRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;

/**
 * downloadKycDocument (#748): an OPERATOR opens one READY document of the profile. One kyc_read_audit entry per open,
 * written before any byte is read; if it cannot be stored nothing is returned (#155). A document of another profile
 * is 404, a document not READY 409 FILE_NOT_READY, neither audited since nothing was read.
 */
@Service
@RequiredArgsConstructor
public class DownloadKycDocumentForReviewUseCaseImpl implements DownloadKycDocumentForReviewUseCase {

    private final KycDocumentRepository documents;
    private final ReadAuditRepository readAuditRepository;
    private final KycDocumentFiles files;
    private final Clock clock;

    @Override
    public KycDocumentFile execute(KycDocumentReadCommand command) {
        KycDocument document = documents.findActive(command.targetUserId(), command.documentId())
                .orElseThrow(() -> new KycDocumentNotFoundException(command.documentId()));
        if (!document.isReady()) {
            throw new KycDocumentConflictException(KycDocumentConflictException.FILE_NOT_READY,
                    "The document is not READY: " + document.getStatus());
        }
        readAuditRepository.append(ReadAuditEntry.kycDocumentRead(command.actorId(), command.actorRole(),
                document.getDocumentId(), Instant.now(clock).truncatedTo(ChronoUnit.MICROS)));
        return files.open(document);
    }
}
