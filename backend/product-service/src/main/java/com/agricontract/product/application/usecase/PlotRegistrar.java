package com.agricontract.product.application.usecase;

import com.agricontract.product.application.dto.PlotResponse;
import com.agricontract.product.common.exception.DuplicatePlotHouseholdException;
import com.agricontract.product.common.exception.PlotLabelExistsException;
import com.agricontract.product.domain.model.PlotRegistryEntry;
import com.agricontract.product.domain.model.vo.PlotGeometry;
import com.agricontract.product.domain.model.vo.PlotReviewFindings;
import com.agricontract.product.domain.model.vo.PlotSource;
import com.agricontract.product.domain.model.vo.Province;
import com.agricontract.product.domain.model.vo.RegistryEntryId;
import com.agricontract.product.domain.repository.PlotRegistryRepository;
import com.agricontract.product.domain.service.PlotOverlapDetector;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.Clock;
import java.util.UUID;

/**
 * Registration of one household plot, shared by KML import and manual pin. Registering never updates a plot (D111):
 * a household label the seller already has is refused with PLOT_LABEL_EXISTS, and the seller changes that plot with
 * updatePlot. Another seller's plot with the same label is unrelated.
 * A new plot is then compared with other sellers' plots (UC12, design §2.3c): an overlap or duplicate opens a review,
 * it never rejects the plot or fails the registration.
 */
@Slf4j
@Component
@RequiredArgsConstructor
class PlotRegistrar {

    private final PlotRegistryRepository plotRegistryRepository;
    private final PlotOverlapDetector overlapDetector;
    private final PlotReviewRaiser reviewRaiser;
    private final Clock clock;

    PlotResponse register(String sellerId, String householdLabel, PlotGeometry geometry, PlotSource source,
                          BigDecimal accuracyMeters, Province declaredProvince) {
        String label = PlotRegistryEntry.normalizeLabel(householdLabel);
        if (plotRegistryRepository.findBySellerIdAndHouseholdLabel(sellerId, label).isPresent()) {
            throw new PlotLabelExistsException(label);
        }
        PlotRegistryEntry entry = PlotRegistryEntry.register(new RegistryEntryId(UUID.randomUUID().toString()),
                sellerId, label, geometry, source, accuracyMeters, declaredProvince, clock.instant());
        PlotRegistryEntry stored;
        try {
            stored = plotRegistryRepository.create(entry);
        } catch (DuplicatePlotHouseholdException e) {
            // a concurrent registration of the same household committed first
            throw new PlotLabelExistsException(label);
        }
        checkOverlaps(stored);
        return PlotResponse.from(stored);
    }

    /** After a new shape is stored (updatePlot): compared with other sellers' plots again, as for a new plot. */
    void reshaped(PlotRegistryEntry entry) {
        checkOverlaps(entry);
    }

    // after the entry is stored; the registration stands whatever happens here
    private void checkOverlaps(PlotRegistryEntry entry) {
        try {
            PlotReviewFindings findings = overlapDetector.detect(entry, plotRegistryRepository.findOtherSellersNear(
                    entry.getSellerId(), entry.getGeometry()));
            reviewRaiser.raise(entry.getRegistryEntryId(), findings);
        } catch (RuntimeException e) {
            log.warn("event=plot_overlap_check_failed alert=OPERATOR plotId={}", entry.getRegistryEntryId().value(), e);
        }
    }
}
