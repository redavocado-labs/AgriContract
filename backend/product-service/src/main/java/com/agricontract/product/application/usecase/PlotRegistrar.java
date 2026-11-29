package com.agricontract.product.application.usecase;

import com.agricontract.product.application.port.TransactionRunner;
import com.agricontract.product.common.exception.PlotLabelExistsException;
import com.agricontract.product.domain.model.PlotRegistryEntry;
import com.agricontract.product.domain.model.vo.PlotGeometry;
import com.agricontract.product.domain.model.vo.PlotReviewFindings;
import com.agricontract.product.domain.model.vo.PlotSource;
import com.agricontract.product.domain.model.vo.Province;
import com.agricontract.product.domain.model.vo.ProvinceAssessment;
import com.agricontract.product.domain.model.vo.ProvinceCheck;
import com.agricontract.product.domain.model.vo.RegistryEntryId;
import com.agricontract.product.domain.repository.PlotRegistryRepository;
import com.agricontract.product.domain.repository.ProvinceBoundaryRepository;
import com.agricontract.product.domain.service.PlotOverlapDetector;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.Clock;
import java.util.Optional;
import java.util.UUID;

/**
 * Registration of one household plot, shared by KML import and manual pin. Registering never updates a plot (D111):
 * a household label the seller already has on a live plot is refused with PLOT_LABEL_EXISTS, and the seller changes
 * that plot with updatePlot. A deleted plot no longer holds its label (D113). Another seller's plot with the same
 * label is unrelated.
 * After the commit a new plot, a new shape or a new declared province is cross-checked against the declared province
 * (design §2.2.2, D107): a mismatch flags the plot for its seller and opens (or adds PROVINCE_MISMATCH to) its UC12
 * review. A new plot or a new shape is also compared with other sellers' plots (UC12, design §2.3c): an overlap or
 * duplicate opens a review. Neither ever rejects the plot or fails the write.
 */
@Slf4j
@Component
@RequiredArgsConstructor
class PlotRegistrar {

    private final PlotRegistryRepository plotRegistryRepository;
    private final ProvinceBoundaryRepository provinceBoundaryRepository;
    private final PlotOverlapDetector overlapDetector;
    private final PlotReviewRaiser reviewRaiser;
    private final TransactionRunner transactionRunner;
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

    /** After a new plot or a new shape is committed: every check of a new plot. */
    void checkNewShape(PlotRegistryEntry entry) {
        checkProvince(entry);
        checkOverlaps(entry);
    }

    /**
     * After the declared province or the shape is committed: the province cross-check. The conditional result, its
     * audit record and the review it raises commit together, against the shape and province that were compared, so a
     * mismatch is never left without its Operator review and a result overtaken by an edit or a delete changes
     * nothing. The write stands whatever happens here.
     */
    void checkProvince(PlotRegistryEntry entry) {
        try {
            Optional<ProvinceAssessment> assessment = provinceBoundaryRepository.assess(entry.getGeometry());
            if (assessment.isEmpty()) {
                log.debug("Plot {} is outside every loaded province boundary; no province check",
                        entry.getRegistryEntryId().value());
                return;
            }
            ProvinceCheck check = entry.recordProvinceCheck(assessment.get(), clock.instant());
            boolean applied = transactionRunner.inTransaction(() -> {
                // holds the plot row from here to the commit, so the review below is raised on the same version
                if (!plotRegistryRepository.recordProvinceCheck(check)) {
                    return false;
                }
                if (check.mismatch()) {
                    // D107: a UC12 review asks for a cadastral extract, which states the parcel's province
                    reviewRaiser.raise(check.registryEntryId(), check.shape(), PlotReviewFindings.provinceMismatch());
                }
                return true;
            });
            if (!applied) {
                log.debug("Plot {} changed during its province check; result dropped",
                        check.registryEntryId().value());
                return;
            }
            if (check.mismatch()) {
                log.info("event=plot_province_mismatch plotId={} declared={} matched={} dataset={}",
                        check.registryEntryId().value(), check.declaredProvince(), check.matchedProvinces(),
                        check.datasetVersion());
            }
        } catch (RuntimeException e) {
            log.warn("event=plot_province_check_failed alert=OPERATOR plotId={}", entry.getRegistryEntryId().value(),
                    e);
        }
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
