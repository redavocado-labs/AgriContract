package com.agricontract.product.application.usecase;

import com.agricontract.product.application.dto.PlotResponse;
import com.agricontract.product.application.dto.RegisteredPlot;
import com.agricontract.product.common.exception.DuplicatePlotHouseholdException;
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
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/**
 * Create-or-update of one household plot, shared by KML import and manual pin (design §4): the seller's
 * existing entry with the same household label is updated in place, otherwise a new entry is created.
 * Lookup is always scoped to the seller, so one seller can never touch another seller's plot.
 * Every stored registration is then cross-checked against the declared province (design §2.2.2); the check is a
 * review signal only and never fails the registration. A new or moved plot is also compared with other sellers'
 * plots (UC12, design §2.3c): an overlap or duplicate opens a review, it never rejects the plot.
 */
@Slf4j
@Component
@RequiredArgsConstructor
class PlotRegistrar {

    private final PlotRegistryRepository plotRegistryRepository;
    private final ProvinceBoundaryRepository provinceBoundaryRepository;
    private final PlotOverlapDetector overlapDetector;
    private final PlotReviewRaiser reviewRaiser;
    private final Clock clock;

    RegisteredPlot register(String sellerId, String householdLabel, PlotGeometry geometry, PlotSource source,
                            BigDecimal accuracyMeters, Province declaredProvince) {
        String label = PlotRegistryEntry.normalizeLabel(householdLabel);
        Instant now = clock.instant();

        Optional<PlotRegistryEntry> existing = plotRegistryRepository.findBySellerIdAndHouseholdLabel(sellerId, label);
        if (existing.isPresent()) {
            return reimport(existing.get(), geometry, source, accuracyMeters, declaredProvince, now);
        }
        PlotRegistryEntry entry = PlotRegistryEntry.register(new RegistryEntryId(UUID.randomUUID().toString()),
                sellerId, label, geometry, source, accuracyMeters, declaredProvince, now);
        PlotRegistryEntry stored;
        try {
            stored = plotRegistryRepository.create(entry);
        } catch (DuplicatePlotHouseholdException e) {
            // a concurrent import of the same household inserted first; apply this one on top of it
            PlotRegistryEntry winner = plotRegistryRepository.findBySellerIdAndHouseholdLabel(sellerId, label)
                    .orElseThrow(() -> e);
            return reimport(winner, geometry, source, accuracyMeters, declaredProvince, now);
        }
        checkProvince(stored);
        checkOverlaps(stored, false);
        return new RegisteredPlot(PlotResponse.from(stored), true);
    }

    private RegisteredPlot reimport(PlotRegistryEntry entry, PlotGeometry geometry, PlotSource source,
                                    BigDecimal accuracyMeters, Province declaredProvince, Instant now) {
        boolean moved = !geometry.geometryHash().equals(entry.getGeometry().geometryHash());
        entry.reimport(geometry, source, accuracyMeters, declaredProvince, now);
        PlotRegistryEntry stored = plotRegistryRepository.update(entry);
        checkProvince(stored);
        // replaying the same shape finds the same overlaps again; only a changed shape is a new finding
        if (moved) {
            checkOverlaps(stored, true);
        }
        return new RegisteredPlot(PlotResponse.from(stored), false);
    }

    // After the entry is stored, so the audit record has its row; the registration stands whatever happens here.
    private void checkProvince(PlotRegistryEntry entry) {
        try {
            Optional<ProvinceAssessment> assessment = provinceBoundaryRepository.assess(entry.getGeometry());
            if (assessment.isEmpty()) {
                log.debug("Plot {} is outside every loaded province boundary; no province check",
                        entry.getRegistryEntryId().value());
                return;
            }
            ProvinceCheck check = entry.recordProvinceCheck(assessment.get(), clock.instant());
            if (!plotRegistryRepository.recordProvinceCheck(check)) {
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
            log.warn("Province check failed for plot {}", entry.getRegistryEntryId().value(), e);
        }
    }

    // like the province check: after the entry is stored, and the registration stands whatever happens here
    // reshaped: the open review follows the new shape's findings instead of keeping the old shape's overlaps
    private void checkOverlaps(PlotRegistryEntry entry, boolean reshaped) {
        try {
            PlotReviewFindings findings = overlapDetector.detect(entry, plotRegistryRepository.findOtherSellersNear(
                    entry.getSellerId(), entry.getGeometry(), overlapDetector.minPointDistanceMeters()));
            if (reshaped) {
                reviewRaiser.plotReshaped(entry.getRegistryEntryId(), findings);
            } else {
                reviewRaiser.raise(entry.getRegistryEntryId(), findings);
            }
        } catch (RuntimeException e) {
            log.warn("event=plot_overlap_check_failed alert=OPERATOR plotId={}", entry.getRegistryEntryId().value(), e);
        }
    }
}
