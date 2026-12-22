package com.agricontract.product.domain.model.vo;

public enum CategoryStatus {
    PENDING,
    APPROVED,
    REJECTED,
    // D157: archiveCategory / unarchiveCategory (APPROVED ⇄ ARCHIVED)
    ARCHIVED
}
