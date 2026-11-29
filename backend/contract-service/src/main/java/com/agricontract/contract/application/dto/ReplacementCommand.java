package com.agricontract.contract.application.dto;

import com.agricontract.contract.domain.model.terms.ContractTermsInput;

import java.util.UUID;

/**
 * replacement/propose and replacement/confirm (D128). listingId and terms only for propose; actorId from the JWT.
 */
public record ReplacementCommand(String contractId, String actorId, UUID idempotencyKey, String listingId,
                                 ContractTermsInput terms) {
    public static ReplacementCommand confirm(String contractId, String actorId, UUID idempotencyKey) {
        return new ReplacementCommand(contractId, actorId, idempotencyKey, null, null);
    }
}
