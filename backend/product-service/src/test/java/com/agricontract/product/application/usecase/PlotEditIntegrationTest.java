package com.agricontract.product.application.usecase;

import com.agricontract.product.application.dto.PlotRegistryItem;
import com.agricontract.product.application.dto.UpdatePlotPinRequest;
import com.agricontract.product.application.port.UserContactPort;
import com.agricontract.product.common.exception.PlotLabelExistsException;
import com.agricontract.product.common.exception.PlotNotFoundException;
import com.agricontract.product.common.exception.PlotUnderReviewException;
import com.agricontract.product.domain.model.vo.GeoVerificationStatus;
import com.agricontract.product.domain.model.vo.PlotGeometry;
import com.agricontract.product.domain.model.vo.PlotReviewFindings;
import com.agricontract.product.domain.model.vo.PlotReviewReason;
import com.agricontract.product.domain.model.vo.PlotSource;
import com.agricontract.product.domain.model.vo.Province;
import com.agricontract.product.domain.model.vo.RegistryEntryId;
import com.agricontract.product.domain.repository.PageQuery;
import com.agricontract.product.domain.repository.PlotReviewRepository;
import com.agricontract.product.domain.service.PlotGeometries;
import com.agricontract.product.infrastructure.config.ClockConfig;
import com.agricontract.product.infrastructure.config.PlotReviewConfig;
import com.agricontract.product.infrastructure.persistence.SpringTransactionRunner;
import com.agricontract.product.infrastructure.persistence.mapper.PlotRegistryMapperImpl;
import com.agricontract.product.infrastructure.persistence.repository.PlotRegistryRepositoryImpl;
import com.agricontract.product.infrastructure.persistence.repository.PlotReviewRepositoryImpl;
import com.agricontract.product.testsupport.PlotFixtures;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.mock.mockito.MockBean;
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
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Registering, editing and deleting a plot on real MySQL (design §2.3c, D111/D113): registering never updates, an
 * edit reruns the checks of a new plot, an open review blocks edit and delete, and a deleted plot leaves "My plots"
 * and the overlap comparison.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({PlotRegistryRepositoryImpl.class, PlotReviewRepositoryImpl.class, PlotRegistryMapperImpl.class,
        ClockConfig.class, PlotReviewConfig.class, SpringTransactionRunner.class, PlotRegistrar.class,
        PlotReviewRaiser.class, ImportPlotsFromKmlUseCaseImpl.class, UpdatePlotUseCaseImpl.class,
        DeletePlotUseCaseImpl.class, ListMyPlotsUseCaseImpl.class})
@TestPropertySource(properties = "plot.review.min-overlap-percent=10")
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Testcontainers(disabledWithoutDocker = true)
class PlotEditIntegrationTest {

    private static final String SELLER = UUID.randomUUID().toString();
    private static final String OTHER_SELLER = UUID.randomUUID().toString();

    @Container
    @ServiceConnection
    static MySQLContainer<?> mysql = new MySQLContainer<>("mysql:8.0");

    @MockBean private UserContactPort userContactPort;
    @Autowired private PlotRegistrar registrar;
    @Autowired private PlotReviewRaiser raiser;
    @Autowired private ImportPlotsFromKmlUseCase importKml;
    @Autowired private UpdatePlotUseCase updatePlot;
    @Autowired private DeletePlotUseCase deletePlot;
    @Autowired private ListMyPlotsUseCase listMyPlots;
    @Autowired private PlotReviewRepository reviews;
    @Autowired private JdbcTemplate jdbcTemplate;

    @BeforeEach
    void setUp() {
        PlotFixtures.deletePlotsAndListings(jdbcTemplate);
    }

    private static PlotGeometry square(double lng, double lat, double side) {
        return PlotGeometries.polygon(List.of(new double[]{lng, lat}, new double[]{lng + side, lat},
                new double[]{lng + side, lat + side}, new double[]{lng, lat + side}, new double[]{lng, lat}), List.of());
    }

