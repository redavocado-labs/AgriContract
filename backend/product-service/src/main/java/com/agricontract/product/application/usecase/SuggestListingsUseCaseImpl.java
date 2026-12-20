package com.agricontract.product.application.usecase;

import com.agricontract.product.application.dto.ListingSuggestion;
import com.agricontract.product.application.dto.ListingSuggestion.Kind;
import com.agricontract.product.domain.repository.MarketplaceStatsRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

/**
 * Product names first, then regions, from listings a buyer can reserve from now (suspended ones never show, D158).
 * SELLER suggestions wait for organization names (#836).
 */
@Service
@RequiredArgsConstructor
public class SuggestListingsUseCaseImpl implements SuggestListingsUseCase {

    private final MarketplaceStatsRepository statsRepository;

    @Override
    public List<ListingSuggestion> execute(String q) {
        if (q == null || q.strip().length() < 2 || q.length() > 50) {
            throw new IllegalArgumentException("q must be 2 to 50 characters");
        }
        List<ListingSuggestion> suggestions = new ArrayList<>();
        statsRepository.productNamesContaining(q, MAX_SUGGESTIONS)
                .forEach(name -> suggestions.add(new ListingSuggestion(name, Kind.PRODUCT)));
        int left = MAX_SUGGESTIONS - suggestions.size();
        if (left > 0) {
            statsRepository.regionsContaining(q, left)
                    .forEach(region -> suggestions.add(new ListingSuggestion(region, Kind.REGION)));
        }
        return List.copyOf(suggestions);
    }
}
