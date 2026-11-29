package com.agricontract.product.application.usecase;

import com.agricontract.product.infrastructure.persistence.repository.ProvinceBoundaryRepositoryImpl;
import com.agricontract.product.application.dto.AddPlotRequest;
import com.agricontract.product.application.dto.PlotImportResult;
import com.agricontract.product.application.dto.PlotRegistryItem;
import com.agricontract.product.application.dto.PlotResponse;
import com.agricontract.product.application.dto.UpdatePlotPinRequest;
import com.agricontract.product.application.port.TransactionRunner;
import com.agricontract.product.application.port.UserContactPort;
import com.agricontract.product.common.exception.IdempotencyKeyReusedException;
import com.agricontract.product.common.exception.NoPlacemarkImportedException;
import com.agricontract.product.common.exception.PlotLabelExistsException;
import com.agricontract.product.common.exception.PlotNotFoundException;
import com.agricontract.product.common.exception.PlotUnderReviewException;
import com.agricontract.product.domain.model.PlotRegistryEntry;
import com.agricontract.product.domain.model.PlotReview;
import com.agricontract.product.domain.model.vo.ForestBaselineAssessment;
import com.agricontract.product.domain.model.vo.GeoRiskCheck;
import com.agricontract.product.domain.model.vo.GeoVerificationStatus;
import com.agricontract.product.domain.model.vo.PlotGeometry;
import com.agricontract.product.domain.model.vo.PlotReviewDecisionType;
import com.agricontract.product.domain.model.vo.PlotReviewFindings;
import com.agricontract.product.domain.model.vo.PlotReviewReason;
import com.agricontract.product.domain.model.vo.PlotReviewStatus;
import com.agricontract.product.domain.model.vo.PlotShape;
import com.agricontract.product.domain.model.vo.PlotSource;
import com.agricontract.product.domain.model.vo.Province;
import com.agricontract.product.domain.model.vo.RegistryEntryId;
import com.agricontract.product.domain.repository.PageQuery;
import com.agricontract.product.domain.repository.PlotRegistryRepository;
import com.agricontract.product.domain.repository.PlotReviewRepository;
import com.agricontract.product.domain.repository.PlotReviewRepository.PlotOnShape;
import com.agricontract.product.domain.service.PlotGeometries;
import com.agricontract.product.infrastructure.config.ClockConfig;
import com.agricontract.product.infrastructure.config.JacksonJsonCodec;
import com.agricontract.product.infrastructure.config.PlotReviewConfig;
import com.agricontract.product.infrastructure.persistence.SpringTransactionRunner;
import com.agricontract.product.infrastructure.persistence.mapper.PlotRegistryMapperImpl;
import com.agricontract.product.infrastructure.persistence.repository.PlotRegistryRepositoryImpl;
import com.agricontract.product.infrastructure.persistence.repository.PlotReviewRepositoryImpl;
import com.agricontract.product.infrastructure.persistence.repository.PlotWriteKeyRepositoryImpl;
import com.agricontract.product.testsupport.PlotFixtures;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.jackson.JacksonAutoConfiguration;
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
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Registering, editing and deleting a plot on real MySQL (design §2.3c, D111/D113): registering never updates, an
 * edit reruns the checks of a new plot, an open review blocks edit and delete, a deleted plot leaves "My plots" and
 * the overlap comparison and frees its label, a repeated request gets its first answer, and a review decision stays
 * with the shape it was made on.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({PlotRegistryRepositoryImpl.class, ProvinceBoundaryRepositoryImpl.class, PlotReviewRepositoryImpl.class,
        PlotWriteKeyRepositoryImpl.class,
        PlotRegistryMapperImpl.class, ClockConfig.class, PlotReviewConfig.class, SpringTransactionRunner.class,
        JacksonAutoConfiguration.class, JacksonJsonCodec.class, PlotWriteKeys.class, PlotRegistrar.class,
        PlotReviewRaiser.class, AddPlotManuallyUseCaseImpl.class, ImportPlotsFromKmlUseCaseImpl.class,
        UpdatePlotUseCaseImpl.class, DeletePlotUseCaseImpl.class, ListMyPlotsUseCaseImpl.class})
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
    @Autowired private AddPlotManuallyUseCase addPin;
    @Autowired private ImportPlotsFromKmlUseCase importKml;
    @Autowired private UpdatePlotUseCase updatePlot;
    @Autowired private DeletePlotUseCase deletePlot;
    @Autowired private ListMyPlotsUseCase listMyPlots;
    @Autowired private PlotRegistryRepository plots;
    @Autowired private PlotReviewRepository reviews;
    @Autowired private TransactionRunner transactionRunner;
    @Autowired private JdbcTemplate jdbcTemplate;

    @BeforeEach
    void setUp() {
        PlotFixtures.deletePlotsAndListings(jdbcTemplate);
        jdbcTemplate.update("DELETE FROM province_boundary");
    }

    // DAK_LAK covers 107.9..108.3 x 12.5..12.9; nothing else is loaded
    private void dakLakBoundary() {
        jdbcTemplate.update("INSERT INTO province_boundary (dataset_version, province, geom) VALUES "
                + "('free-gis-data-34-2025-07', 'DAK_LAK', ST_GeomFromText(?, 4326, 'axis-order=long-lat'))",
                String.format(Locale.ROOT, "POLYGON((%f %f, %f %f, %f %f, %f %f, %f %f))", 107.9, 12.5, 108.3, 12.5,
                        108.3, 12.9, 107.9, 12.9, 107.9, 12.5));
    }

    private Map<String, Object> provinceState(String id) {
        return jdbcTemplate.queryForMap("SELECT province_mismatch_flag, (SELECT COUNT(*) FROM plot_province_check c "
                + "WHERE c.registry_entry_id = p.registry_entry_id) AS checks FROM plot_registry_entry p "
                + "WHERE registry_entry_id = ?", id);
    }

    private static String key() {
        return UUID.randomUUID().toString();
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

    private static AddPlotRequest newPin(String label, double lng, double lat, String area) {
        return new AddPlotRequest(label, lat, lng, new BigDecimal(area), null, Province.DAK_LAK);
    }

    // a committed registration followed by its overlap check, as registerPlot does
    private String register(String seller, String label, PlotGeometry geometry) {
        PlotRegistryEntry entry = transactionRunner.inTransaction(() -> registrar.create(seller, label, geometry,
                PlotSource.KML_IMPORT, null, Province.DAK_LAK));
        registrar.checkOverlaps(entry);
        return entry.getRegistryEntryId().value();
    }

    private PlotRegistryEntry load(String id) {
        return plots.findAllById(List.of(new RegistryEntryId(id))).get(0);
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

    private int plotsOf(String seller) {
        return jdbcTemplate.queryForObject("SELECT COUNT(*) FROM plot_registry_entry WHERE seller_id = ?",
                Integer.class, seller);
    }

    private int writeKeys() {
        return jdbcTemplate.queryForObject("SELECT COUNT(*) FROM plot_write_key", Integer.class);
    }

    private void raiseForestRisk(String id) {
        raiser.raise(new RegistryEntryId(id), load(id).shape(), PlotReviewFindings.forestRisk());
    }

    // committed, with its overlap check not run yet
    private PlotRegistryEntry registerUnchecked(String seller, String label, PlotGeometry geometry) {
        return transactionRunner.inTransaction(() -> registrar.create(seller, label, geometry,
                PlotSource.KML_IMPORT, null, Province.DAK_LAK));
    }

    private void decide(String id, PlotReviewDecisionType decision) {
        PlotReview review = reviews.findOpenFor(new RegistryEntryId(id)).orElseThrow();
        review.decide(decision, "checked on site", "operator-1", Instant.now());
        reviews.save(review);
    }

    private PlotRegistryItem myPlot(String id) {
        return listMyPlots.execute(SELLER, PageQuery.of(0, 20)).content().stream()
                .filter(p -> p.registryEntryId().equals(id)).findFirst().orElseThrow();
    }

    // ---------- registerPlot never updates (D111) ----------

    @Test
    void pinWithAHouseholdTheSellerHas_isRefused_andAnotherSellerMayUseTheLabel() {
        String mine = register(SELLER, "Ho A", square(108.00, 12.60, 0.01));
        Map<String, Object> before = row(mine);

        assertThatThrownBy(() -> addPin.execute(SELLER, key(), newPin("Ho A", 108.2, 12.6, "1")))
                .isInstanceOf(PlotLabelExistsException.class);

        assertThat(row(mine)).isEqualTo(before);
        assertThat(register(OTHER_SELLER, "Ho A", square(109.00, 12.60, 0.01))).isNotEqualTo(mine);
    }

    @Test
    void kmlWithAHouseholdTheSellerHas_rejectsThatPlacemark_andRegistersTheOthers() {
        register(SELLER, "Ho A", square(108.00, 12.60, 0.01));

        PlotImportResult result = importKml.execute(SELLER, key(), kml(squarePlacemark("Ho A", 108.02, 12.60, 0.01),
                squarePlacemark("Ho B", 108.04, 12.60, 0.01)), Province.DAK_LAK);

        assertThat(result.created()).extracting(PlotResponse::householdLabel).containsExactly("Ho B");
        assertThat(result.rejected()).singleElement().satisfies(r -> {
            assertThat(r.placemark()).isEqualTo("Ho A");
            assertThat(r.reason()).isEqualTo("PLOT_LABEL_EXISTS");
        });
        assertThat(listMyPlots.execute(SELLER, PageQuery.of(0, 20)).totalElements()).isEqualTo(2);
    }

    @Test
    void kmlWithNoPlacemarkRegistered_storesNothing_andLeavesTheKeyFree() {
        register(SELLER, "Ho A", square(108.00, 12.60, 0.01));
        String key = key();

        assertThatThrownBy(() -> importKml.execute(SELLER, key, kml(squarePlacemark("Ho A", 108.02, 12.60, 0.01)),
                Province.DAK_LAK)).isInstanceOf(NoPlacemarkImportedException.class);

        assertThat(writeKeys()).isZero();
        assertThat(importKml.execute(SELLER, key, kml(squarePlacemark("Ho B", 108.04, 12.60, 0.01)),
                Province.DAK_LAK).created()).hasSize(1);
    }

    // ---------- Idempotency-Key (D113) ----------

    @Test
    void repeatedPin_getsTheFirstAnswer_neverPlotLabelExists() {
        String key = key();
        PlotResponse first = addPin.execute(SELLER, key, newPin("Ho A", 108.1, 12.6, "1.5"));

        PlotResponse again = addPin.execute(SELLER, key, newPin("Ho A", 108.1, 12.6, "1.50"));

        assertThat(again).isEqualTo(first);
        assertThat(plotsOf(SELLER)).isEqualTo(1);
        assertThat(jdbcTemplate.queryForObject("SELECT response_status FROM plot_write_key", Integer.class))
                .isEqualTo(201);
    }

    @Test
    void repeatedKml_getsTheFirstAnswer_andRegistersNothingAgain() {
        String key = key();
        byte[] file = kml(squarePlacemark("Ho A", 108.00, 12.60, 0.01), squarePlacemark("Ho B", 108.04, 12.60, 0.01));
        PlotImportResult first = importKml.execute(SELLER, key, file, Province.DAK_LAK);

        PlotImportResult again = importKml.execute(SELLER, key, file, Province.DAK_LAK);

        assertThat(again).isEqualTo(first);
        assertThat(plotsOf(SELLER)).isEqualTo(2);
    }

    @Test
    void sameKeyForAnotherBodyOperationOrPlot_is409_andChangesNothing() {
        String key = key();
        PlotResponse first = addPin.execute(SELLER, key, newPin("Ho A", 108.1, 12.6, "1.5"));
        String other = register(SELLER, "Ho B", square(108.3, 12.6, 0.01));
        Map<String, Object> before = fullRow(first.registryEntryId());

        assertThatThrownBy(() -> addPin.execute(SELLER, key, newPin("Ho C", 108.1, 12.6, "1.5")))
                .isInstanceOf(IdempotencyKeyReusedException.class);
        assertThatThrownBy(() -> importKml.execute(SELLER, key, kml(squarePlacemark("Ho C", 108.5, 12.6, 0.01)),
                Province.DAK_LAK)).isInstanceOf(IdempotencyKeyReusedException.class);
        assertThatThrownBy(() -> updatePlot.withPin(SELLER, first.registryEntryId(), key,
                pin(null, 108.1, 12.6, "2", Province.DAK_LAK))).isInstanceOf(IdempotencyKeyReusedException.class);
        assertThatThrownBy(() -> updatePlot.withPin(SELLER, other, key, pin(null, 108.1, 12.6, "2", Province.DAK_LAK)))
                .isInstanceOf(IdempotencyKeyReusedException.class);

        assertThat(fullRow(first.registryEntryId())).isEqualTo(before);
        assertThat(plotsOf(SELLER)).isEqualTo(2);
        // the key space is the seller's own: another seller may use the same key
        assertThat(addPin.execute(OTHER_SELLER, key, newPin("Ho C", 109.1, 12.6, "1.5"))).isNotNull();
    }

    @Test
    void refusedRequest_leavesTheKeyFree() {
        register(SELLER, "Ho A", square(108.00, 12.60, 0.01));
        String key = key();

        assertThatThrownBy(() -> addPin.execute(SELLER, key, newPin("Ho A", 108.2, 12.6, "1")))
                .isInstanceOf(PlotLabelExistsException.class);

        assertThat(addPin.execute(SELLER, key, newPin("Ho B", 108.2, 12.6, "1")).householdLabel()).isEqualTo("Ho B");
    }

    @Test
    void repeatedUpdate_getsTheFirstAnswer_evenAfterThePlotChangedAgain() {
        String mine = register(SELLER, "Ho A", square(108.10, 12.60, 0.01));
        String key = key();
        PlotRegistryItem first = updatePlot.withPin(SELLER, mine, key, pin(null, 108.12, 12.61, "1.5",
                Province.DAK_LAK));
        updatePlot.withPin(SELLER, mine, key(), pin(null, 108.13, 12.61, "2", Province.GIA_LAI));

        PlotRegistryItem again = updatePlot.withPin(SELLER, mine, key, pin(null, 108.12, 12.61, "1.5",
                Province.DAK_LAK));

        assertThat(again).isEqualTo(first);
        assertThat(load(mine).getDeclaredProvince()).isEqualTo(Province.GIA_LAI);
        assertThat(jdbcTemplate.queryForObject("SELECT response_status FROM plot_write_key WHERE idempotency_key = ?",
                Integer.class, key)).isEqualTo(200);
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
        PlotRegistryItem edited = updatePlot.withKml(SELLER, mine, key(),
                kml(squarePlacemark("Ho A", 108.005, 12.60, 0.01)), Province.DAK_LAK);

        assertThat(edited.geoVerificationStatus()).isEqualTo(GeoVerificationStatus.PENDING);
        assertThat(edited.geoRiskLevel()).isNull();
        assertThat(row(mine)).containsEntry("geo_verification_status", "PENDING");
        assertThat(reviews.findOpenFor(new RegistryEntryId(mine))).hasValueSatisfying(review -> {
            assertThat(review.getReasons()).containsExactly(PlotReviewReason.OVERLAP);
            assertThat(review.getOverlaps()).singleElement()
                    .satisfies(o -> assertThat(o.otherRegistryEntryId().value()).isEqualTo(theirs));
            // opened on the new shape
            assertThat(review.isOn(load(mine).shape())).isTrue();
        });
        // the overlap check runs after the commit, so the answer stored with the key does not carry it
        assertThat(myPlot(mine).review()).isNotNull();
    }

    @Test
    void polygonToPin_isAllowed_andTheLabelMayBeLeftOut() {
        String mine = register(SELLER, "Ho A", square(108.10, 12.60, 0.01));

        PlotRegistryItem edited = updatePlot.withPin(SELLER, mine, key(),
                pin(null, 108.12, 12.61, "1.5", Province.DAK_LAK));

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

        PlotRegistryItem provinceOnly = updatePlot.withKml(SELLER, mine, key(), sameShape, Province.LAM_DONG);

        assertThat(provinceOnly.declaredProvince()).isEqualTo(Province.LAM_DONG);
        assertThat(provinceOnly.geoVerificationStatus()).isEqualTo(GeoVerificationStatus.CHECKED);
        Map<String, Object> after = fullRow(mine);

        PlotRegistryItem unchanged = updatePlot.withKml(SELLER, mine, key(), sameShape, Province.LAM_DONG);

        assertThat(unchanged.declaredProvince()).isEqualTo(Province.LAM_DONG);
        assertThat(fullRow(mine)).isEqualTo(after);
    }

    @Test
    void editUnderAnOpenReview_is409_andChangesNothing() {
        String mine = register(SELLER, "Ho A", square(108.10, 12.60, 0.01));
        raiseForestRisk(mine);
        Map<String, Object> before = row(mine);

        assertThatThrownBy(() -> updatePlot.withKml(SELLER, mine, key(),
                kml(squarePlacemark("Ho A", 108.2, 12.6, 0.01)), Province.DAK_LAK))
                .isInstanceOf(PlotUnderReviewException.class);
        assertThatThrownBy(() -> updatePlot.withPin(SELLER, mine, key(),
                pin("Ho A", 108.12, 12.61, "1", Province.GIA_LAI))).isInstanceOf(PlotUnderReviewException.class);

        assertThat(row(mine)).isEqualTo(before);
        assertThat(writeKeys()).isZero();
    }

    @Test
    void anotherSellersPlot_orAnUnknownId_is404() {
        String theirs = register(OTHER_SELLER, "Ho A", square(108.00, 12.60, 0.01));
        Map<String, Object> before = row(theirs);

        assertThatThrownBy(() -> updatePlot.withPin(SELLER, theirs, key(),
                pin(null, 108.12, 12.61, "1", Province.DAK_LAK))).isInstanceOf(PlotNotFoundException.class);
        assertThatThrownBy(() -> updatePlot.withPin(SELLER, UUID.randomUUID().toString(), key(),
                pin(null, 108.12, 12.61, "1", Province.DAK_LAK))).isInstanceOf(PlotNotFoundException.class);
        assertThatThrownBy(() -> deletePlot.execute(SELLER, theirs)).isInstanceOf(PlotNotFoundException.class);

        assertThat(row(theirs)).isEqualTo(before);
    }

    @Test
    void kmlWithTwoPlacemarks_orAnotherHouseholdsName_is400() {
        String mine = register(SELLER, "Ho A", square(108.10, 12.60, 0.01));
        Map<String, Object> before = row(mine);

        assertThatThrownBy(() -> updatePlot.withKml(SELLER, mine, key(),
                kml(squarePlacemark("Ho A", 108.2, 12.6, 0.01), squarePlacemark("Ho A", 108.3, 12.6, 0.01)),
                Province.DAK_LAK)).isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("exactly one placemark");
        assertThatThrownBy(() -> updatePlot.withKml(SELLER, mine, key(),
                kml(squarePlacemark("Ho B", 108.2, 12.6, 0.01)), Province.DAK_LAK))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("Ho A");
        assertThatThrownBy(() -> updatePlot.withPin(SELLER, mine, key(),
                pin("Ho B", 108.12, 12.61, "1", Province.DAK_LAK))).isInstanceOf(IllegalArgumentException.class);

        assertThat(row(mine)).isEqualTo(before);
    }

    // a forest result computed for the circle before an area-only edit belongs to another shape (D113)
    @Test
    void lateGeoResult_forThePinBeforeAnAreaOnlyEdit_isDiscarded() {
        String mine = addPin.execute(SELLER, key(), newPin("Ho A", 108.1, 12.6, "1.5")).registryEntryId();
        PlotRegistryEntry checkedBefore = load(mine);

        updatePlot.withPin(SELLER, mine, key(), pin(null, 108.1, 12.6, "2.5", Province.DAK_LAK));
        // same coordinates, so the same hash: only the area tells the shapes apart
        assertThat(load(mine).getGeometry().geometryHash()).isEqualTo(checkedBefore.getGeometry().geometryHash());

        GeoRiskCheck stale = checkedBefore.recordGeoCheck(new ForestBaselineAssessment("v1", List.of()),
                Instant.now());
        assertThat(plots.recordGeoCheck(stale)).isFalse();
        assertThat(row(mine)).containsEntry("geo_verification_status", "PENDING");

        GeoRiskCheck current = load(mine).recordGeoCheck(new ForestBaselineAssessment("v1", List.of()),
                Instant.now());
        assertThat(plots.recordGeoCheck(current)).isTrue();
    }

    // ---------- a review decision belongs to its shape (D113) ----------

    @Test
    void shapeEditAfterRiskConfirmed_hidesTheDecisionFromThePlot_butTheListingCopyKeepsIt() {
        String mine = register(SELLER, "Ho A", square(108.10, 12.60, 0.01));
        raiseForestRisk(mine);
        decide(mine, PlotReviewDecisionType.CONFIRM_RISK);
        PlotShape copied = load(mine).shape();
        assertThat(myPlot(mine).review().status()).isEqualTo(PlotReviewStatus.RISK_CONFIRMED);

        PlotRegistryItem edited = updatePlot.withKml(SELLER, mine, key(),
                kml(squarePlacemark("Ho A", 108.30, 12.60, 0.01)), Province.DAK_LAK);

        assertThat(edited.review()).isNull();
        assertThat(myPlot(mine).review()).isNull();
        // a listing that copied the old shape still shows the decision on that shape
        PlotOnShape listingCopy = new PlotOnShape(new RegistryEntryId(mine), copied);
        assertThat(reviews.findLatestOn(List.of(listingCopy)).get(listingCopy).getStatus())
                .isEqualTo(PlotReviewStatus.RISK_CONFIRMED);
    }

    @Test
    void provinceOnlyEdit_keepsTheDecision() {
        String mine = register(SELLER, "Ho A", square(108.10, 12.60, 0.01));
        raiseForestRisk(mine);
        decide(mine, PlotReviewDecisionType.ACCEPT);

        PlotRegistryItem edited = updatePlot.withKml(SELLER, mine, key(),
                kml(squarePlacemark("Ho A", 108.10, 12.60, 0.01)), Province.LAM_DONG);

        assertThat(edited.review().status()).isEqualTo(PlotReviewStatus.ACCEPTED);
        assertThat(myPlot(mine).review().status()).isEqualTo(PlotReviewStatus.ACCEPTED);
    }

    @Test
    void pinAreaOnlyEdit_isANewShape_forTheDecisionToo() {
        String mine = addPin.execute(SELLER, key(), newPin("Ho A", 108.1, 12.6, "1.5")).registryEntryId();
        raiseForestRisk(mine);
        decide(mine, PlotReviewDecisionType.CONFIRM_RISK);

        PlotRegistryItem edited = updatePlot.withPin(SELLER, mine, key(), pin(null, 108.1, 12.6, "2.5",
                Province.DAK_LAK));

        assertThat(edited.review()).isNull();
        assertThat(jdbcTemplate.queryForObject("SELECT area_hectares FROM plot_review WHERE registry_entry_id = ?",
                BigDecimal.class, mine)).isEqualByComparingTo("1.5");
    }

    @Test
    void polygonReview_storesNoArea() {
        String mine = register(SELLER, "Ho A", square(108.10, 12.60, 0.01));

        raiseForestRisk(mine);

        assertThat(jdbcTemplate.queryForMap("SELECT geometry_hash, area_hectares FROM plot_review "
                + "WHERE registry_entry_id = ?", mine))
                .containsEntry("geometry_hash", load(mine).getGeometry().geometryHash())
                .containsEntry("area_hectares", null);
    }

    // ---------- a finding belongs to the shape it was computed on (D113) ----------

    @Test
    void lateOverlapCheck_ofAShapeThePlotNoLongerHas_opensNoReview() {
        register(OTHER_SELLER, "Ho N", square(108.00, 12.60, 0.01));
        // on the neighbour; its overlap check has not locked the row yet
        PlotRegistryEntry atA = registerUnchecked(SELLER, "Ho A", square(108.00, 12.60, 0.01));
        String mine = atA.getRegistryEntryId().value();
        // the seller moves it clear of the neighbour first
        updatePlot.withKml(SELLER, mine, key(), kml(squarePlacemark("Ho A", 108.30, 12.60, 0.01)), Province.DAK_LAK);

        registrar.checkOverlaps(atA);

        assertThat(openReviews(mine)).isZero();
        assertThat(updatePlot.withKml(SELLER, mine, key(), kml(squarePlacemark("Ho A", 108.40, 12.60, 0.01)),
                Province.DAK_LAK).review()).isNull();
    }

    @Test
    void lateFinding_ofAnEarlierShape_doesNotExtendTheReviewOfTheNewOne() {
        register(OTHER_SELLER, "Ho N", square(108.00, 12.60, 0.01));
        PlotRegistryEntry atA = registerUnchecked(SELLER, "Ho A", square(108.20, 12.60, 0.01));
        String mine = atA.getRegistryEntryId().value();
        // moved onto half of the neighbour: an overlap review opens on the new shape
        updatePlot.withKml(SELLER, mine, key(), kml(squarePlacemark("Ho A", 108.005, 12.60, 0.01)),
                Province.DAK_LAK);

        raiser.raise(new RegistryEntryId(mine), atA.shape(), PlotReviewFindings.forestRisk());

        assertThat(reviews.findOpenFor(new RegistryEntryId(mine))).hasValueSatisfying(review ->
                assertThat(review.getReasons()).containsExactly(PlotReviewReason.OVERLAP));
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
        assertThatThrownBy(() -> updatePlot.withPin(SELLER, mine, key(),
                pin(null, 108.12, 12.61, "1", Province.DAK_LAK))).isInstanceOf(PlotNotFoundException.class);
    }

    @Test
    void deletedPlot_freesItsLabel_evenTwice() {
        String first = register(SELLER, "Ho A", square(108.00, 12.60, 0.01));
        deletePlot.execute(SELLER, first);
        String second = register(SELLER, "Ho A", square(108.00, 12.60, 0.01));
        deletePlot.execute(SELLER, second);

        String third = addPin.execute(SELLER, key(), newPin("Ho A", 108.1, 12.6, "1")).registryEntryId();

        assertThat(List.of(first, second, third)).doesNotHaveDuplicates();
        assertThat(plotsOf(SELLER)).isEqualTo(3);
        assertThat(listMyPlots.execute(SELLER, PageQuery.of(0, 20)).content())
                .extracting(PlotRegistryItem::registryEntryId).containsExactly(third);
        // the label is still unique among live plots
        assertThatThrownBy(() -> addPin.execute(SELLER, key(), newPin("Ho A", 108.2, 12.6, "1")))
                .isInstanceOf(PlotLabelExistsException.class);
    }

    @Test
    void deleteUnderAnOpenReview_is409_andThePlotStays() {
        String mine = register(SELLER, "Ho A", square(108.10, 12.60, 0.01));
        raiseForestRisk(mine);

        assertThatThrownBy(() -> deletePlot.execute(SELLER, mine)).isInstanceOf(PlotUnderReviewException.class);

        assertThat(row(mine).get("deleted_at")).isNull();
    }

    @Test
    void aFindingForADeletedPlot_opensNoReview() {
        String mine = register(SELLER, "Ho A", square(108.10, 12.60, 0.01));
        deletePlot.execute(SELLER, mine);

        raiseForestRisk(mine);

        assertThat(openReviews(mine)).isZero();
    }

    // ---------- province cross-check on updatePlot (#141, D107) ----------

    @Test
    void provinceOnlyEdit_runsTheProvinceCheck_andAMismatchOpensItsReview() {
        dakLakBoundary();
        String mine = addPin.execute(SELLER, key(), newPin("Ho A", 108.1, 12.6, "1.5")).registryEntryId();
        assertThat(provinceState(mine)).containsEntry("province_mismatch_flag", false).containsEntry("checks", 1L);
        jdbcTemplate.update("UPDATE plot_registry_entry SET geo_verification_status = 'CHECKED', "
                + "geo_risk_level = 'LOW_RISK' WHERE registry_entry_id = ?", mine);

        updatePlot.withPin(SELLER, mine, key(), pin(null, 108.1, 12.6, "1.5", Province.LAM_DONG));

        assertThat(provinceState(mine)).containsEntry("province_mismatch_flag", true).containsEntry("checks", 2L);
        assertThat(myPlot(mine).provinceMismatch()).isTrue();
        // only the province check ran: geo-risk stays and no overlap finding is added
        assertThat(row(mine)).containsEntry("geo_verification_status", "CHECKED");
        assertThat(reviews.findOpenFor(new RegistryEntryId(mine))).hasValueSatisfying(review ->
                assertThat(review.getReasons()).containsExactly(PlotReviewReason.PROVINCE_MISMATCH));
    }

    @Test
    void newShapeIntoTheDeclaredProvince_clearsTheMismatch() {
        dakLakBoundary();
        PlotRegistryEntry outside = registerUnchecked(SELLER, "Ho A", square(108.50, 12.60, 0.01));
        String mine = outside.getRegistryEntryId().value();
        jdbcTemplate.update("UPDATE plot_registry_entry SET province_mismatch_flag = TRUE WHERE registry_entry_id = ?",
                mine);

        PlotRegistryItem edited = updatePlot.withKml(SELLER, mine, key(),
                kml(squarePlacemark("Ho A", 108.10, 12.60, 0.01)), Province.DAK_LAK);

        assertThat(edited.provinceMismatch()).isFalse();
        assertThat(provinceState(mine)).containsEntry("province_mismatch_flag", false).containsEntry("checks", 1L);
        assertThat(openReviews(mine)).isZero();
    }

    // the result, its audit row and the review commit together on the version that was compared (#733 review)
    @Test
    void provinceResultOfAnEarlierShape_isDropped_withNoReview() {
        dakLakBoundary();
        PlotRegistryEntry atA = registerUnchecked(SELLER, "Ho A", square(108.10, 12.60, 0.01));
        String mine = atA.getRegistryEntryId().value();
        // declared LAM_DONG first, then the seller fixes the province before the check of A runs
        jdbcTemplate.update("UPDATE plot_registry_entry SET declared_province = 'LAM_DONG' WHERE registry_entry_id = ?",
                mine);
        PlotRegistryEntry declaredLamDong = load(mine);
        updatePlot.withKml(SELLER, mine, key(), kml(squarePlacemark("Ho A", 108.10, 12.60, 0.01)), Province.DAK_LAK);
        assertThat(provinceState(mine)).containsEntry("checks", 1L);

        registrar.checkProvince(declaredLamDong);

        assertThat(provinceState(mine)).containsEntry("province_mismatch_flag", false).containsEntry("checks", 1L);
        assertThat(openReviews(mine)).isZero();
    }

    @Test
    void deletedPlot_getsNoProvinceResult() {
        dakLakBoundary();
        PlotRegistryEntry entry = registerUnchecked(SELLER, "Ho A", square(108.50, 12.60, 0.01));
        deletePlot.execute(SELLER, entry.getRegistryEntryId().value());

        registrar.checkProvince(entry);

        assertThat(provinceState(entry.getRegistryEntryId().value()))
                .containsEntry("province_mismatch_flag", false).containsEntry("checks", 0L);
    }
}
