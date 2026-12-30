package com.agricontract.product.application.dto;

import java.util.List;

/** Contract MatchCandidatePage: no total, only whether this is the last page. */
public record MatchCandidatePage(List<MatchCandidate> content, int page, int size, boolean last) {
}
