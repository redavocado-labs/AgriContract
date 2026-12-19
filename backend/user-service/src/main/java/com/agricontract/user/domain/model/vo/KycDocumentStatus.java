package com.agricontract.user.domain.model.vo;

// file-service's virus scan of the document: PROCESSING until file.ready or file.failed arrives. Same values as the
// KycDocument.status of the contract.
public enum KycDocumentStatus {
    PROCESSING,
    READY,
    FAILED
}
