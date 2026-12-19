package com.agricontract.user.application.usecase;

import com.agricontract.user.application.dto.KycDocumentFile;
import com.agricontract.user.domain.exception.KycDocumentConflictException;
import com.agricontract.user.domain.exception.KycDocumentNotFoundException;
import com.agricontract.user.domain.model.KycDocument;
import com.agricontract.user.domain.repository.KycDocumentRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

// downloadMyKycDocument (#748): own documents only; 409 FILE_NOT_READY while scanning, FILE_REJECTED after a failed
// scan.
@Service
@RequiredArgsConstructor
public class DownloadMyKycDocumentUseCaseImpl implements DownloadMyKycDocumentUseCase {

    private final KycDocumentRepository documents;
    private final KycDocumentFiles files;

    @Override
    public KycDocumentFile execute(String userId, String documentId) {
        KycDocument document = documents.findActive(userId, documentId)
                .orElseThrow(() -> new KycDocumentNotFoundException(documentId));
        switch (document.getStatus()) {
            case PROCESSING -> throw new KycDocumentConflictException(KycDocumentConflictException.FILE_NOT_READY,
                    "The document is still being scanned");
            case FAILED -> throw new KycDocumentConflictException(KycDocumentConflictException.FILE_REJECTED,
                    "The document failed the virus scan; upload it again");
            case READY -> {
            }
        }
        return files.open(document);
    }
}
