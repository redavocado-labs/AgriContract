package com.agricontract.product.infrastructure.persistence.repository;

import com.agricontract.product.domain.model.vo.PlotGeometry;
import com.agricontract.product.domain.model.vo.Province;
import com.agricontract.product.domain.model.vo.ProvinceAssessment;
import com.agricontract.product.domain.repository.ProvinceBoundaryRepository;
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
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import javax.sql.DataSource;
import java.math.BigDecimal;
import java.util.EnumSet;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The 34-province boundaries that scripts/demo/load-province-boundaries.sh loads (Free-GIS-Data, design §2.2.3), run
 * on real MySQL under the dataset version product-service reads by default.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({ProvinceBoundaryRepositoryImpl.class})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Testcontainers(disabledWithoutDocker = true)
class ProvinceBoundaryDataTest {

    // the module runs from backend/product-service
    private static final String SQL = "../scripts/demo/province-boundaries-free-gis-data-34-2025-07.sql";

    @Container
    @ServiceConnection
    static MySQLContainer<?> mysql = new MySQLContainer<>("mysql:8.0");

    @Autowired private ProvinceBoundaryRepository provinceBoundaryRepository;
    @Autowired private DataSource dataSource;
    @Autowired private JdbcTemplate jdbcTemplate;

    @BeforeEach
    void load() {
        ResourceDatabasePopulator populator = new ResourceDatabasePopulator(new FileSystemResource(SQL));
        populator.setSqlScriptEncoding("UTF-8");
        populator.execute(dataSource);
    }

    private static PlotGeometry pin(double lng, double lat) {
        return PlotGeometries.point(lng, lat, new BigDecimal("1.5"));
    }

    private EnumSet<Province> provincesAt(double lng, double lat) {
        return provinceBoundaryRepository.assess(pin(lng, lat)).map(a -> EnumSet.copyOf(a.matchedProvinces()))
                .orElse(EnumSet.noneOf(Province.class));
    }

    @Test
    void everyProvinceIsLoadedOnce_underTheDefaultDatasetVersion_andARerunReplacesThem() {
        load();

        assertThat(jdbcTemplate.queryForList("SELECT province FROM province_boundary "
                + "WHERE dataset_version = 'free-gis-data-34-2025-07' ORDER BY province", String.class))
                .containsExactlyInAnyOrderElementsOf(EnumSet.allOf(Province.class).stream().map(Enum::name).toList());
    }

    // the worked example of scripts/demo/README.md
    @Test
    void pinAtBuonMaThuot_isInDakLak_soDeclaringLamDongIsAMismatch() {
        ProvinceAssessment assessment = provinceBoundaryRepository.assess(pin(108.04, 12.67)).orElseThrow();

        assertThat(assessment.matchedProvinces()).containsExactly(Province.DAK_LAK);
        assertThat(assessment.mismatches(Province.LAM_DONG)).isTrue();
        assertThat(assessment.mismatches(Province.DAK_LAK)).isFalse();
    }

    // a vertex both provinces share: the borders were simplified once for both sides, so it touches both
    @Test
    void pointOnTheDakLakLamDongBorder_isInBoth() {
        assertThat(provincesAt(107.98425, 12.44587)).containsExactlyInAnyOrder(Province.DAK_LAK, Province.LAM_DONG);
    }

    @Test
    void otherProvinces_resolveToThemselves_theMislabelledSourceFeatureIncluded() {
        assertThat(provincesAt(105.85, 21.03)).containsExactly(Province.HA_NOI);
        assertThat(provincesAt(106.70, 10.78)).containsExactly(Province.HO_CHI_MINH);
        assertThat(provincesAt(106.76, 21.85)).containsExactly(Province.LANG_SON);
        // Cao Lãnh: the source labels this feature "Lạng Sơn"; the converter maps it by its code
        assertThat(provincesAt(105.63, 10.46)).containsExactly(Province.DONG_THAP);
        // the sea off Nha Trang: no boundary, so no verdict
        assertThat(provincesAt(109.60, 12.20)).isEmpty();
    }
}
