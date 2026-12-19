package com.agricontract.product.application.dto;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

/**
 * PlotImportPreview (previewPlotImport, #901): each placemark of the file with what an import would do with it,
 * nothing saved. reason is the refusal an import would give; geoJson and areaHectares are set when ok.
 */
public record PlotImportPreview(List<PlacemarkPreview> plots) {

    public record PlacemarkPreview(String placemark, boolean ok, String reason, Map<String, Object> geoJson,
                                   BigDecimal areaHectares) {
    }
}