    private static byte[] kml(String... placemarks) {
        StringBuilder body = new StringBuilder("<kml xmlns=\"http://www.opengis.net/kml/2.2\"><Document>");
        for (String placemark : placemarks) {
            body.append(placemark);
        }
        return body.append("</Document></kml>").toString().getBytes(StandardCharsets.UTF_8);
    }

    private static String squarePlacemark(String name, double lng, double lat, double side) {
        return String.format(Locale.ROOT, "<Placemark><name>%s</name><Polygon><outerBoundaryIs><LinearRing>"
                        + "<coordinates>%f,%f %f,%f %f,%f %f,%f %f,%f</coordinates></LinearRing></outerBoundaryIs>"
                        + "</Polygon></Placemark>", name, lng, lat, lng + side, lat, lng + side, lat + side, lng,
                lat + side, lng, lat);
    }

    private static UpdatePlotPinRequest pin(String label, double lng, double lat, String area, Province province) {
        return new UpdatePlotPinRequest(label, lat, lng, new BigDecimal(area), null, province);
    }

    private String register(String seller, String label, PlotGeometry geometry) {
        return registrar.register(seller, label, geometry, PlotSource.KML_IMPORT, null, Province.DAK_LAK)
                .registryEntryId();
    }

    private Map<String, Object> row(String id) {
        return jdbcTemplate.queryForMap("SELECT geometry_hash, declared_province, geo_verification_status, deleted_at "
                + "FROM plot_registry_entry WHERE registry_entry_id = ?", id);
    }

    // every column but the binary geometry, which geometry_hash stands for
    private Map<String, Object> fullRow(String id) {
        return jdbcTemplate.queryForMap("SELECT geometry_type, geometry_hash, area_hectares, source, accuracy_meters, "
                + "declared_province, geo_verification_status, geo_risk_level, imported_at, deleted_at "
                + "FROM plot_registry_entry WHERE registry_entry_id = ?", id);
    }

    private int openReviews(String id) {
        return jdbcTemplate.queryForObject("SELECT COUNT(*) FROM plot_review WHERE registry_entry_id = ? "
                + "AND status IN ('OPEN', 'NEEDS_EVIDENCE')", Integer.class, id);
    }

    // ---------- registerPlot never updates (D111) ----------

    @Test
    void pinWithAHouseholdTheSellerHas_isRefused_andAnotherSellerMayUseTheLabel() {
        String mine = register(SELLER, "Ho A", square(108.00, 12.60, 0.01));
        Map<String, Object> before = row(mine);

        assertThatThrownBy(() -> registrar.register(SELLER, "Ho A", PlotFixtures.point(), PlotSource.MANUAL_PIN, null,
                Province.LAM_DONG)).isInstanceOf(PlotLabelExistsException.class);

        assertThat(row(mine)).isEqualTo(before);
        assertThat(register(OTHER_SELLER, "Ho A", square(109.00, 12.60, 0.01))).isNotEqualTo(mine);
    }

    @Test
    void kmlWithAHouseholdTheSellerHas_rejectsThatPlacemark_andRegistersTheOthers() {
        register(SELLER, "Ho A", square(108.00, 12.60, 0.01));

        var result = importKml.execute(SELLER, kml(squarePlacemark("Ho A", 108.02, 12.60, 0.01),
                squarePlacemark("Ho B", 108.04, 12.60, 0.01)), Province.DAK_LAK);

        assertThat(result.created()).extracting(p -> p.householdLabel()).containsExactly("Ho B");
        assertThat(result.updated()).isEmpty();
        assertThat(result.rejected()).singleElement().satisfies(r -> {
            assertThat(r.placemark()).isEqualTo("Ho A");
            assertThat(r.reason()).isEqualTo("PLOT_LABEL_EXISTS");
        });
        assertThat(listMyPlots.execute(SELLER, PageQuery.of(0, 20)).totalElements()).isEqualTo(2);
    }

    // ---------- updatePlot (D111/D113) ----------

