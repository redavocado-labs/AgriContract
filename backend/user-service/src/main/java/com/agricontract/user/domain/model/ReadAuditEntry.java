package com.agricontract.user.domain.model;

import com.agricontract.user.domain.model.vo.AuditResourceType;
import com.agricontract.user.domain.model.vo.RecoveryDocumentType;

import java.time.Instant;

// One staff read of Restricted data (data-governance §8). caseContext stays null until KYC has a case id.
public record ReadAuditEntry(
        String actorId,
        String actorRole,
        AuditResourceType resourceType,
        String resourceId,
        String caseContext,
        Instant accessedAt
) {
    public static ReadAuditEntry kycProfileRead(String actorId, String actorRole, String userId, Instant accessedAt) {
        return new ReadAuditEntry(actorId, actorRole, AuditResourceType.KYC_PROFILE, userId, null, accessedAt);
    }

    // The list of a profile's KYC documents (#748): resourceId is the profile's userId.
    public static ReadAuditEntry kycDocumentListRead(String actorId, String actorRole, String userId,
                                                     Instant accessedAt) {
        return new ReadAuditEntry(actorId, actorRole, AuditResourceType.KYC_DOCUMENT_LIST, userId, null, accessedAt);
    }

    // One opened KYC document (#748): resourceId is the documentId.
    public static ReadAuditEntry kycDocumentRead(String actorId, String actorRole, String documentId,
                                                 Instant accessedAt) {
        return new ReadAuditEntry(actorId, actorRole, AuditResourceType.KYC_DOCUMENT, documentId, null, accessedAt);
    }

    // One opened organization review file (#836): resourceId is the reviewId.
    public static ReadAuditEntry organizationReviewRead(String actorId, String actorRole, String reviewId,
                                                        Instant accessedAt) {
        return new ReadAuditEntry(actorId, actorRole, AuditResourceType.ORGANIZATION_REVIEW, reviewId, null,
                accessedAt);
    }

    // One opened account recovery request (#876).
    public static ReadAuditEntry accountRecoveryRead(String actorId, String actorRole, String requestId,
                                                     Instant accessedAt) {
        return new ReadAuditEntry(actorId, actorRole, AuditResourceType.ACCOUNT_RECOVERY_REQUEST, requestId, null,
                accessedAt);
    }

    // One opened file of it. The file id appears in no staff API, so the request and the document name it.
    public static ReadAuditEntry accountRecoveryDocumentRead(String actorId, String actorRole, String requestId,
                                                             RecoveryDocumentType document, Instant accessedAt) {
        return new ReadAuditEntry(actorId, actorRole, AuditResourceType.ACCOUNT_RECOVERY_DOCUMENT,
                requestId + "/" + document, null, accessedAt);
    }
}
