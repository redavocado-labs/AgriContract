package com.agricontract.rfq.application.dto;

import java.math.BigDecimal;

/** offeredQuantityKg: linked offers still OFFERED; signedQuantityKg: linked contracts signed and not ended. */
public record ContractTotals(BigDecimal offeredQuantityKg, BigDecimal signedQuantityKg) {
    public static final ContractTotals NONE = new ContractTotals(BigDecimal.ZERO, BigDecimal.ZERO);
}