    @Test
    void newShape_rerunsTheChecks_geoRiskPendingAndOverlapReviewed() {
        String theirs = register(OTHER_SELLER, "Ho B", square(108.00, 12.60, 0.01));
        String mine = register(SELLER, "Ho A", square(108.10, 12.60, 0.01));
        jdbcTemplate.update("UPDATE plot_registry_entry SET geo_verification_status = 'CHECKED', "
                + "geo_risk_level = 'LOW_RISK' WHERE registry_entry_id = ?", mine);
        assertThat(openReviews(mine)).isZero();

        // moved onto half of the other seller's plot
        PlotRegistryItem edited = updatePlot.withKml(SELLER, mine,
                kml(squarePlacemark("Ho A", 108.005, 12.60, 0.01)), Province.DAK_LAK);

        assertThat(edited.geoVerificationStatus()).isEqualTo(GeoVerificationStatus.PENDING);
        assertThat(edited.geoRiskLevel()).isNull();
        assertThat(row(mine)).containsEntry("geo_verification_status", "PENDING");
        assertThat(reviews.findOpenFor(new RegistryEntryId(mine))).hasValueSatisfying(review -> {
            assertThat(review.getReasons()).containsExactly(PlotReviewReason.OVERLAP);
            assertThat(review.getOverlaps()).singleElement()
                    .satisfies(o -> assertThat(o.otherRegistryEntryId().value()).isEqualTo(theirs));
        });
        assertThat(edited.review()).isNotNull();
    }

    @Test
    void polygonToPin_isAllowed_andTheLabelMayBeLeftOut() {
        String mine = register(SELLER, "Ho A", square(108.10, 12.60, 0.01));

        PlotRegistryItem edited = updatePlot.withPin(SELLER, mine, pin(null, 108.12, 12.61, "1.5", Province.DAK_LAK));

        assertThat(edited.geometryType().name()).isEqualTo("POINT");
        assertThat(edited.source()).isEqualTo(PlotSource.MANUAL_PIN);
        assertThat(edited.areaHectares()).isEqualByComparingTo("1.5");
    }

    @Test
    void provinceOnly_keepsGeoRisk_andNothingChanged_writesNothing() {
        String mine = register(SELLER, "Ho A", square(108.10, 12.60, 0.01));
        jdbcTemplate.update("UPDATE plot_registry_entry SET geo_verification_status = 'CHECKED', "
                + "geo_risk_level = 'LOW_RISK' WHERE registry_entry_id = ?", mine);
        byte[] sameShape = kml(squarePlacemark("Ho A", 108.10, 12.60, 0.01));

        PlotRegistryItem provinceOnly = updatePlot.withKml(SELLER, mine, sameShape, Province.LAM_DONG);

        assertThat(provinceOnly.declaredProvince()).isEqualTo(Province.LAM_DONG);
        assertThat(provinceOnly.geoVerificationStatus()).isEqualTo(GeoVerificationStatus.CHECKED);
        Map<String, Object> after = fullRow(mine);

        PlotRegistryItem unchanged = updatePlot.withKml(SELLER, mine, sameShape, Province.LAM_DONG);

        assertThat(unchanged.declaredProvince()).isEqualTo(Province.LAM_DONG);
        assertThat(fullRow(mine)).isEqualTo(after);
    }

    @Test
    void editUnderAnOpenReview_is409_andChangesNothing() {
        String mine = register(SELLER, "Ho A", square(108.10, 12.60, 0.01));
        raiser.raise(new RegistryEntryId(mine), PlotReviewFindings.forestRisk());
        Map<String, Object> before = row(mine);

        assertThatThrownBy(() -> updatePlot.withKml(SELLER, mine, kml(squarePlacemark("Ho A", 108.2, 12.6, 0.01)),
                Province.DAK_LAK)).isInstanceOf(PlotUnderReviewException.class);
        assertThatThrownBy(() -> updatePlot.withPin(SELLER, mine, pin("Ho A", 108.12, 12.61, "1", Province.GIA_LAI)))
                .isInstanceOf(PlotUnderReviewException.class);

        assertThat(row(mine)).isEqualTo(before);
    }

