package com.agricontract.product.application.usecase;

import com.agricontract.product.application.dto.ListingSuggestion;
import com.agricontract.product.application.dto.ListingSuggestion.Kind;
import com.agricontract.product.domain.repository.MarketplaceStatsRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

/**
 * Product names first, then regions, then the sellers' organization names (#836), from listings a buyer can reserve
 * from now (suspended ones never show, D158).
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
        if (suggestions.size() < MAX_SUGGESTIONS) {
            statsRepository.regionsContaining(q, MAX_SUGGESTIONS - suggestions.size())
                    .forEach(region -> suggestions.add(new ListingSuggestion(region, Kind.REGION)));
        }
        if (suggestions.size() < MAX_SUGGESTIONS) {
            statsRepository.sellerOrganizationsContaining(q, MAX_SUGGESTIONS - suggestions.size())
                    .forEach(seller -> suggestions.add(new ListingSuggestion(seller, Kind.SELLER)));
        }
        return List.copyOf(suggestions);
    }
}
