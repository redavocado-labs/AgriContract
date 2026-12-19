package com.agricontract.rfq.application.dto;

import com.agricontract.rfq.domain.matching.ListingCandidate;
import com.agricontract.rfq.domain.matching.MatchScore;

/** One scored listing as kept in rfq_match, with the seller reputation read when it was scored. */
public record StoredMatch(ListingCandidate listing, MatchScore score, SellerReputation reputation) {
}
