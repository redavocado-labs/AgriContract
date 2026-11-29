package com.agricontract.product.application.usecase;

import com.agricontract.product.application.dto.PlotRegistryItem;
import com.agricontract.product.application.dto.UpdatePlotPinRequest;
import com.agricontract.product.application.kml.KmlPlacemark;
import com.agricontract.product.application.kml.KmlPlacemarkReader;
import com.agricontract.product.application.port.TransactionRunner;
import com.agricontract.product.common.exception.PlotNotFoundException;
import com.agricontract.product.common.exception.PlotUnderReviewException;
import com.agricontract.product.domain.model.PlotEdit;
import com.agricontract.product.domain.model.PlotRegistryEntry;
import com.agricontract.product.domain.model.vo.PlotGeometry;
import com.agricontract.product.domain.model.vo.PlotSource;
import com.agricontract.product.domain.model.vo.Province;
import com.agricontract.product.domain.model.vo.RegistryEntryId;
import com.agricontract.product.domain.repository.PlotRegistryRepository;
import com.agricontract.product.domain.repository.PlotReviewRepository;
import com.agricontract.product.domain.service.PlotGeometries;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.Clock;
import java.util.List;

/**
 * updatePlot (design §2.3c, D111/D113). The plot row is locked while the edit is decided, so it never races a review
 * being opened on the plot: with an open review the edit is refused and nothing changes. A new shape is compared
 * with other sellers' plots again after the commit, as for a new plot; the forest check picks it up as PENDING.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class UpdatePlotUseCaseImpl implements UpdatePlotUseCase {

    private final PlotRegistryRepository plotRegistryRepository;
    private final PlotReviewRepository plotReviewRepository;
    private final PlotRegistrar plotRegistrar;
    private final TransactionRunner transactionRunner;
    private final Clock clock;

    @Override
    public PlotRegistryItem withPin(String sellerId, String registryEntryId, UpdatePlotPinRequest request) {
        PlotRegistryEntry plot = ownLivePlot(sellerId, registryEntryId);
        if (request.householdLabel() != null) {
            requireSameLabel(plot, request.householdLabel());
        }
        PlotGeometry geometry = PlotGeometries.point(request.longitude(), request.latitude(), request.areaHectares());
        return edit(sellerId, plot.getRegistryEntryId(), geometry, PlotSource.MANUAL_PIN, request.accuracyMeters(),
                request.declaredProvince());
    }

    @Override
    public PlotRegistryItem withKml(String sellerId, String registryEntryId, byte[] kml, Province declaredProvince) {
        if (declaredProvince == null) {
            throw new IllegalArgumentException("declaredProvince is required");
        }
        PlotRegistryEntry plot = ownLivePlot(sellerId, registryEntryId);
        List<KmlPlacemark> placemarks = KmlPlacemarkReader.read(kml);
        if (placemarks.size() != 1) {
            throw new IllegalArgumentException("A KML for one plot must hold exactly one placemark, found "
                    + placemarks.size());
        }
        KmlPlacemark placemark = placemarks.get(0);
        if (placemark.error() != null) {
            throw new IllegalArgumentException(placemark.error());
        }
        requireSameLabel(plot, placemark.name());
        return edit(sellerId, plot.getRegistryEntryId(), ImportPlotsFromKmlUseCaseImpl.geometry(placemark),
                PlotSource.KML_IMPORT, null, declaredProvince);
    }

    private PlotRegistryItem edit(String sellerId, RegistryEntryId id, PlotGeometry geometry, PlotSource source,
                                  BigDecimal accuracyMeters, Province declaredProvince) {
        Edited edited = transactionRunner.inTransaction(() -> {
            PlotRegistryEntry plot = plotRegistryRepository.lockById(id)
                    .filter(p -> p.isOwnedBy(sellerId) && !p.isDeleted())
                    .orElseThrow(() -> new PlotNotFoundException(id.value()));
            if (plotReviewRepository.findOpenFor(id).isPresent()) {
                throw new PlotUnderReviewException(id.value());
            }
            PlotEdit change = plot.edit(geometry, source, accuracyMeters, declaredProvince, clock.instant());
            if (change != PlotEdit.NONE) {
                plotRegistryRepository.update(plot);
            }
            return new Edited(plot, change);
        });
        if (edited.change() != PlotEdit.NONE) {
            log.info("event=plot_edited plotId={} change={}", id.value(), edited.change());
        }
        if (edited.change() == PlotEdit.SHAPE) {
            plotRegistrar.reshaped(edited.plot());
        }
        return PlotRegistryItem.from(edited.plot(), plotReviewRepository.findLatestFor(List.of(id)).get(id));
    }

    // a first read outside the transaction, so a bad body is refused before any lock; the edit checks again locked
    private PlotRegistryEntry ownLivePlot(String sellerId, String registryEntryId) {
        return plotRegistryRepository.findAllById(List.of(new RegistryEntryId(registryEntryId))).stream()
                .filter(p -> p.isOwnedBy(sellerId) && !p.isDeleted())
                .findFirst()
                .orElseThrow(() -> new PlotNotFoundException(registryEntryId));
    }

    // the label is never changed here (D113): another name is most likely another household's file
    private static void requireSameLabel(PlotRegistryEntry plot, String label) {
        if (!PlotRegistryEntry.normalizeLabel(label).equals(plot.getHouseholdLabel())) {
            throw new IllegalArgumentException("This plot belongs to household " + plot.getHouseholdLabel()
                    + "; the household label cannot be changed");
        }
    }

    private record Edited(PlotRegistryEntry plot, PlotEdit change) {
    }
}
