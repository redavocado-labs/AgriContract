package com.agricontract.contract.application.dto;

import com.agricontract.contract.domain.model.breach.BreachReasonCode;
import com.agricontract.contract.domain.model.breach.DecisionSource;
import com.agricontract.contract.domain.model.breach.QualityDisposition;
import com.agricontract.contract.domain.model.consent.SignerRole;
import com.agricontract.contract.domain.model.remedy.InspectionFeeParty;
import com.agricontract.contract.domain.model.remedy.RemedyDecision;
import com.agricontract.contract.domain.model.remedy.RemedyFundType;
import com.agricontract.contract.domain.model.remedy.RemedyStatus;
import com.agricontract.contract.domain.model.remedy.RemedyType;
import com.agricontract.contract.domain.model.terms.VndAmount;

import java.time.Instant;
import java.util.List;

/** A money decision as the parties read it (D99): what the read use cases return instead of the RemedyDecision. */
public record RemedyDecisionView(String remedyDecisionId, RemedyStatus status, DecisionSource decisionSource,
                                 SignerRole finalBreachingRole, BreachReasonCode breachReasonCode,
                                 QualityDisposition qualityDisposition, VndAmount penaltyAmount,
                                 VndAmount penaltyDebtAmount, InspectionFeeParty inspectionFeeParty,
                                 int settledMilestoneCount, Instant createdAt, Instant finalizedAt, List<Leg> legs) {

    public record Leg(String remedyLegId, RemedyType remedyType, RemedyFundType fundType, SignerRole role,
                      VndAmount amount) {
    }

    public static RemedyDecisionView from(RemedyDecision d) {
        return new RemedyDecisionView(d.remedyDecisionId(), d.status(), d.decisionSource(), d.finalBreachingRole(),
                d.breachReasonCode(), d.qualityDisposition(), d.penaltyAmount(), d.penaltyDebtAmount(),
                d.inspectionFeeParty(), d.settledMilestoneCount(), d.createdAt(), d.finalizedAt(),
                d.legs().stream().map(l -> new Leg(l.remedyLegId(), l.remedyType(), l.fundType(), l.role(),
                        l.amount())).toList());
    }
}
