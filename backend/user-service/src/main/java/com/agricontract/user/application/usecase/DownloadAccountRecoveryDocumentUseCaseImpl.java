package com.agricontract.user.application.usecase;

import com.agricontract.user.application.dto.KycDocumentFile;
import com.agricontract.user.application.port.KycFileStore;
import com.agricontract.user.application.port.TransactionRunner;
import com.agricontract.user.application.service.OrganizationClock;
import com.agricontract.user.application.service.RecoveryDocumentScans;
import com.agricontract.user.domain.exception.AccountRecoveryNotFoundException;
import com.agricontract.user.domain.model.ReadAuditEntry;
import com.agricontract.user.domain.model.vo.RecoveryDocumentType;
import com.agricontract.user.domain.repository.AccountRecoveryRequestRepository;
import com.agricontract.user.domain.repository.ReadAuditRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.util.Locale;

/**
 * downloadAccountRecoveryDocument (design §14): one file of a papers request, scanned clean, audited before any byte is
 * read (fail-closed, 503 READ_AUDIT_UNAVAILABLE). A file still scanning or refused is 409 and not audited, since
 * nothing was read.
 */
@Service
@RequiredArgsConstructor
public class DownloadAccountRecoveryDocumentUseCaseImpl implements DownloadAccountRecoveryDocumentUseCase {

    private final AccountRecoveryRequestRepository requests;
    private final RecoveryDocumentScans scans;
    private final KycFileStore fileStore;
    private final ReadAuditRepository readAudit;
    private final TransactionRunner transactions;
    private final Clock clock;

    @Override
    public KycDocumentFile execute(String actorId, String actorRole, String requestId,
                                   RecoveryDocumentType documentType) {
        String fileId = requests.findById(requestId).flatMap(r -> r.getSubmission().fileId(documentType))
                .orElseThrow(() -> new AccountRecoveryNotFoundException(requestId));
        transactions.inTransaction(() -> scans.requireReady(fileId));
        readAudit.append(ReadAuditEntry.accountRecoveryDocumentRead(actorId, actorRole, requestId, documentType,
                OrganizationClock.now(clock)));
        KycFileStore.FileContent content = fileStore.open(fileId);
        String extension = content.contentType().startsWith("image/") ? content.contentType().substring(6) : "pdf";
        return new KycDocumentFile("account-recovery-" + requestId + "-"
                + documentType.name().toLowerCase(Locale.ROOT).replace('_', '-') + "." + extension,
                content.contentType(), content.contentLength(), content.body());
    }
}
