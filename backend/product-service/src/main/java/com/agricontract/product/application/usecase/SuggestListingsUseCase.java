package com.agricontract.product.application.usecase;

import com.agricontract.product.application.dto.ListingSuggestion;

import java.util.List;

/** suggestListings (#901): at most 10 product names then regions of open listings that contain q. */
public interface SuggestListingsUseCase {

    int MAX_SUGGESTIONS = 10;

    List<ListingSuggestion> execute(String q);
}
