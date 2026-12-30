package com.agricontract.product.application.usecase;

import com.agricontract.product.application.dto.MatchCandidate;
import com.agricontract.product.application.dto.MatchCandidatePage;
import com.agricontract.product.application.dto.MatchCandidateQuery;
import com.agricontract.product.domain.model.Listing;
import com.agricontract.product.domain.model.PlotRegistryEntry;
import com.agricontract.product.domain.model.vo.EudrStatus;
import com.agricontract.product.domain.model.vo.ListingPlot;
import com.agricontract.product.domain.model.vo.RegistryEntryId;
import com.agricontract.product.domain.repository.ListingRepository;
import com.agricontract.product.domain.repository.MatchCandidateFilter;
import com.agricontract.product.domain.repository.PlotRegistryRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Applies the hard conditions of rfq design §3.1 that need only product data. The seller's reputation lock is not
 * one of them: rfq-service reads it itself. Provinces and eudrStatus are the registry's current values, like the
 * plot labels a buyer sees on the listing.
 */
@Service
@RequiredArgsConstructor
public class FindListingMatchCandidatesUseCaseImpl implements FindListingMatchCandidatesUseCase {

    private final ListingRepository listingRepository;
    private final PlotRegistryRepository plotRegistryRepository;

    @Override
    public MatchCandidatePage execute(MatchCandidateQuery query) {
        int size = query.size();
        Set<String> ids = query.listingIds() == null ? null
                : query.listingIds().stream().map(UUID::toString).collect(Collectors.toSet());
        MatchCandidateFilter filter = new MatchCandidateFilter(query.coffeeType(), query.quantityKg(),
                query.requireEudrPass(), ids);

        // one row more than the page tells whether another page follows, without a count
        List<Listing> found = listingRepository.findMatchCandidates(filter, (long) query.page() * size, size + 1);
        boolean last = found.size() <= size;
        List<Listing> listings = last ? found : found.subList(0, size);
        Map<RegistryEntryId, PlotRegistryEntry> plots = plotsOf(listings);
        return new MatchCandidatePage(listings.stream().map(listing -> candidate(listing, plots)).toList(),
                query.page(), size, last);
    }

    // one plot query per page of listings, not one per listing
    private Map<RegistryEntryId, PlotRegistryEntry> plotsOf(List<Listing> listings) {
        Set<RegistryEntryId> ids = listings.stream().flatMap(listing -> listing.getPlots().stream())
                .map(ListingPlot::sourceRegistryEntryId).collect(Collectors.toSet());
        return ids.isEmpty() ? Map.of() : plotRegistryRepository.findAllById(ids).stream()
                .collect(Collectors.toMap(PlotRegistryEntry::getRegistryEntryId, Function.identity()));
    }

    private static MatchCandidate candidate(Listing listing, Map<RegistryEntryId, PlotRegistryEntry> registry) {
        List<PlotRegistryEntry> plots = listing.getPlots().stream()
                .map(plot -> registry.get(plot.sourceRegistryEntryId())).filter(Objects::nonNull).toList();
        List<String> provinces = plots.stream().map(plot -> plot.getDeclaredProvince().name())
                .distinct().sorted().toList();
        EudrStatus eudrStatus = EudrStatus.worstOf(plots.stream()
                .map(plot -> EudrStatus.ofPlot(plot.getGeoRiskLevel())).toList());
        return MatchCandidate.of(listing, provinces, eudrStatus);
    }
}
