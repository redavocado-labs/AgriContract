package com.agricontract.contract.infrastructure.web.dto;

import com.agricontract.contract.domain.model.milestone.FlagIssueType;
import com.agricontract.contract.domain.model.milestone.MilestoneFlag;

/**
 * MilestoneFlagRequest (golden-flow-api.yaml, D80, D82): the issueType the buyer disputes and the
 * FLAG_MILESTONE_ISSUE consent, wrapped (unlike /confirm and /respond), and the buyer's optional note. Unknown fields are refused.
 */
public record MilestoneFlagRequest(FlagIssueType issueType, ConsentInput consent, String note) {
    public MilestoneFlagRequest {
        if (issueType == null) {
            throw new IllegalArgumentException("issueType is required (QUANTITY or QUALITY)");
        }
        if (consent == null) {
            throw new IllegalArgumentException("consent is required");
        }
        MilestoneFlag.requireNote(note);
    }
}
