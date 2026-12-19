package com.agricontract.product.application.usecase;

import com.agricontract.product.application.dto.PlotImportPreview;
import com.agricontract.product.application.dto.PlotImportPreview.PlacemarkPreview;
import com.agricontract.product.application.kml.KmlPlacemarkReader;
import com.agricontract.product.common.exception.PlotLabelExistsException;
import com.agricontract.product.domain.model.PlotRegistryEntry;
import com.agricontract.product.domain.model.vo.Province;
import com.agricontract.product.domain.repository.PlotRegistryRepository;
import com.agricontract.product.domain.service.PlotGeometries;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * previewPlotImport (#901): the same per-placemark checks as registerPlot with a KML, nothing saved. A placemark the
 * import would refuse carries the same reason, including PLOT_LABEL_EXISTS for a household the seller already has.
 * The province cross-check and the overlap check run after an import commits, so they are not part of the preview.
 */
@Service
@RequiredArgsConstructor
public class PreviewPlotImportUseCaseImpl implements PreviewPlotImportUseCase {

    private final PlotRegistryRepository plotRegistryRepository;

    @Override
    public PlotImportPreview execute(String sellerId, byte[] kml, Province declaredProvince) {
        if (declaredProvince == null) {
            throw new IllegalArgumentException("declaredProvince is required");
        }
        List<ImportPlotsFromKmlUseCaseImpl.Candidate> candidates =
                ImportPlotsFromKmlUseCaseImpl.candidates(KmlPlacemarkReader.read(kml));
        return new PlotImportPreview(candidates.stream().map(c -> preview(sellerId, c)).toList());
    }

    private PlacemarkPreview preview(String sellerId, ImportPlotsFromKmlUseCaseImpl.Candidate candidate) {
        if (candidate.rejection() != null) {
            return new PlacemarkPreview(candidate.name(), false, candidate.rejection(), null, null);
        }
        if (plotRegistryRepository.findBySellerIdAndHouseholdLabel(sellerId,
                PlotRegistryEntry.normalizeLabel(candidate.name())).isPresent()) {
            return new PlacemarkPreview(candidate.name(), false, PlotLabelExistsException.CODE, null, null);
        }
        return new PlacemarkPreview(candidate.name(), true, null, PlotGeometries.toGeoJson(candidate.geometry()),
                candidate.geometry().areaHectares());
    }
}
