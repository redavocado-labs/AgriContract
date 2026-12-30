package com.agricontract.product.application.usecase;

import com.agricontract.product.common.exception.PlotNotFoundException;
import com.agricontract.product.application.dto.PlotFileAccepted;
import com.agricontract.product.application.dto.PlotFileScan;
import com.agricontract.product.application.dto.PlotFileUpload;
import com.agricontract.product.application.port.PlotFileStore;
import com.agricontract.product.common.exception.FieldPhotoRejectedException;
import com.agricontract.product.common.exception.PlotFileInvalidException;
import com.agricontract.product.common.exception.PlotReevaluationNotAllowedException;
import com.agricontract.product.domain.model.PlotRegistryEntry;
import com.agricontract.product.domain.model.vo.ForestBaselineAssessment;
import com.agricontract.product.domain.model.vo.ForestClass;
import com.agricontract.product.domain.model.vo.ForestOverlap;
import com.agricontract.product.domain.model.vo.GeoRiskLevel;
import com.agricontract.product.domain.model.vo.PlotGeometry;
import com.agricontract.product.domain.model.vo.PlotSource;
import com.agricontract.product.domain.model.vo.Province;
import com.agricontract.product.domain.model.vo.RegistryEntryId;
import com.agricontract.product.domain.repository.PlotRegistryRepository;
import com.agricontract.product.domain.service.PlotGeometries;
import com.agricontract.product.infrastructure.file.MetadataExtractorPhotoExifReader;
import com.agricontract.product.infrastructure.persistence.SpringTransactionRunner;
import com.agricontract.product.infrastructure.persistence.mapper.PlotRegistryMapperImpl;
import com.agricontract.product.infrastructure.persistence.repository.FieldPhotoAttemptRepositoryImpl;
import com.agricontract.product.infrastructure.persistence.repository.PlotFileRepositoryImpl;
import com.agricontract.product.infrastructure.persistence.repository.PlotRegistryRepositoryImpl;
import com.agricontract.product.infrastructure.persistence.repository.PlotReviewRepositoryImpl;
import com.agricontract.product.infrastructure.persistence.repository.ProcessedFileEventRepositoryImpl;
import com.agricontract.product.infrastructure.persistence.repository.ProductImageRepositoryImpl;
import com.agricontract.product.testsupport.PlotFixtures;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.*;

