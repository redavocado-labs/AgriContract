package com.agricontract.contract.infrastructure.web.dto;

import com.agricontract.contract.domain.model.milestone.MilestoneFlag;

/**
 * MilestoneRespondRequest (golden-flow-api.yaml, D80, D186): the CONTEST_MILESTONE_FLAG consent, flat as in /confirm,
 * and the seller's optional note. Unknown fields are refused.
 */
public record MilestoneRespondRequest(String statementVersion, String presentedContentHash, String note) {
    public MilestoneRespondRequest {
        new ConsentInput(statementVersion, presentedContentHash); // the same rules, the same 400
        MilestoneFlag.requireNote(note);
    }
}