    @Test
    void anotherSellersPlot_orAnUnknownId_is404() {
        String theirs = register(OTHER_SELLER, "Ho A", square(108.00, 12.60, 0.01));
        Map<String, Object> before = row(theirs);

        assertThatThrownBy(() -> updatePlot.withPin(SELLER, theirs, pin(null, 108.12, 12.61, "1", Province.DAK_LAK)))
                .isInstanceOf(PlotNotFoundException.class);
        assertThatThrownBy(() -> updatePlot.withPin(SELLER, UUID.randomUUID().toString(),
                pin(null, 108.12, 12.61, "1", Province.DAK_LAK))).isInstanceOf(PlotNotFoundException.class);
        assertThatThrownBy(() -> deletePlot.execute(SELLER, theirs)).isInstanceOf(PlotNotFoundException.class);

        assertThat(row(theirs)).isEqualTo(before);
    }

    @Test
    void kmlWithTwoPlacemarks_orAnotherHouseholdsName_is400() {
        String mine = register(SELLER, "Ho A", square(108.10, 12.60, 0.01));
        Map<String, Object> before = row(mine);

        assertThatThrownBy(() -> updatePlot.withKml(SELLER, mine, kml(squarePlacemark("Ho A", 108.2, 12.6, 0.01),
                squarePlacemark("Ho A", 108.3, 12.6, 0.01)), Province.DAK_LAK))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("exactly one placemark");
        assertThatThrownBy(() -> updatePlot.withKml(SELLER, mine, kml(squarePlacemark("Ho B", 108.2, 12.6, 0.01)),
                Province.DAK_LAK)).isInstanceOf(IllegalArgumentException.class).hasMessageContaining("Ho A");
        assertThatThrownBy(() -> updatePlot.withPin(SELLER, mine, pin("Ho B", 108.12, 12.61, "1", Province.DAK_LAK)))
                .isInstanceOf(IllegalArgumentException.class);

        assertThat(row(mine)).isEqualTo(before);
    }

    // ---------- deletePlot (D113) ----------

    @Test
    void deletedPlot_leavesMyPlots_isNotCompared_andAnswers404Afterwards() {
        String mine = register(SELLER, "Ho A", square(108.00, 12.60, 0.01));
        register(SELLER, "Ho B", square(108.20, 12.60, 0.01));

        deletePlot.execute(SELLER, mine);

        assertThat(row(mine).get("deleted_at")).isNotNull();
        assertThat(listMyPlots.execute(SELLER, PageQuery.of(0, 20)).content())
                .extracting(PlotRegistryItem::householdLabel).containsExactly("Ho B");
        assertThat(listMyPlots.execute(SELLER, PageQuery.of(0, 20)).totalElements()).isEqualTo(1);
        // the next holder of that land registers it without an overlap review against the deleted plot
        String next = register(OTHER_SELLER, "Ho Z", square(108.00, 12.60, 0.01));
        assertThat(openReviews(next)).isZero();

        assertThatThrownBy(() -> deletePlot.execute(SELLER, mine)).isInstanceOf(PlotNotFoundException.class);
        assertThatThrownBy(() -> updatePlot.withPin(SELLER, mine, pin(null, 108.12, 12.61, "1", Province.DAK_LAK)))
                .isInstanceOf(PlotNotFoundException.class);
    }

    @Test
    void deleteUnderAnOpenReview_is409_andThePlotStays() {
        String mine = register(SELLER, "Ho A", square(108.10, 12.60, 0.01));
        raiser.raise(new RegistryEntryId(mine), PlotReviewFindings.forestRisk());

        assertThatThrownBy(() -> deletePlot.execute(SELLER, mine)).isInstanceOf(PlotUnderReviewException.class);

        assertThat(row(mine).get("deleted_at")).isNull();
    }
}
