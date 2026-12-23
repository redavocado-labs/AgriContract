package com.agricontract.contract.infrastructure.web.dto;

import com.agricontract.contract.domain.model.Contract;
import com.agricontract.contract.domain.model.terms.ContractTermsInput;
import com.agricontract.contract.domain.model.terms.InvalidContractTermsException;

import java.util.UUID;

/**
 * golden-flow-api.yaml CreateContractRequest, read strictly: no unknown field, so neither goodsTerms, a quantity nor
 * a contractId can be sent. requestedQuantity is derived from terms.milestoneSchedule.
 */
public record CreateContractRequest(
        UUID listingId,
        String listingVersionToken,
        ContractTermsInput terms,
        Integer offerValidityBusinessDays
) {
    public CreateContractRequest requireComplete() {
        if (listingId == null) {
            throw new InvalidContractTermsException("listingId is required");
        }
        if (listingVersionToken == null || listingVersionToken.isBlank()) {
            throw new InvalidContractTermsException("listingVersionToken is required");
        }
        if (terms == null) {
            throw new InvalidContractTermsException("terms is required");
        }
        if (offerValidityBusinessDays != null && (offerValidityBusinessDays < 1
                || offerValidityBusinessDays > Contract.MAX_OFFER_VALIDITY_DAYS)) {
            throw new InvalidContractTermsException("offerValidityBusinessDays must be 1 to "
                    + Contract.MAX_OFFER_VALIDITY_DAYS);
        }
        return this;
    }

    /** D139: 5 when the buyer does not choose. */
    public int offerValidityOrDefault() {
        return offerValidityBusinessDays == null ? Contract.MAX_OFFER_VALIDITY_DAYS : offerValidityBusinessDays;
    }
}
