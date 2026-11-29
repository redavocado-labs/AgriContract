package com.agricontract.contract.application.dto;

import com.agricontract.contract.domain.model.consent.SignerRole;
import com.agricontract.contract.domain.model.termination.MutualTerminationProposal;
import com.agricontract.contract.domain.model.termination.MutualTerminationRules;
import com.agricontract.contract.domain.model.termination.TerminationRights.Right;

import java.time.Instant;
import java.util.List;
import java.util.Map;

public record TerminationView(Proposal proposal, Map<SignerRole, Long> proposalsUsed, List<Right> rights) {
    public record Proposal(SignerRole proposedBy, Instant proposedAt, Instant expiresAt) {}

    public static TerminationView of(List<MutualTerminationProposal> proposals, List<Right> rights,
                                     boolean operating, Instant now) {
        Proposal open = operating ? MutualTerminationRules.open(proposals, now)
                .map(p -> new Proposal(p.proposedBy(), p.proposedAt(), p.expiresAt())).orElse(null) : null;
        return new TerminationView(open, Map.of(SignerRole.BUYER, MutualTerminationRules.used(SignerRole.BUYER, proposals),
                SignerRole.SELLER, MutualTerminationRules.used(SignerRole.SELLER, proposals)), rights);
    }
}
