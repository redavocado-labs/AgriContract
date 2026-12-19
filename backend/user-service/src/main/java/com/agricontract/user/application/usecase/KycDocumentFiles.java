package com.agricontract.user.application.usecase;

import com.agricontract.user.application.dto.KycDocumentFile;
import com.agricontract.user.application.exception.KycFileInvalidException;
import com.agricontract.user.application.port.KycFileStore;
import com.agricontract.user.domain.model.KycDocument;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.regex.Pattern;

// Shared by the KYC document use cases: the Idempotency-Key check and opening a READY document's bytes.
@Component
@RequiredArgsConstructor
class KycDocumentFiles {

    // Idempotency-Key is format: uuid in the contract (uploadMyKycDocument, resubmitMyKyc)
    private static final Pattern UUID =
            Pattern.compile("^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$");

    private final KycFileStore fileStore;

    static String requireKey(String idempotencyKey) {
        if (idempotencyKey == null || !UUID.matcher(idempotencyKey).matches()) {
            throw new KycFileInvalidException("Idempotency-Key is required and must be a UUID");
        }
        return idempotencyKey.toLowerCase();
    }

    KycDocumentFile open(KycDocument document) {
        KycFileStore.FileContent content = fileStore.open(document.getDocumentId());
        return new KycDocumentFile(fileName(document), content.contentType(), content.contentLength(),
                content.body());
    }

    // The raw upload has no name: e.g. business-license-<documentId>.pdf
    static String fileName(KycDocument document) {
        String extension = switch (document.getContentType()) {
            case "image/jpeg" -> ".jpg";
            case "image/png" -> ".png";
            default -> ".pdf";
        };
        return document.getType().name().toLowerCase().replace('_', '-') + "-" + document.getDocumentId()
                + extension;
    }
}
