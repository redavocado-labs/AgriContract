package com.agricontract.rfq.application.port;

import com.agricontract.rfq.application.dto.CandidatePage;
import com.agricontract.rfq.application.dto.CandidateQuery;

/** product-service findListingMatchCandidates; DependencyUnavailableException when it does not answer. */
public interface MatchCandidatePort {
    CandidatePage find(CandidateQuery query);
}
