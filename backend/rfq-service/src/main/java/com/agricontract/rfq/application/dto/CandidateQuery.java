package com.agricontract.rfq.application.dto;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/** MatchCandidateQuery; listingIds empty means scan every listing. */
public record CandidateQuery(String coffeeType, BigDecimal quantityKg, boolean requireEudrPass, List<UUID> listingIds,
                             int page, int size) {
    public CandidateQuery {
        listingIds = List.copyOf(listingIds);
    }
}
