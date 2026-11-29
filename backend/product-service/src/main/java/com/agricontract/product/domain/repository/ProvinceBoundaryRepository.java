package com.agricontract.product.domain.repository;

import com.agricontract.product.domain.model.vo.PlotGeometry;
import com.agricontract.product.domain.model.vo.ProvinceAssessment;

import java.util.Optional;

// The 34-province boundaries of the active dataset version (design §2.2.3).
public interface ProvinceBoundaryRepository {

    /**
     * @return the provinces {@code geometry} intersects, or empty when no boundary of the dataset touches it, so
     * missing data is never reported as a mismatch
     */
    Optional<ProvinceAssessment> assess(PlotGeometry geometry);
}
