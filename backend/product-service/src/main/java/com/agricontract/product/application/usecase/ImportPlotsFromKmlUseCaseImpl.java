package com.agricontract.product.application.usecase;

import com.agricontract.product.application.dto.PlotImportResult;
import com.agricontract.product.application.dto.PlotResponse;
import com.agricontract.product.application.kml.KmlPlacemark;
import com.agricontract.product.application.kml.KmlPlacemarkReader;
import com.agricontract.product.application.port.TransactionRunner;
import com.agricontract.product.application.usecase.PlotWriteKeys.Request;
import com.agricontract.product.common.exception.DuplicatePlotHouseholdException;
import com.agricontract.product.common.exception.NoPlacemarkImportedException;
import com.agricontract.product.common.exception.PlotLabelExistsException;
import com.agricontract.product.common.exception.WriteConflictException;
import com.agricontract.product.domain.model.PlotRegistryEntry;
import com.agricontract.product.domain.model.vo.PlotGeometry;
import com.agricontract.product.domain.model.vo.PlotSource;
import com.agricontract.product.domain.model.vo.PlotWriteOperation;
import com.agricontract.product.domain.model.vo.Province;
import com.agricontract.product.domain.service.PlotGeometries;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * registerPlot with a KML file. Each placemark is validated on its own: a bad one is reported by name and the rest
 * of the file still goes in (design §4). declaredProvince applies to every placemark of the file. A household the
 * seller already has is rejected with PLOT_LABEL_EXISTS and the other placemarks still register (D111).
 * Every accepted plot of the file and the Idempotency-Key commit together (D113); the province and overlap checks run
 * after the commit. When no placemark could be registered nothing is stored: 400 NO_PLACEMARK_IMPORTED.
 */
@Service
@RequiredArgsConstructor
public class ImportPlotsFromKmlUseCaseImpl implements ImportPlotsFromKmlUseCase {

    static final int MAX_PLACEMARKS = 1000;
    static final int CREATED = 201;

    private final PlotRegistrar plotRegistrar;
    private final PlotWriteKeys writeKeys;
    private final TransactionRunner transactionRunner;

    @Override
    public PlotImportResult execute(String sellerId, String idempotencyKey, byte[] kml, Province declaredProvince) {
        PlotWriteKeys.requireValid(idempotencyKey);
        if (declaredProvince == null) {
            throw new IllegalArgumentException("declaredProvince is required");
        }
        Request key = Request.of(PlotWriteOperation.REGISTER_PLOT, null, "KML")
                .field(declaredProvince)
                .bytes(kml)
                .build();
        Optional<PlotImportResult> replayed = writeKeys.replay(sellerId, idempotencyKey, key, PlotImportResult.class);
        if (replayed.isPresent()) {
            return replayed.get();
        }
        List<Candidate> candidates = candidates(KmlPlacemarkReader.read(kml));

        // a concurrent registration may take a label between the check and the insert; the second run rejects it
        for (int attempt = 1; ; attempt++) {
            try {
                Imported imported = transactionRunner.inTransaction(
                        () -> register(sellerId, idempotencyKey, key, candidates, declaredProvince));
                imported.entries().forEach(plotRegistrar::checkNewShape);
                return imported.result();
            } catch (DuplicatePlotHouseholdException | WriteConflictException | NoPlacemarkImportedException e) {
                // the same request with this key may have committed meanwhile: its answer, not the conflict
                Optional<PlotImportResult> concurrent = writeKeys.replay(sellerId, idempotencyKey, key,
                        PlotImportResult.class);
                if (concurrent.isPresent()) {
                    return concurrent.get();
                }
                if (!(e instanceof DuplicatePlotHouseholdException) || attempt > 1) {
                    throw e;
                }
            }
        }
    }

    private Imported register(String sellerId, String idempotencyKey, Request key, List<Candidate> candidates,
                              Province declaredProvince) {
        List<PlotRegistryEntry> entries = new ArrayList<>();
        List<PlotImportResult.Rejection> rejected = new ArrayList<>();
        for (Candidate candidate : candidates) {
            if (candidate.rejection() != null) {
                rejected.add(new PlotImportResult.Rejection(candidate.name(), candidate.rejection()));
                continue;
            }
            try {
                entries.add(plotRegistrar.create(sellerId, candidate.name(), candidate.geometry(),
                        PlotSource.KML_IMPORT, null, declaredProvince));
            } catch (PlotLabelExistsException e) {
                rejected.add(new PlotImportResult.Rejection(candidate.name(), PlotLabelExistsException.CODE));
            }
        }
        if (entries.isEmpty()) {
            throw new NoPlacemarkImportedException(rejected.stream()
                    .map(r -> r.placemark() + ": " + r.reason())
                    .collect(Collectors.joining("; ")));
        }
        PlotImportResult result = new PlotImportResult(entries.stream().map(PlotResponse::from).toList(), rejected);
        writeKeys.record(sellerId, idempotencyKey, key, CREATED, result);
        return new Imported(entries, result);
    }

    // everything decided from the file alone, before any lock is taken; previewPlotImport reads the same (#901)
    static List<Candidate> candidates(List<KmlPlacemark> placemarks) {
        if (placemarks.isEmpty()) {
            throw new IllegalArgumentException("KML contains no Placemark");
        }
        if (placemarks.size() > MAX_PLACEMARKS) {
            throw new IllegalArgumentException("KML has " + placemarks.size() + " placemarks; split files above "
                    + MAX_PLACEMARKS);
        }
        List<Candidate> candidates = new ArrayList<>(placemarks.size());
        Set<String> seenLabels = new HashSet<>();
        for (KmlPlacemark placemark : placemarks) {
            try {
                if (placemark.error() != null) {
                    throw new IllegalArgumentException(placemark.error());
                }
                // a placemark claims its label only once its geometry is valid, so a broken one never blocks a
                // valid placemark of the same household later in the file
                PlotGeometry geometry = geometry(placemark);
                // two placemarks of the same household in one file: the second would be refused anyway
                if (!seenLabels.add(PlotRegistryEntry.normalizeLabel(placemark.name()))) {
                    throw new IllegalArgumentException("Household label appears more than once in this file");
                }
                candidates.add(new Candidate(placemark.name(), geometry, null));
            } catch (IllegalArgumentException e) {
                candidates.add(new Candidate(placemark.name(), null, e.getMessage()));
            }
        }
        return candidates;
    }

    // shared with updatePlot, which takes the same placemarks
    static PlotGeometry geometry(KmlPlacemark placemark) {
        return switch (placemark.kind()) {
            case POINT -> {
                if (placemark.areaHectares() == null) {
                    // 0 or null would read as "no land"; the seller must state it (design §4)
                    throw new IllegalArgumentException(
                            "Point placemark needs its area in ExtendedData area_ha or dien_tich");
                }
                double[] c = placemark.shell().get(0);
                yield PlotGeometries.point(c[0], c[1], placemark.areaHectares());
            }
            case POLYGON -> PlotGeometries.polygon(placemark.shell(), placemark.holes());
            case REJECTED -> throw new IllegalArgumentException(placemark.error());
        };
    }

    /** A placemark ready to register, or the reason it is rejected. */
    record Candidate(String name, PlotGeometry geometry, String rejection) {
    }

    private record Imported(List<PlotRegistryEntry> entries, PlotImportResult result) {
    }
}
