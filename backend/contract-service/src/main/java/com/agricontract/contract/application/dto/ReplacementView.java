package com.agricontract.contract.application.dto;

import com.agricontract.contract.domain.model.Contract;
import com.agricontract.contract.domain.model.consent.SignerRole;
import com.agricontract.contract.domain.model.replacement.ReplacementProposal;
import com.agricontract.contract.domain.model.replacement.ReplacementRules;
import com.agricontract.contract.domain.model.vo.ContractStatus;

import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * D128 read fields of a contract: the two links, and on an ACTIVE contract the open replacement proposal and how many
 * each party made. proposal is null when none is open; proposalsUsed is null on a contract that is not ACTIVE.
 */
public record ReplacementView(String replacesContractId, String supersededByContractId, Proposal proposal,
                              Map<SignerRole, Long> proposalsUsed) {
    public record Proposal(String replacementContractId, SignerRole proposedBy, Instant proposedAt, Instant expiresAt,
                           Instant confirmedAt) {
    }

    public static ReplacementView of(Contract contract, List<ReplacementProposal> proposals, Instant now) {
        boolean active = contract.getStatus() == ContractStatus.ACTIVE;
        Proposal open = active ? ReplacementRules.open(proposals, now)
                .map(p -> new Proposal(p.replacementContractId(), p.proposedBy(), p.proposedAt(), p.expiresAt(),
                        p.confirmedAt()))
                .orElse(null) : null;
        Map<SignerRole, Long> used = active ? Map.of(SignerRole.BUYER, ReplacementRules.used(SignerRole.BUYER, proposals),
                SignerRole.SELLER, ReplacementRules.used(SignerRole.SELLER, proposals)) : null;
        return new ReplacementView(contract.getReplacesContractId(), contract.getSupersededByContractId(), open, used);
    }
}
