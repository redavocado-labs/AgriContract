package com.agricontract.product.infrastructure.persistence.repository;

import com.agricontract.product.domain.model.PlotRegistryEntry;
import com.agricontract.product.domain.model.vo.PlotGeometry;
import com.agricontract.product.domain.model.vo.PlotSource;
import com.agricontract.product.domain.model.vo.Province;
import com.agricontract.product.domain.model.vo.ProvinceAssessment;
import com.agricontract.product.domain.model.vo.ProvinceCheck;
import com.agricontract.product.domain.model.vo.RegistryEntryId;
import com.agricontract.product.domain.repository.PlotRegistryRepository;
import com.agricontract.product.domain.repository.ProvinceBoundaryRepository;
import com.agricontract.product.domain.service.PlotGeometries;
import com.agricontract.product.infrastructure.persistence.mapper.PlotRegistryMapperImpl;
import com.agricontract.product.testsupport.PlotFixtures;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Province cross-check on real MySQL (V12): intersection with SRID 4326 boundaries in long-lat order, the active
 * dataset version only, and the conditional flag update with its append-only audit record (issue #141).
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({PlotRegistryRepositoryImpl.class, ProvinceBoundaryRepositoryImpl.class, PlotRegistryMapperImpl.class})
@TestPropertySource(properties = "plot.province-boundary.dataset-version=" + ProvinceCrossCheckPersistenceTest.DATASET)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Testcontainers(disabledWithoutDocker = true)
class ProvinceCrossCheckPersistenceTest {

    static final String DATASET = "free-gis-data-34-2025-07";
    private static final Instant NOW = Instant.now().truncatedTo(ChronoUnit.MICROS);

    @Container
    @ServiceConnection
    static MySQLContainer<?> mysql = new MySQLContainer<>("mysql:8.0");

    @Autowired private PlotRegistryRepository plotRegistryRepository;
    @Autowired private ProvinceBoundaryRepository provinceBoundaryRepository;
    @Autowired private JdbcTemplate jdbcTemplate;

    // closed long-lat square ring with its lower-left corner at (lng, lat)
    private static String square(double lng, double lat, double side) {
        return String.format(Locale.ROOT, "POLYGON((%f %f, %f %f, %f %f, %f %f, %f %f))", lng, lat, lng + side, lat,
                lng + side, lat + side, lng, lat + side, lng, lat);
    }

    private static PlotGeometry plot(double lng, double lat) {
        double side = 0.0015;
        return PlotGeometries.polygon(List.of(new double[]{lng, lat}, new double[]{lng + side, lat},
                new double[]{lng + side, lat + side}, new double[]{lng, lat + side}, new double[]{lng, lat}), List.of());
    }

    private void boundary(String dataset, Province province, String wkt) {
        jdbcTemplate.update("INSERT INTO province_boundary (dataset_version, province, geom) "
                + "VALUES (?, ?, ST_GeomFromText(?, 4326, 'axis-order=long-lat'))", dataset, province.name(), wkt);
    }

    private PlotRegistryEntry register(String id, PlotGeometry geometry, Province declared) {
        return plotRegistryRepository.create(PlotRegistryEntry.register(new RegistryEntryId(id), "seller-1",
                "Ho " + id, geometry, PlotSource.KML_IMPORT, null, declared, NOW));
    }

    private boolean flag(String id) {
        return Boolean.TRUE.equals(jdbcTemplate.queryForObject(
                "SELECT province_mismatch_flag FROM plot_registry_entry WHERE registry_entry_id = ?",
                Boolean.class, id));
    }

    private List<Map<String, Object>> audit(String id) {
        return jdbcTemplate.queryForList("SELECT geometry_hash, dataset_version, declared_province, province_mismatch, "
                + "CAST(matched_provinces AS CHAR) AS matched FROM plot_province_check WHERE registry_entry_id = ?", id);
    }

    @BeforeEach
    void setUp() {
        PlotFixtures.deletePlotsAndListings(jdbcTemplate);
        jdbcTemplate.update("DELETE FROM province_boundary");
        // two neighbouring blocks sharing the 108.0 meridian
        boundary(DATASET, Province.LAM_DONG, square(107.6, 12.0, 0.4));
        boundary(DATASET, Province.DAK_LAK, square(108.0, 12.0, 0.8));
        // another dataset version over the same ground must not count
        boundary("old-63", Province.GIA_LAI, square(108.0, 12.0, 0.8));
    }

    @Test
    void assess_returnsTheProvincesTheGeometryTouches_inTheActiveDatasetOnly() {
        assertThat(provinceBoundaryRepository.assess(plot(108.3, 12.3)))
                .hasValueSatisfying(a -> assertThat(a.sortedProvinces()).containsExactly(Province.DAK_LAK));
        // straddles the shared border
        assertThat(provinceBoundaryRepository.assess(plot(107.9995, 12.3)))
                .hasValueSatisfying(a -> assertThat(a.sortedProvinces())
                        .containsExactly(Province.LAM_DONG, Province.DAK_LAK));
        // long-lat order: a point in Dak Lak is not read as (lat, long)
        assertThat(provinceBoundaryRepository.assess(PlotGeometries.point(108.3, 12.3, new BigDecimal("1.5"))))
                .hasValueSatisfying(a -> assertThat(a.sortedProvinces()).containsExactly(Province.DAK_LAK));
    }

    @Test
    void assess_isEmptyOutsideEveryLoadedBoundary() {
        assertThat(provinceBoundaryRepository.assess(plot(106.9, 11.6))).isEmpty();
    }

    @Test
    void mismatch_isStoredOnTheEntry_withItsAuditRecord() {
        PlotRegistryEntry entry = register("p1", plot(108.3, 12.3), Province.LAM_DONG);
        ProvinceCheck check = entry.recordProvinceCheck(provinceBoundaryRepository.assess(entry.getGeometry())
                .orElseThrow(), NOW);

        assertThat(plotRegistryRepository.recordProvinceCheck(check)).isTrue();

        assertThat(flag("p1")).isTrue();
        assertThat(plotRegistryRepository.findAllById(List.of(new RegistryEntryId("p1"))).get(0)
                .isProvinceMismatch()).isTrue();
        assertThat(audit("p1")).singleElement().satisfies(row -> {
            assertThat(row).containsEntry("geometry_hash", plot(108.3, 12.3).geometryHash())
                    .containsEntry("dataset_version", DATASET).containsEntry("declared_province", "LAM_DONG");
            assertThat(row.get("province_mismatch")).isIn(true, 1, 1L);
            assertThat((String) row.get("matched")).isEqualTo("[\"DAK_LAK\"]");
        });
    }

    @Test
    void resultOvertakenByAReimport_isDropped_andLeavesNoAuditRecord() {
        PlotRegistryEntry entry = register("p1", plot(108.3, 12.3), Province.LAM_DONG);
        ProvinceAssessment assessment = provinceBoundaryRepository.assess(entry.getGeometry()).orElseThrow();
        ProvinceCheck stale = entry.recordProvinceCheck(assessment, NOW);
        // a concurrent re-import now declares the province the coordinates really fall in
        PlotRegistryEntry current = plotRegistryRepository.findAllById(List.of(new RegistryEntryId("p1"))).get(0);
        current.reimport(current.getGeometry(), PlotSource.KML_IMPORT, null, Province.DAK_LAK, NOW);
        plotRegistryRepository.update(current);

        assertThat(plotRegistryRepository.recordProvinceCheck(stale)).isFalse();

        assertThat(flag("p1")).isFalse();
        assertThat(audit("p1")).isEmpty();
    }
}
