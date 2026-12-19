package com.agricontract.rfq.application.dto;

import com.agricontract.rfq.domain.matching.ListingCandidate;
import java.util.List;

public record CandidatePage(List<ListingCandidate> content, boolean last) {
    public CandidatePage {
        content = List.copyOf(content);
    }
}
