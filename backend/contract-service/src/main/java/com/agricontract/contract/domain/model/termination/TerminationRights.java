package com.agricontract.contract.domain.model.termination;

import com.agricontract.calendar.VietnamBusinessDays;
import com.agricontract.contract.domain.exception.ContractConflictException;
import com.agricontract.contract.domain.exception.UnauthorizedContractAccessException;
import com.agricontract.contract.domain.model.breach.BreachReasonCode;
import com.agricontract.contract.domain.model.consent.SignerRole;
import com.agricontract.contract.domain.model.milestone.FundingStatus;
import com.agricontract.contract.domain.model.milestone.FundingCure;
import com.agricontract.contract.domain.model.milestone.Milestone;
import com.agricontract.contract.domain.model.remedy.RemedyDecision;
import com.agricontract.contract.domain.model.remedy.RemedyStatus;

import java.time.Instant;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.HashMap;
import java.util.Objects;

/** One snapshot for both the contract detail and the execute command (D105). */
public final class TerminationRights {
    public record Right(String attributionDecisionId, String breachCaseId, SignerRole holderRole,
                        BreachReasonCode breachReasonCode, Instant expiresAt, boolean blocked) {}

    private final List<RemedyDecision> faults;
    private final Map<String, Instant> deadlines = new HashMap<>();
    private final EnumSet<SignerRole> blocked = EnumSet.noneOf(SignerRole.class);
    private final Instant now;

    public TerminationRights(List<RemedyDecision> faults, List<Milestone> milestones,
                             VietnamBusinessDays calendar, Instant now) {
        this.now = now;
        this.faults = List.copyOf(faults);
        for (RemedyDecision fault : faults) {
            if (fault.status() == RemedyStatus.FINALIZED) {
                Instant start = startOfWindow(fault.finalizedAt(), milestones);
                deadlines.put(fault.attributionDecisionId(), start == null ? null : calendar.deadline(start, 3));
                if (expired(fault)) {
                    continue;
                }
            }
            blocked.add(fault.finalBreachingRole());
        }
        if (milestones.stream().anyMatch(m -> m.fundingStatus() == FundingStatus.FUNDING_FAILED
                && FundingCure.INSUFFICIENT_BALANCE.equals(m.lastFundingFailureReason())
                && faults.stream().noneMatch(f -> f.status() == RemedyStatus.FINALIZED
                        && f.breachReasonCode() == BreachReasonCode.FUNDING_FAILURE
                        && m.milestoneId().equals(f.milestoneId())))) {
            blocked.add(SignerRole.BUYER);
        }
    }

    // Only deliveries already in progress when this fault became final can postpone its deadline.
    private static Instant startOfWindow(Instant finalized, List<Milestone> milestones) {
        Instant start = finalized;
        for (Milestone milestone : milestones) {
            if (milestone.sellerWeighing() == null || milestone.sellerWeighing().firstDeclaredAt().isAfter(finalized)) {
                continue;
            }
            if (milestone.settlement() == null) {
                return null;
            }
            if (milestone.settlement().settledAt().isAfter(start)) {
                start = milestone.settlement().settledAt();
            }
        }
        return start;
    }

    private boolean expired(RemedyDecision fault) {
        Instant deadline = deadlines.get(fault.attributionDecisionId());
        return deadline != null && !now.isBefore(deadline);
    }

    public List<Right> open() {
        return faults.stream().filter(f -> f.status() == RemedyStatus.FINALIZED && !expired(f)).map(f -> {
            SignerRole holder = f.finalBreachingRole() == SignerRole.BUYER ? SignerRole.SELLER : SignerRole.BUYER;
            return new Right(f.attributionDecisionId(), f.breachCaseId(), holder, f.breachReasonCode(),
                    deadlines.get(f.attributionDecisionId()), blocked.contains(holder));
        }).toList();
    }

    public RemedyDecision requireBasis(String attributionId, String caseId, SignerRole caller) {
        RemedyDecision basis = faults.stream().filter(f -> f.status() == RemedyStatus.FINALIZED
                && f.attributionDecisionId().equals(attributionId)
                && (caseId == null || Objects.equals(caseId, f.breachCaseId()))).findFirst().orElseThrow(() ->
                new ContractConflictException(ContractConflictException.TERMINATION_BASIS_INVALID,
                        "The contract has no final fault decision matching the supplied basis."));
        if (basis.finalBreachingRole() == caller) {
            throw new UnauthorizedContractAccessException("Only the injured party can terminate for breach.");
        }
        if (expired(basis)) {
            throw new ContractConflictException(ContractConflictException.TERMINATION_RIGHT_EXPIRED,
                    "The right to terminate on this decision has expired.");
        }
        if (blocked.contains(caller)) {
            throw new ContractConflictException(ContractConflictException.TERMINATION_RIGHT_BLOCKED,
                    "The requesting party has an open fault or funding cure window.");
        }
        return basis;
    }
}
