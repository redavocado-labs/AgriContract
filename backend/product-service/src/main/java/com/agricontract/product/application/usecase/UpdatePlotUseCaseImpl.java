package com.agricontract.product.application.usecase;

import com.agricontract.product.application.dto.PlotRegistryItem;
import com.agricontract.product.application.dto.UpdatePlotPinRequest;
import com.agricontract.product.application.kml.KmlPlacemark;
import com.agricontract.product.application.kml.KmlPlacemarkReader;
import com.agricontract.product.application.port.TransactionRunner;
import com.agricontract.product.application.usecase.PlotWriteKeys.Request;
import com.agricontract.product.common.exception.PlotNotFoundException;
import com.agricontract.product.common.exception.PlotUnderReviewException;
import com.agricontract.product.common.exception.WriteConflictException;
import com.agricontract.product.domain.model.PlotEdit;
import com.agricontract.product.domain.model.PlotRegistryEntry;
import com.agricontract.product.domain.model.vo.PlotGeometry;
import com.agricontract.product.domain.model.vo.PlotSource;
import com.agricontract.product.domain.model.vo.PlotWriteOperation;
import com.agricontract.product.domain.model.vo.Province;
import com.agricontract.product.domain.model.vo.RegistryEntryId;
import com.agricontract.product.domain.repository.PlotRegistryRepository;
import com.agricontract.product.domain.repository.PlotReviewRepository;
import com.agricontract.product.domain.repository.PlotReviewRepository.PlotOnShape;
import com.agricontract.product.domain.service.PlotGeometries;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.Clock;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;

