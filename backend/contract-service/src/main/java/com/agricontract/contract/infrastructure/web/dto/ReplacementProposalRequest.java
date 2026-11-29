package com.agricontract.contract.infrastructure.web.dto;

import com.agricontract.contract.domain.model.terms.ContractTermsInput;
import com.agricontract.contract.domain.model.terms.InvalidContractTermsException;

import java.util.UUID;

/** golden-flow-api.yaml ReplacementProposalRequest (D128), read strictly: listingId and the new terms only. */
public record ReplacementProposalRequest(UUID listingId, ContractTermsInput terms) {
    public ReplacementProposalRequest requireComplete() {
        if (listingId == null) {
            throw new InvalidContractTermsException("listingId is required");
        }
        if (terms == null) {
            throw new InvalidContractTermsException("terms is required");
        }
        return this;
    }
}
