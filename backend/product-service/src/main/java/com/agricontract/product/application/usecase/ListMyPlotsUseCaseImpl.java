package com.agricontract.product.application.usecase;

import com.agricontract.product.application.dto.PlotRegistryItem;
import com.agricontract.product.application.dto.PlotRegistryPage;
import com.agricontract.product.domain.repository.PageQuery;
import com.agricontract.product.domain.model.PlotRegistryEntry;
import com.agricontract.product.domain.model.PlotReview;
import com.agricontract.product.domain.model.vo.RegistryEntryId;
import com.agricontract.product.domain.repository.PlotRegistryRepository;
import com.agricontract.product.domain.repository.PlotReviewRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;

// Design §4: only the caller's own entries; sellerId always comes from the authenticated principal.
@Service
@RequiredArgsConstructor
public class ListMyPlotsUseCaseImpl implements ListMyPlotsUseCase {

    private final PlotRegistryRepository plotRegistryRepository;
    private final PlotReviewRepository plotReviewRepository;

    @Override
    public PlotRegistryPage execute(String sellerId, PageQuery page) {
        List<PlotRegistryEntry> entries = plotRegistryRepository.findBySellerIdNewestFirst(sellerId, page);
        Map<RegistryEntryId, PlotReview> reviews = entries.isEmpty() ? Map.of()
                : plotReviewRepository.findLatestFor(entries.stream().map(PlotRegistryEntry::getRegistryEntryId)
                .toList());
        List<PlotRegistryItem> content = entries.stream()
                .map(e -> PlotRegistryItem.from(e, reviews.get(e.getRegistryEntryId()))).toList();
        long total = plotRegistryRepository.countBySellerId(sellerId);
        return new PlotRegistryPage(content, page.page(), page.size(), total,
                (int) ((total + page.size() - 1) / page.size()));
    }
}
