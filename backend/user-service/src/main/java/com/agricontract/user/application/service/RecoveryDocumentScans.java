package com.agricontract.user.application.service;

import com.agricontract.user.domain.exception.KycDocumentConflictException;
import com.agricontract.user.domain.repository.ProcessedFileEventRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** Scan results of the files of a papers request, read from the recorded file events. Caller's transaction. */
@Component
@RequiredArgsConstructor
public class RecoveryDocumentScans {

    public enum ScanStatus { SCANNING, READY, REJECTED }

    private final ProcessedFileEventRepository fileEvents;

    public ScanStatus of(String fileId) {
        return fileEvents.lockScanOf(fileId).map(scan -> scan.ready() ? ScanStatus.READY : ScanStatus.REJECTED)
                .orElse(ScanStatus.SCANNING);
    }

    public void requireReady(String fileId) {
        ScanStatus status = of(fileId);
        if (status == ScanStatus.SCANNING) {
            throw new KycDocumentConflictException(KycDocumentConflictException.FILE_NOT_READY,
                    "A document of the request is still being scanned");
        }
        if (status == ScanStatus.REJECTED) {
            throw new KycDocumentConflictException(KycDocumentConflictException.FILE_REJECTED,
                    "The scan refused a document of the request");
        }
    }
}