/**
 * updatePlot (design §2.3c, D111/D113). The plot row is locked while the edit is decided, so it never races a review
 * being opened on the plot: with an open review the edit is refused and nothing changes. The edit and its
 * Idempotency-Key commit together; a repeat of the request gets the first answer back, even if the plot changed
 * since. After the commit a new shape runs every check of a new plot (province, other sellers' plots; the forest
 * check picks it up as PENDING), and another declared province alone runs the province check.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class UpdatePlotUseCaseImpl implements UpdatePlotUseCase {

    static final int OK = 200;

    private final PlotRegistryRepository plotRegistryRepository;
    private final PlotReviewRepository plotReviewRepository;
    private final PlotRegistrar plotRegistrar;
    private final PlotWriteKeys writeKeys;
    private final TransactionRunner transactionRunner;
    private final Clock clock;

    @Override
    public PlotRegistryItem withPin(String sellerId, String registryEntryId, String idempotencyKey,
                                    UpdatePlotPinRequest request) {
        PlotWriteKeys.requireValid(idempotencyKey);
        RegistryEntryId id = new RegistryEntryId(registryEntryId);
        Request key = Request.of(PlotWriteOperation.UPDATE_PLOT, id, "PIN")
                .field(request.householdLabel())
                .field(request.latitude())
                .field(request.longitude())
                .field(request.areaHectares())
                .field(request.accuracyMeters())
                .field(request.declaredProvince())
                .build();
        return keyed(sellerId, idempotencyKey, key, () -> {
            PlotRegistryEntry plot = ownLivePlot(sellerId, id);
            if (request.householdLabel() != null) {
                requireSameLabel(plot, request.householdLabel());
            }
            PlotGeometry geometry = PlotGeometries.point(request.longitude(), request.latitude(),
                    request.areaHectares());
            return new Change(geometry, PlotSource.MANUAL_PIN, request.accuracyMeters(), request.declaredProvince());
        });
    }

    @Override
    public PlotRegistryItem withKml(String sellerId, String registryEntryId, String idempotencyKey, byte[] kml,
                                    Province declaredProvince) {
        PlotWriteKeys.requireValid(idempotencyKey);
        if (declaredProvince == null) {
            throw new IllegalArgumentException("declaredProvince is required");
        }
        RegistryEntryId id = new RegistryEntryId(registryEntryId);
        Request key = Request.of(PlotWriteOperation.UPDATE_PLOT, id, "KML")
                .field(declaredProvince)
                .bytes(kml)
                .build();
        return keyed(sellerId, idempotencyKey, key, () -> {
            PlotRegistryEntry plot = ownLivePlot(sellerId, id);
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
            return new Change(ImportPlotsFromKmlUseCaseImpl.geometry(placemark), PlotSource.KML_IMPORT, null,
                    declaredProvince);
        });
    }

    // the stored answer of this key if there is one, otherwise the edit read from the body
    private PlotRegistryItem keyed(String sellerId, String idempotencyKey, Request key, Supplier<Change> read) {
        Optional<PlotRegistryItem> replayed = writeKeys.replay(sellerId, idempotencyKey, key, PlotRegistryItem.class);
        if (replayed.isPresent()) {
            return replayed.get();
        }
        Change change = read.get();
        try {
            return edit(sellerId, idempotencyKey, key, change);
        } catch (WriteConflictException e) {
            // the same request with this key committed meanwhile: its answer
            return writeKeys.replay(sellerId, idempotencyKey, key, PlotRegistryItem.class).orElseThrow(() -> e);
        }
    }

    private PlotRegistryItem edit(String sellerId, String idempotencyKey, Request key, Change change) {
        RegistryEntryId id = key.target();
        Edited edited = transactionRunner.inTransaction(() -> {
            Optional<PlotRegistryEntry> locked = plotRegistryRepository.lockById(id);
            // the same request may have committed while this one waited for the lock: its answer, before any
            // refusal that depends on the plot as that request left it (an overlap review it opened, D113)
            Optional<PlotRegistryItem> committed = writeKeys.replay(sellerId, idempotencyKey, key,
                    PlotRegistryItem.class);
            if (committed.isPresent()) {
                return new Edited(null, PlotEdit.NONE, committed.get());
            }
            PlotRegistryEntry plot = locked
                    .filter(p -> p.isOwnedBy(sellerId) && !p.isDeleted())
                    .orElseThrow(() -> new PlotNotFoundException(id.value()));
            if (plotReviewRepository.findOpenFor(id).isPresent()) {
                throw new PlotUnderReviewException(id.value());
            }
            PlotEdit edit = plot.edit(change.geometry(), change.source(), change.accuracyMeters(),
                    change.declaredProvince(), clock.instant());
            if (edit != PlotEdit.NONE) {
                plotRegistryRepository.update(plot);
            }
            // D113: only a review opened on the plot's shape now is shown with it
            PlotOnShape current = new PlotOnShape(id, plot.shape());
            PlotRegistryItem body = PlotRegistryItem.from(plot,
                    plotReviewRepository.findLatestOn(List.of(current)).get(current));
            writeKeys.record(sellerId, idempotencyKey, key, OK, body);
            return new Edited(plot, edit, body);
        });
        if (edited.edit() != PlotEdit.NONE) {
            log.info("event=plot_edited plotId={} change={}", id.value(), edited.edit());
        }
        // a new shape runs every check of a new plot; another declared province only the province check (D113)
        switch (edited.edit()) {
            case SHAPE -> plotRegistrar.checkNewShape(edited.plot());
            case PROVINCE_ONLY -> plotRegistrar.checkProvince(edited.plot());
            case NONE -> { }
        }
        return edited.body();
    }

    // a first read outside the transaction, so a bad body is refused before any lock; the edit checks again locked
    private PlotRegistryEntry ownLivePlot(String sellerId, RegistryEntryId id) {
        return plotRegistryRepository.findAllById(List.of(id)).stream()
                .filter(p -> p.isOwnedBy(sellerId) && !p.isDeleted())
                .findFirst()
                .orElseThrow(() -> new PlotNotFoundException(id.value()));
    }

    // the label is never changed here (D113): another name is most likely another household's file
    private static void requireSameLabel(PlotRegistryEntry plot, String label) {
        if (!PlotRegistryEntry.normalizeLabel(label).equals(plot.getHouseholdLabel())) {
            throw new IllegalArgumentException("This plot belongs to household " + plot.getHouseholdLabel()
                    + "; the household label cannot be changed");
        }
    }

    private record Change(PlotGeometry geometry, PlotSource source, BigDecimal accuracyMeters,
                          Province declaredProvince) {
    }

    private record Edited(PlotRegistryEntry plot, PlotEdit edit, PlotRegistryItem body) {
    }
}
