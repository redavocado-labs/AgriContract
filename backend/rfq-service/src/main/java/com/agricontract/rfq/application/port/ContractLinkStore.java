package com.agricontract.rfq.application.port;

import com.agricontract.rfq.application.dto.ContractTotals;
import java.math.BigDecimal;
import java.util.Collection;
import java.util.Map;
import java.util.UUID;

/**
 * rfq_contract_link (design §5). contract.* events of one contract may arrive in any order; a later stage never
 * goes back (OFFERED < SIGNED < ENDED), and rfqId and quantity are filled from whichever event carries them.
 */
public interface ContractLinkStore {

    enum Stage { OFFERED, SIGNED, ENDED }

    void apply(UUID contractId, UUID rfqId, BigDecimal quantityKg, Stage stage);

    ContractTotals totals(UUID rfqId);

    Map<UUID, ContractTotals> totals(Collection<UUID> rfqIds);
}
