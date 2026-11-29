package com.agricontract.product.application.usecase;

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
 * a household label the seller already has on a live plot is refused with PLOT_LABEL_EXISTS, and the seller changes
 * that plot with updatePlot. A deleted plot no longer holds its label (D113). Another seller's plot with the same
 * label is unrelated.
 * After the commit a new plot is compared with other sellers' plots (UC12, design §2.3c): an overlap or duplicate
 * opens a review, it never rejects the plot or fails the registration.
 */
@Slf4j
@Component
@RequiredArgsConstructor
class PlotRegistrar {

    private final PlotRegistryRepository plotRegistryRepository;
    private final PlotOverlapDetector overlapDetector;
    private final PlotReviewRaiser reviewRaiser;
    private final Clock clock;

    /**
     * Stores a new plot in the caller's transaction.
     *
     * @throws PlotLabelExistsException when the seller already has a live plot with this label; nothing is written
     * @throws com.agricontract.product.common.exception.DuplicatePlotHouseholdException when a concurrent
     *         registration of the label committed first; the caller's transaction can only roll back
     */
    PlotRegistryEntry create(String sellerId, String householdLabel, PlotGeometry geometry, PlotSource source,
                             BigDecimal accuracyMeters, Province declaredProvince) {
        String label = PlotRegistryEntry.normalizeLabel(householdLabel);
        if (plotRegistryRepository.findBySellerIdAndHouseholdLabel(sellerId, label).isPresent()) {
            throw new PlotLabelExistsException(label);
        }
        PlotRegistryEntry entry = PlotRegistryEntry.register(new RegistryEntryId(UUID.randomUUID().toString()),
                sellerId, label, geometry, source, accuracyMeters, declaredProvince, clock.instant());
        return plotRegistryRepository.create(entry);
    }

    /**
     * After a new plot or a new shape is committed: compared with other sellers' plots, as for a new plot. The write
     * stands whatever happens here.
     */
    void checkOverlaps(PlotRegistryEntry entry) {
        try {
            PlotReviewFindings findings = overlapDetector.detect(entry, plotRegistryRepository.findOtherSellersNear(
                    entry.getSellerId(), entry.getGeometry()));
            reviewRaiser.raise(entry.getRegistryEntryId(), entry.shape(), findings);
        } catch (RuntimeException e) {
            log.warn("event=plot_overlap_check_failed alert=OPERATOR plotId={}", entry.getRegistryEntryId().value(), e);
        }
    }
}
