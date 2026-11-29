package com.agricontract.product.infrastructure.persistence.repository;

import com.agricontract.product.domain.model.vo.PlotGeometry;
import com.agricontract.product.domain.model.vo.Province;
import com.agricontract.product.domain.model.vo.ProvinceAssessment;
import com.agricontract.product.domain.repository.ProvinceBoundaryRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.EnumSet;
import java.util.List;
import java.util.Optional;

/**
 * Spatial lookup against the locally loaded 34-province boundaries (V13). The SRID 4326 spatial index limits
 * ST_Intersects to the boundaries whose bounding boxes touch the plot.
 */
@Repository
public class ProvinceBoundaryRepositoryImpl implements ProvinceBoundaryRepository {

    private static final String PLOT = "ST_GeomFromText(?, 4326, 'axis-order=long-lat')";

    private final JdbcTemplate jdbcTemplate;
    private final String datasetVersion;

    public ProvinceBoundaryRepositoryImpl(JdbcTemplate jdbcTemplate,
                                          @Value("${plot.province-boundary.dataset-version}") String datasetVersion) {
        this.jdbcTemplate = jdbcTemplate;
        this.datasetVersion = datasetVersion;
    }

    @Override
    public Optional<ProvinceAssessment> assess(PlotGeometry geometry) {
        // an unknown province name is a bad load and fails loudly instead of being skipped
        List<Province> provinces = jdbcTemplate.query("""
                        SELECT province FROM province_boundary
                        WHERE dataset_version = ? AND ST_Intersects(geom, %s)""".formatted(PLOT),
                (rs, i) -> Province.valueOf(rs.getString(1)), datasetVersion, geometry.wkt());
        if (provinces.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(new ProvinceAssessment(datasetVersion, EnumSet.copyOf(provinces)));
    }
}
