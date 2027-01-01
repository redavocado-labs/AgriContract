package com.agricontract.user.domain.model.vo;

// resource_type of kyc_read_audit (VARCHAR(32)): KYC_PROFILE and KYC_DOCUMENT_LIST name a userId, KYC_DOCUMENT a
// documentId (#155, #748), ORGANIZATION_REVIEW a reviewId (#836), ACCOUNT_RECOVERY_REQUEST a requestId and
// ACCOUNT_RECOVERY_DOCUMENT requestId/documentType (#876).
public enum AuditResourceType {
    KYC_PROFILE,
    KYC_DOCUMENT_LIST,
    KYC_DOCUMENT,
    ORGANIZATION_REVIEW,
    ACCOUNT_RECOVERY_REQUEST,
    ACCOUNT_RECOVERY_DOCUMENT
}
