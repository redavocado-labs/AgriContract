package com.agricontract.contract.application.dto;

import com.agricontract.contract.domain.model.breach.BreachCase;
import com.agricontract.contract.domain.model.breach.BreachCaseComputedResolution;
import com.agricontract.contract.domain.model.breach.BreachCaseStatus;
import com.agricontract.contract.domain.model.breach.BreachReasonCode;
import com.agricontract.contract.domain.model.breach.BreachRequester;
import com.agricontract.contract.domain.model.breach.BreachSeverity;
import com.agricontract.contract.domain.model.breach.ContestStatus;
import com.agricontract.contract.domain.model.breach.DecisionSource;
import com.agricontract.contract.domain.model.consent.SignerRole;

import java.time.Instant;
import java.util.List;

/** A breach case as it is read (D84): what the use cases return instead of the BreachCase aggregate. */
public record BreachCaseView(String breachCaseId, String contractId, String milestoneId, BreachRequester requestedBy,
                             SignerRole allegedBreachingRole, BreachReasonCode breachReasonCode,
                             BreachSeverity severity, List<String> evidenceFileIds, SignerRole finalBreachingRole,
                             DecisionSource decisionSource, BreachCaseStatus status, ContestStatus contestStatus,
                             Instant contestDeadline, BreachCaseComputedResolution computedResolution,
                             Instant reportedAt, Instant resolvedAt, String resolvedByActorId) {

    public static BreachCaseView from(BreachCase c) {
        return new BreachCaseView(c.breachCaseId(), c.contractId(), c.milestoneId(), c.requestedBy(),
                c.allegedBreachingRole(), c.breachReasonCode(), c.severity(), c.evidenceFileIds(),
                c.finalBreachingRole(), c.decisionSource(), c.status(), c.contestStatus(), c.contestDeadline(),
                c.computedResolution(), c.reportedAt(), c.resolvedAt(), c.resolvedByActorId());
    }
}