/**
 * UC11 on real MySQL with real JPEG fixtures (D104, issue #724): the EXIF checks in order, the 10 m tolerance, the
 * POINT radius, the 409 for a plot without forest risk, every attempt recorded, and file.ready marking the plot
 * without removing its risk label. "Now" is 2026-11-29 10:00 Vietnam time; the fixtures were taken on the 27th.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({PlotRegistryRepositoryImpl.class, PlotRegistryMapperImpl.class, PlotFileRepositoryImpl.class,
        FieldPhotoAttemptRepositoryImpl.class, ProcessedFileEventRepositoryImpl.class, PlotReviewRepositoryImpl.class,
        SpringTransactionRunner.class, PlotReviewRaiser.class, PlotFileScans.class,
        MetadataExtractorPhotoExifReader.class,
        SubmitFieldPhotoUseCaseImpl.class, RecordPlotFileScanUseCaseImpl.class, ProductImageRepositoryImpl.class, FieldPhotoIntegrationTest.FixedClock.class})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Testcontainers(disabledWithoutDocker = true)
class FieldPhotoIntegrationTest {

    private static final String SELLER = "seller-1";
    private static final String POLYGON_PLOT = "11111111-1111-4111-8111-111111111111";
    private static final String POINT_PLOT = "22222222-2222-4222-8222-222222222222";
    private static final String LOW_RISK_PLOT = "33333333-3333-4333-8333-333333333333";
    private static final Instant NOW = Instant.parse("2026-11-29T03:00:00Z");

    @Container
    @ServiceConnection
    static MySQLContainer<?> mysql = new MySQLContainer<>("mysql:8.0");

    @TestConfiguration
    static class FixedClock {
        @Bean
        Clock clock() {
            return Clock.fixed(NOW, ZoneOffset.UTC);
        }
    }

    @MockBean private PlotFileStore fileStore;
    @Autowired private SubmitFieldPhotoUseCase submit;
    @Autowired private RecordPlotFileScanUseCase recordScan;
    @Autowired private PlotRegistryRepository plots;
    @Autowired private JdbcTemplate jdbcTemplate;

    private void plot(String id, PlotGeometry geometry, PlotSource source, ForestClass forest) {
        PlotRegistryEntry entry = plots.create(PlotRegistryEntry.register(new RegistryEntryId(id), SELLER, "Ho " + id,
                geometry, source, null, Province.DAK_LAK, NOW.minusSeconds(3600)));
        plots.recordGeoCheck(entry.recordGeoCheck(new ForestBaselineAssessment("demo", forest == null ? List.of()
                : List.of(new ForestOverlap("area-1", forest))), NOW.minusSeconds(1800)));
    }

    private static byte[] photo(String name) throws IOException {
        try (InputStream in = FieldPhotoIntegrationTest.class.getResourceAsStream("/field-photos/" + name)) {
            return in.readAllBytes();
        }
    }

    private PlotFileAccepted send(String plotId, String photo, String key) throws IOException {
        byte[] bytes = photo(photo);
        return submit.execute(new PlotFileUpload(plotId, SELLER, key, "image/jpeg", bytes.length,
                new ByteArrayInputStream(bytes)));
    }

    private List<String> outcomes() {
        return jdbcTemplate.queryForList("SELECT outcome FROM plot_field_photo_attempt ORDER BY attempt_id",
                String.class);
    }

    @BeforeEach
    void setUp() {
        jdbcTemplate.update("DELETE FROM plot_field_photo_attempt");
        jdbcTemplate.update("DELETE FROM processed_file_events");
        jdbcTemplate.update("DELETE FROM plot_file");
        PlotFixtures.deletePlotsAndListings(jdbcTemplate);
        // ~130 m square 108.1000..108.1012 E, 12.7000..12.7012 N, labelled HIGH_RISK
        plot(POLYGON_PLOT, PlotGeometries.polygon(List.of(new double[]{108.1000, 12.7000},
                new double[]{108.1012, 12.7000}, new double[]{108.1012, 12.7012}, new double[]{108.1000, 12.7012},
                new double[]{108.1000, 12.7000}), List.of()), PlotSource.KML_IMPORT, ForestClass.NATURAL_FOREST);
        // 1.5 ha pin: radius 69.1 m + 10 m, labelled INCONCLUSIVE
        plot(POINT_PLOT, PlotGeometries.point(108.05, 12.66, new BigDecimal("1.5")), PlotSource.MANUAL_PIN,
                ForestClass.AMBIGUOUS);
        plot(LOW_RISK_PLOT, PlotGeometries.point(108.06, 12.67, new BigDecimal("1.5")), PlotSource.MANUAL_PIN, null);
        when(fileStore.store(any(), any(), any(), anyLong(), any()))
                .thenAnswer(inv -> new PlotFileStore.StoredFile(UUID.randomUUID().toString(), "PROCESSING"));
    }

    @Test
    void photoInsideThePolygon_isStored_andRecorded() throws IOException {
        PlotFileAccepted accepted = send(POLYGON_PLOT, "inside-polygon.jpg", "k1");

        assertThat(accepted.status()).isEqualTo("PROCESSING");
        verify(fileStore).store(eq(SELLER), eq("k1"), eq("image/jpeg"), anyLong(), any());
        assertThat(outcomes()).containsExactly("ACCEPTED");
        assertThat(jdbcTemplate.queryForObject("SELECT CONCAT(latitude, ',', longitude) FROM plot_field_photo_attempt",
                String.class)).isEqualTo("12.700600,108.100600");
    }

    @Test
    void photo8MetresOutsideThePolygon_isWithinTheGpsTolerance() throws IOException {
        send(POLYGON_PLOT, "8m-outside-polygon.jpg", "k1");

        assertThat(outcomes()).containsExactly("ACCEPTED");
    }

    @Test
    void refusedPhotos_are422InTheirOrder_recordedAndNeverStored() {
        assertRefused(POLYGON_PLOT, "50m-outside-polygon.jpg", "PHOTO_OUTSIDE_PLOT");
        assertRefused(POLYGON_PLOT, "no-gps.jpg", "PHOTO_GPS_MISSING");
        assertRefused(POLYGON_PLOT, "8-days-old.jpg", "PHOTO_TOO_OLD");
        assertRefused(POLYGON_PLOT, "no-date.jpg", "PHOTO_TOO_OLD");

        assertThat(outcomes()).containsExactly("PHOTO_OUTSIDE_PLOT", "PHOTO_GPS_MISSING", "PHOTO_TOO_OLD",
                "PHOTO_TOO_OLD");
        verifyNoInteractions(fileStore);
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM plot_file", Integer.class)).isZero();
    }

    @Test
    void pointPlot_acceptsWithinTheDeclaredAreasRadiusPlus10m() throws IOException {
        send(POINT_PLOT, "60m-from-point.jpg", "k1");
        assertRefused(POINT_PLOT, "90m-from-point.jpg", "PHOTO_OUTSIDE_PLOT");

        assertThat(outcomes()).containsExactly("ACCEPTED", "PHOTO_OUTSIDE_PLOT");
    }

    // D113: a plot its seller deleted takes no photo, before anything is read or stored
    @Test
    void deletedPlot_is404_withNothingRecordedOrStored() {
        jdbcTemplate.update("UPDATE plot_registry_entry SET deleted_at = UTC_TIMESTAMP(6) WHERE registry_entry_id = ?",
                POLYGON_PLOT);

        assertThatThrownBy(() -> send(POLYGON_PLOT, "inside-polygon.jpg", "k1"))
                .isInstanceOf(PlotNotFoundException.class);

        verifyNoInteractions(fileStore);
        assertThat(outcomes()).isEmpty();
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM plot_file", Integer.class)).isZero();
    }

    @Test
    void lowRiskPlot_is409_withNothingRecorded() {
        assertThatThrownBy(() -> send(LOW_RISK_PLOT, "inside-polygon.jpg", "k1"))
                .isInstanceOf(PlotReevaluationNotAllowedException.class);
        assertThat(outcomes()).isEmpty();
    }

    @Test
    void onlyJpeg() {
        assertThatThrownBy(() -> submit.execute(new PlotFileUpload(POLYGON_PLOT, SELLER, "k1", "image/png", 3,
                new ByteArrayInputStream(new byte[3])))).isInstanceOf(PlotFileInvalidException.class);
    }

    // a PNG whose EXIF would pass every check, sent as image/jpeg: the bytes decide, nothing is read or stored
    @Test
    void notAJpeg_sentAsImageJpeg_is400_beforeItsMetadataIsRead() throws IOException {
        byte[] png = photo("inside-polygon-png.png");

        assertThatThrownBy(() -> submit.execute(new PlotFileUpload(POLYGON_PLOT, SELLER, "k1", "image/jpeg",
                png.length, new ByteArrayInputStream(png))))
                .isInstanceOf(PlotFileInvalidException.class).hasMessageContaining("not a JPEG");

        verifyNoInteractions(fileStore);
        assertThat(outcomes()).isEmpty();
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM plot_file", Integer.class)).isZero();
    }

    // ---------- the scan finishes before product-service records the photo (#754's ordering fix) ----------

    private PlotRegistryEntry polygonPlot() {
        return plots.findAllById(List.of(new RegistryEntryId(POLYGON_PLOT))).get(0);
    }

    @Test
    void readyScanBeforeThePhotoIsRecorded_marksThePlotWhenItIs() throws IOException {
        String fileId = UUID.randomUUID().toString();
        recordScan.execute(new PlotFileScan(UUID.randomUUID(), "file.ready", fileId, true, null));
        when(fileStore.store(any(), any(), any(), anyLong(), any()))
                .thenReturn(new PlotFileStore.StoredFile(fileId, "PROCESSING"));

        PlotFileAccepted accepted = send(POLYGON_PLOT, "inside-polygon.jpg", "k1");

        assertThat(accepted.status()).isEqualTo("READY");
        assertThat(polygonPlot().getFieldPhotoVerifiedAt()).isEqualTo(NOW);
        assertThat(polygonPlot().getGeoRiskLevel()).isEqualTo(GeoRiskLevel.HIGH_RISK);
    }

    @Test
    void retryAnsweredReady_marksThePlot_withoutAnEvent() throws IOException {
        when(fileStore.store(any(), any(), any(), anyLong(), any()))
                .thenReturn(new PlotFileStore.StoredFile(UUID.randomUUID().toString(), "READY"));

        PlotFileAccepted accepted = send(POLYGON_PLOT, "inside-polygon.jpg", "k1");

        assertThat(accepted.status()).isEqualTo("READY");
        assertThat(polygonPlot().getFieldPhotoVerifiedAt()).isEqualTo(NOW);
    }

    @Test
    void failedScanBeforeThePhotoIsRecorded_leavesThePlotUnverified() throws IOException {
        String fileId = UUID.randomUUID().toString();
        recordScan.execute(new PlotFileScan(UUID.randomUUID(), "file.failed", fileId, false, "VIRUS_DETECTED"));
        when(fileStore.store(any(), any(), any(), anyLong(), any()))
                .thenReturn(new PlotFileStore.StoredFile(fileId, "PROCESSING"));

        PlotFileAccepted accepted = send(POLYGON_PLOT, "inside-polygon.jpg", "k1");

        assertThat(accepted.status()).isEqualTo("FAILED");
        assertThat(polygonPlot().getFieldPhotoVerifiedAt()).isNull();
        assertThat(jdbcTemplate.queryForObject("SELECT failure_reason FROM plot_file WHERE file_id = ?", String.class,
                fileId)).isEqualTo("VIRUS_DETECTED");
    }

    @Test
    void sameKeyTwice_isOneStoredPhoto() throws IOException {
        PlotFileAccepted first = send(POLYGON_PLOT, "inside-polygon.jpg", "k1");
        PlotFileAccepted again = send(POLYGON_PLOT, "inside-polygon.jpg", "k1");

        assertThat(again.fileId()).isEqualTo(first.fileId());
        verify(fileStore, times(1)).store(any(), any(), any(), anyLong(), any());
    }

    @Test
    void readyPhoto_marksThePlot_andKeepsItsRiskLabel() throws IOException {
        PlotFileAccepted accepted = send(POLYGON_PLOT, "inside-polygon.jpg", "k1");

        recordScan.execute(new PlotFileScan(UUID.randomUUID(), "file.ready", accepted.fileId(), true, null));

        PlotRegistryEntry plot = plots.findAllById(List.of(new RegistryEntryId(POLYGON_PLOT))).get(0);
        assertThat(plot.getFieldPhotoVerifiedAt()).isEqualTo(NOW);
        assertThat(plot.getGeoRiskLevel()).isEqualTo(GeoRiskLevel.HIGH_RISK);
    }

    // ---------- D113: a shape change drops the photo, which was checked against the old shape ----------

    // another ~130 m square 1 km east of the first
    private void reshapePolygonPlot() {
        PlotRegistryEntry plot = polygonPlot();
        plot.edit(PlotGeometries.polygon(List.of(new double[]{108.1100, 12.7000}, new double[]{108.1112, 12.7000},
                new double[]{108.1112, 12.7012}, new double[]{108.1100, 12.7012}, new double[]{108.1100, 12.7000}),
                List.of()), PlotSource.KML_IMPORT, null, Province.DAK_LAK, NOW);
        plots.update(plot);
    }

    @Test
    void verifiedPhoto_thenNewShape_isNoLongerVerified() throws IOException {
        PlotFileAccepted accepted = send(POLYGON_PLOT, "inside-polygon.jpg", "k1");
        recordScan.execute(new PlotFileScan(UUID.randomUUID(), "file.ready", accepted.fileId(), true, null));

        reshapePolygonPlot();

        assertThat(polygonPlot().getFieldPhotoVerifiedAt()).isNull();
    }

    @Test
    void acceptedPhoto_thenNewShape_thenFileReady_staysUnverified() throws IOException {
        PlotFileAccepted accepted = send(POLYGON_PLOT, "inside-polygon.jpg", "k1");
        reshapePolygonPlot();

        recordScan.execute(new PlotFileScan(UUID.randomUUID(), "file.ready", accepted.fileId(), true, null));

        assertThat(polygonPlot().getFieldPhotoVerifiedAt()).isNull();
        assertThat(jdbcTemplate.queryForObject("SELECT status FROM plot_file WHERE file_id = ?", String.class,
                accepted.fileId())).isEqualTo("READY");
    }

    @Test
    void verifiedPhoto_thenProvinceOnlyEdit_staysVerified() throws IOException {
        PlotFileAccepted accepted = send(POLYGON_PLOT, "inside-polygon.jpg", "k1");
        recordScan.execute(new PlotFileScan(UUID.randomUUID(), "file.ready", accepted.fileId(), true, null));
        PlotRegistryEntry plot = polygonPlot();

        plot.edit(plot.getGeometry(), plot.getSource(), null, Province.LAM_DONG, NOW);
        plots.update(plot);

        assertThat(polygonPlot().getFieldPhotoVerifiedAt()).isEqualTo(NOW);
    }

    private void assertRefused(String plotId, String photo, String code) {
        assertThatThrownBy(() -> send(plotId, photo, UUID.randomUUID().toString()))
                .isInstanceOfSatisfying(FieldPhotoRejectedException.class,
                        e -> assertThat(e.getCode()).isEqualTo(code));
    }
}
