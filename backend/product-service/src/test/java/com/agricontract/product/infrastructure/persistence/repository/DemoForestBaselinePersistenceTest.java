package com.agricontract.product.infrastructure.persistence.repository;

import com.agricontract.product.domain.model.vo.ForestBaselineAssessment;
import com.agricontract.product.domain.model.vo.GeoRiskLevel;
import com.agricontract.product.domain.model.vo.PlotGeometry;
import com.agricontract.product.domain.repository.ForestBaselineRepository;
import com.agricontract.product.domain.service.PlotGeometries;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Import;
import org.springframework.core.io.FileSystemResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.init.ScriptUtils;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import javax.sql.DataSource;
import java.math.BigDecimal;
import java.nio.file.Path;
import java.sql.Connection;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * #725: the demo forest baseline script (scripts/demo, not a migration) loaded on real MySQL gives the labels its
 * header and README promise, read the way product-service reads them (long-lat axis order, active dataset only).
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(ForestBaselineRepositoryImpl.class)
@TestPropertySource(properties = "plot.forest-baseline.dataset-version=demo-daklak-v1")
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Testcontainers(disabledWithoutDocker = true)
class DemoForestBaselinePersistenceTest {

    private static final Path SCRIPT = Path.of("..", "scripts", "demo", "forest-baseline-demo-daklak.sql");

    @Container
    @ServiceConnection
    static MySQLContainer<?> mysql = new MySQLContainer<>("mysql:8.0");

    @Autowired private ForestBaselineRepository forestBaselineRepository;
    @Autowired private DataSource dataSource;
    @Autowired private JdbcTemplate jdbcTemplate;

    @BeforeEach
    void loadTheDemoScript() throws Exception {
        try (Connection connection = dataSource.getConnection()) {
            ScriptUtils.executeSqlScript(connection, new FileSystemResource(SCRIPT));
        }
    }

    // ~1.6 ha square with its lower-left corner at (lng, lat)
    private static PlotGeometry plot(double lng, double lat) {
        double side = 0.0012;
        return PlotGeometries.polygon(List.of(new double[]{lng, lat}, new double[]{lng + side, lat},
                new double[]{lng + side, lat + side}, new double[]{lng, lat + side}, new double[]{lng, lat}), List.of());
    }

    private Optional<GeoRiskLevel> level(PlotGeometry geometry) {
        return forestBaselineRepository.assess(geometry).map(ForestBaselineAssessment::riskLevel);
    }

    @Test
    void plotOnADemoForestBlock_isHighRisk() {
        assertThat(level(plot(108.12, 12.74))).contains(GeoRiskLevel.HIGH_RISK);    // demo-nf-north
        assertThat(level(plot(107.96, 12.61))).contains(GeoRiskLevel.HIGH_RISK);    // demo-nf-west
    }

    @Test
    void plotOnTheAmbiguousBlock_isInconclusive() {
        assertThat(level(plot(108.16, 12.63))).contains(GeoRiskLevel.INCONCLUSIVE); // demo-ambiguous-east
    }

    @Test
    void plotElsewhereInTheCoverage_isLowRisk() {
        assertThat(level(plot(108.04, 12.67))).contains(GeoRiskLevel.LOW_RISK);     // Buôn Ma Thuột centre
        // a manual pin in the centre too
        assertThat(level(PlotGeometries.point(108.050123, 12.666789, new BigDecimal("1.5"))))
                .contains(GeoRiskLevel.LOW_RISK);
    }

    @Test
    void plotOutsideTheCoverage_getsNoAnswer() {
        assertThat(level(plot(106.90, 11.60))).isEmpty();
    }

    @Test
    void rerunningTheScript_replacesOnlyTheDemoRows() throws Exception {
        jdbcTemplate.update("INSERT INTO forest_baseline_coverage (dataset_version, coverage_id, extent) VALUES "
                + "('other-v1', 'keep', ST_GeomFromText('POLYGON((107 12, 108 12, 108 13, 107 13, 107 12))', 4326, "
                + "'axis-order=long-lat'))");
        loadTheDemoScript();

        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM forest_baseline_area WHERE dataset_version = "
                + "'demo-daklak-v1'", Integer.class)).isEqualTo(3);
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM forest_baseline_coverage WHERE dataset_version "
                + "= 'demo-daklak-v1'", Integer.class)).isEqualTo(1);
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM forest_baseline_coverage WHERE dataset_version "
                + "= 'other-v1'", Integer.class)).isEqualTo(1);
        jdbcTemplate.update("DELETE FROM forest_baseline_coverage WHERE dataset_version = 'other-v1'");
    }
}
