package com.agricontract.product.application.usecase;

import com.agricontract.product.application.dto.MatchCandidatePage;
import com.agricontract.product.application.dto.MatchCandidateQuery;

/** findListingMatchCandidates (product design §8d): the listings rfq-service may score for an RFQ. */
public interface FindListingMatchCandidatesUseCase {

    MatchCandidatePage execute(MatchCandidateQuery query);
}
