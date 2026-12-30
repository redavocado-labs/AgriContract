package com.agricontract.product.application.usecase;

import com.agricontract.product.application.dto.MyPlotDetail;
import com.agricontract.product.application.dto.PlotFileContent;
import com.agricontract.product.application.dto.PlotFileRow;
import com.agricontract.product.application.dto.PlotFileScan;
import com.agricontract.product.application.dto.PlotFileUpload;
import com.agricontract.product.application.dto.PlotImportPreview;
import com.agricontract.product.application.dto.PlotRegistryItem;
import com.agricontract.product.application.port.PlotFileStore;
import com.agricontract.product.common.exception.NotPlotOwnerException;
import com.agricontract.product.common.exception.PlotFileNotFoundException;
import com.agricontract.product.common.exception.PlotFileNotReadyException;
import com.agricontract.product.common.exception.PlotNotFoundException;
import com.agricontract.product.common.exception.PlotReviewNotFoundException;
import com.agricontract.product.domain.model.Listing;
import com.agricontract.product.domain.model.PlotRegistryEntry;
import com.agricontract.product.domain.model.vo.GeoRiskLevel;
import com.agricontract.product.domain.model.vo.GeoVerificationStatus;
import com.agricontract.product.domain.model.vo.ListingId;
import com.agricontract.product.domain.model.vo.ListingStatus;
import com.agricontract.product.domain.model.vo.PlotFileKind;
import com.agricontract.product.domain.model.vo.PlotReviewFindings;
import com.agricontract.product.domain.model.vo.PlotReviewReason;
import com.agricontract.product.domain.model.vo.PlotReviewStatus;
import com.agricontract.product.domain.model.vo.PlotShape;
import com.agricontract.product.domain.model.vo.PlotSource;
import com.agricontract.product.domain.model.vo.Province;
import com.agricontract.product.domain.model.vo.RegistryEntryId;
import com.agricontract.product.domain.repository.ListingRepository;
import com.agricontract.product.domain.repository.PageQuery;
import com.agricontract.product.domain.repository.PlotFilter;
import com.agricontract.product.domain.repository.PlotRegistryRepository;
import com.agricontract.product.domain.repository.PlotReviewRepository;
import com.agricontract.product.infrastructure.config.ClockConfig;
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
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * The plot reads of #901 on real MySQL: getMyPlot, listMyPlotFiles, downloadMyPlotFile, downloadPlotReviewFile,
 * PlotReviewDetail.files, previewPlotImport and the listMyPlots / listPlotReviews filters. file-service is the
 * PlotFileStore mock; the listings using a plot come from the ListingRepository mock (its query has its own test).
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({PlotRegistryRepositoryImpl.class, PlotRegistryMapperImpl.class, PlotFileRepositoryImpl.class,
        ProcessedFileEventRepositoryImpl.class, PlotReviewRepositoryImpl.class, SpringTransactionRunner.class,
        FieldPhotoAttemptRepositoryImpl.class, ClockConfig.class, PlotReviewRaiser.class, PlotFileScans.class,
        UploadCadastralExtractUseCaseImpl.class, RecordPlotFileScanUseCaseImpl.class, ProductImageRepositoryImpl.class, ListMyPlotsUseCaseImpl.class,
        SellerPlots.class, GetMyPlotUseCaseImpl.class, ListMyPlotFilesUseCaseImpl.class,
        DownloadMyPlotFileUseCaseImpl.class, DownloadPlotReviewFileUseCaseImpl.class,
        PreviewPlotImportUseCaseImpl.class, ListPlotReviewsUseCaseImpl.class, GetPlotReviewUseCaseImpl.class,
        PlotReviewViews.class})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Testcontainers(disabledWithoutDocker = true)
class PlotReadIntegrationTest {

    private static final String SELLER = "seller-1";
    private static final String OTHER_SELLER = "seller-2";
    private static final String PLOT = "11111111-1111-4111-8111-111111111111";
    private static final String PLOT_2 = "22222222-2222-4222-8222-222222222222";
    private static final String OTHERS_PLOT = "33333333-3333-4333-8333-333333333333";
    private static final byte[] PDF = "%PDF-1.4 test".getBytes(StandardCharsets.UTF_8);

    @Container
    @ServiceConnection
    static MySQLContainer<?> mysql = new MySQLContainer<>("mysql:8.0");

    @MockBean private PlotFileStore fileStore;
    @MockBean private ListingRepository listingRepository;
    @Autowired private UploadCadastralExtractUseCase upload;
    @Autowired private RecordPlotFileScanUseCase recordScan;
    @Autowired private ListMyPlotsUseCase listMyPlots;
    @Autowired private GetMyPlotUseCase getMyPlot;
    @Autowired private ListMyPlotFilesUseCase listFiles;
    @Autowired private DownloadMyPlotFileUseCase downloadMine;
    @Autowired private DownloadPlotReviewFileUseCase downloadForReview;
    @Autowired private PreviewPlotImportUseCase preview;
    @Autowired private ListPlotReviewsUseCase listReviews;
    @Autowired private GetPlotReviewUseCase getReview;
    @Autowired private PlotRegistryRepository plots;
    @Autowired private PlotReviewRepository reviews;
    @Autowired private PlotReviewRaiser raiser;
    @Autowired private JdbcTemplate jdbcTemplate;

    @BeforeEach
    void setUp() {
        jdbcTemplate.update("DELETE FROM processed_file_events");
        jdbcTemplate.update("DELETE FROM plot_file");
        PlotFixtures.deletePlotsAndListings(jdbcTemplate);
        register(PLOT, SELLER, "Ho A");
        register(PLOT_2, SELLER, "Ho_B");
        register(OTHERS_PLOT, OTHER_SELLER, "Ho C");
    }

    private void register(String id, String seller, String label) {
        plots.create(PlotRegistryEntry.register(new RegistryEntryId(id), seller, label, PlotFixtures.point(),
                PlotSource.MANUAL_PIN, null, Province.DAK_LAK, Instant.now()));
    }

    private String uploadFile(String plotId, String seller) {
        String fileId = UUID.randomUUID().toString();
        String key = UUID.randomUUID().toString();
        when(fileStore.store(eq(seller), eq(key), any(), anyLong(), any()))
                .thenReturn(new PlotFileStore.StoredFile(fileId, "PROCESSING"));
        upload.execute(new PlotFileUpload(plotId, seller, key, "application/pdf", PDF.length,
                new ByteArrayInputStream(PDF)));
        return fileId;
    }

    private void scanned(String fileId, boolean ready) {
        recordScan.execute(new PlotFileScan(UUID.randomUUID(), ready ? "file.ready" : "file.failed", fileId, ready,
                ready ? null : "VIRUS_DETECTED"));
    }

    private void opens(String fileId) {
        when(fileStore.open(fileId)).thenReturn(new PlotFileStore.FileContent("application/pdf", PDF.length,
                new ByteArrayInputStream(PDF)));
    }

    @Test
    void getMyPlot_itemGeometryAndListings() {
        Listing listing = mock(Listing.class);
        when(listing.getListingId()).thenReturn(new ListingId("listing-1"));
        when(listing.getProductName()).thenReturn("Ca phe Robusta");
        when(listing.getStatus()).thenReturn(ListingStatus.AVAILABLE);
        when(listingRepository.findUsingPlot(new RegistryEntryId(PLOT))).thenReturn(List.of(listing));

        MyPlotDetail detail = getMyPlot.execute(SELLER, PLOT);

        assertThat(detail.item().registryEntryId()).isEqualTo(PLOT);
        assertThat(detail.item().householdLabel()).isEqualTo("Ho A");
        assertThat(detail.geoJson()).containsEntry("type", "Point");
        assertThat(detail.listings()).containsExactly(
                new MyPlotDetail.PlotListing("listing-1", "Ca phe Robusta", ListingStatus.AVAILABLE));
    }

    // #901 Q6: PENDING waits without a geoCheck; once the check times out the plot is UNVERIFIED, dated, nothing to do
    @Test
    void getMyPlot_geoCheckAndNextAction() {
        MyPlotDetail pending = getMyPlot.execute(SELLER, PLOT);
        assertThat(pending.geoCheck()).isNull();
        assertThat(pending.nextAction()).isEqualTo(MyPlotDetail.NextAction.WAIT);

        Instant timedOutAt = Instant.now().plusSeconds(60).truncatedTo(java.time.temporal.ChronoUnit.MICROS);
        plots.markUnverifiedGeoCheckStartedBefore(timedOutAt, timedOutAt);

        MyPlotDetail unverified = getMyPlot.execute(SELLER, PLOT);
        assertThat(unverified.geoCheck()).isEqualTo(new MyPlotDetail.GeoCheck(null, timedOutAt,
                "Chưa kiểm tra được do lỗi tạm thời. Hệ thống sẽ thử lại."));
        assertThat(unverified.nextAction()).isEqualTo(MyPlotDetail.NextAction.NONE);

        jdbcTemplate.update("UPDATE plot_registry_entry SET geo_verification_status = 'CHECKED', "
                + "geo_risk_level = 'HIGH_RISK' WHERE registry_entry_id = ?", PLOT);
        assertThat(getMyPlot.execute(SELLER, PLOT).nextAction()).isEqualTo(MyPlotDetail.NextAction.UPLOAD_EXTRACT);
        scanned(uploadFile(PLOT, SELLER), true);
        assertThat(getMyPlot.execute(SELLER, PLOT).nextAction()).isEqualTo(MyPlotDetail.NextAction.NONE);
        jdbcTemplate.update("UPDATE plot_registry_entry SET province_mismatch_flag = TRUE WHERE registry_entry_id = ?", PLOT);
        assertThat(getMyPlot.execute(SELLER, PLOT).nextAction()).isEqualTo(MyPlotDetail.NextAction.FIX_PROVINCE);
    }

    @Test
    void anotherSellersPlot_is403_unknownOrDeleted_is404() {
        assertThatThrownBy(() -> getMyPlot.execute(SELLER, OTHERS_PLOT)).isInstanceOf(NotPlotOwnerException.class);
        assertThatThrownBy(() -> listFiles.execute(SELLER, OTHERS_PLOT)).isInstanceOf(NotPlotOwnerException.class);
        assertThatThrownBy(() -> getMyPlot.execute(SELLER, UUID.randomUUID().toString()))
                .isInstanceOf(PlotNotFoundException.class);

        jdbcTemplate.update("UPDATE plot_registry_entry SET deleted_at = NOW(6) WHERE registry_entry_id = ?", PLOT_2);
        assertThatThrownBy(() -> getMyPlot.execute(SELLER, PLOT_2)).isInstanceOf(PlotNotFoundException.class);
    }

    @Test
    void files_everyScanResult_newestFirst() throws Exception {
        String failed = uploadFile(PLOT, SELLER);
        scanned(failed, false);
        Thread.sleep(2);
        String ready = uploadFile(PLOT, SELLER);
        scanned(ready, true);
        Thread.sleep(2);
        String processing = uploadFile(PLOT, SELLER);

        List<PlotFileRow> rows = listFiles.execute(SELLER, PLOT);

        assertThat(rows).extracting(PlotFileRow::fileId).containsExactly(processing, ready, failed);
        assertThat(rows).extracting(PlotFileRow::status).containsExactly("PROCESSING", "READY", "FAILED");
        assertThat(rows).allSatisfy(row -> {
            assertThat(row.kind()).isEqualTo(PlotFileKind.CADASTRAL_EXTRACT);
            assertThat(row.contentType()).isEqualTo("application/pdf");
        });
        assertThat(listFiles.execute(SELLER, PLOT_2)).isEmpty();
    }

    @Test
    void download_onlyAReadyFileOfThePlot() throws Exception {
        String ready = uploadFile(PLOT, SELLER);
        scanned(ready, true);
        opens(ready);

        PlotFileContent content = downloadMine.execute(SELLER, PLOT, ready);
        assertThat(content.fileName()).isEqualTo("cadastral-extract-" + ready + ".pdf");
        assertThat(content.contentType()).isEqualTo("application/pdf");
        assertThat(content.body().readAllBytes()).isEqualTo(PDF);

        String processing = uploadFile(PLOT, SELLER);
        assertThatThrownBy(() -> downloadMine.execute(SELLER, PLOT, processing))
                .isInstanceOf(PlotFileNotReadyException.class).hasFieldOrPropertyWithValue("code", "FILE_NOT_READY");
        String failed = uploadFile(PLOT, SELLER);
        scanned(failed, false);
        assertThatThrownBy(() -> downloadMine.execute(SELLER, PLOT, failed))
                .isInstanceOf(PlotFileNotReadyException.class).hasFieldOrPropertyWithValue("code", "FILE_REJECTED");

        // the file exists, but under another plot of the same seller
        assertThatThrownBy(() -> downloadMine.execute(SELLER, PLOT_2, ready))
                .isInstanceOf(PlotFileNotFoundException.class);
        assertThatThrownBy(() -> downloadMine.execute(OTHER_SELLER, PLOT, ready))
                .isInstanceOf(NotPlotOwnerException.class);
        verify(fileStore, never()).open(processing);
    }

    @Test
    void reviewFiles_listedOnTheDetail_andOpenedForTheReviewedPlotOnly() {
        String ready = uploadFile(PLOT, SELLER);
        scanned(ready, true);
        opens(ready);
        String elsewhere = uploadFile(PLOT_2, SELLER);
        scanned(elsewhere, true);
        raiser.raise(new RegistryEntryId(PLOT), PlotShape.of(PlotFixtures.point()), PlotReviewFindings.forestRisk());
        String reviewId = reviews.findOpenFor(new RegistryEntryId(PLOT)).orElseThrow().getReviewId().value();

        assertThat(getReview.execute(reviewId).files()).extracting(PlotFileRow::fileId).containsExactly(ready);
        assertThat(downloadForReview.execute(reviewId, ready).fileName())
                .isEqualTo("cadastral-extract-" + ready + ".pdf");
        assertThatThrownBy(() -> downloadForReview.execute(reviewId, elsewhere))
                .isInstanceOf(PlotFileNotFoundException.class);
        assertThatThrownBy(() -> downloadForReview.execute(UUID.randomUUID().toString(), ready))
                .isInstanceOf(PlotReviewNotFoundException.class);
    }

    @Test
    void listMyPlots_filters() {
        jdbcTemplate.update("UPDATE plot_registry_entry SET geo_verification_status = 'CHECKED', "
                + "geo_risk_level = 'HIGH_RISK' WHERE registry_entry_id = ?", PLOT);
        PageQuery page = PageQuery.of(0, 20);

        assertThat(labels(new PlotFilter("ho_", null, null), page)).containsExactly("Ho_B");
        assertThat(labels(new PlotFilter("HO", null, null), page)).containsExactlyInAnyOrder("Ho A", "Ho_B");
        assertThat(labels(new PlotFilter("%", null, null), page)).isEmpty();
        assertThat(labels(new PlotFilter(null, GeoVerificationStatus.CHECKED, null), page)).containsExactly("Ho A");
        assertThat(labels(new PlotFilter(null, null, GeoRiskLevel.HIGH_RISK), page)).containsExactly("Ho A");
        assertThat(labels(new PlotFilter(null, GeoVerificationStatus.PENDING, GeoRiskLevel.HIGH_RISK), page))
                .isEmpty();
        assertThat(listMyPlots.execute(SELLER, new PlotFilter("ho", null, null), page).totalElements())
                .isEqualTo(2);
        // another seller's plot never shows, whatever the filter
        assertThat(labels(new PlotFilter("Ho C", null, null), page)).isEmpty();
    }

    // #901 Q7: the latest review of the plot's current shape (D113): an open one first, then the newest
    @Test
    void listMyPlots_reviewStatusFilter() {
        RegistryEntryId plot2 = new RegistryEntryId(PLOT_2);
        raiser.raise(new RegistryEntryId(PLOT), PlotShape.of(PlotFixtures.point()), PlotReviewFindings.forestRisk());
        raiser.raise(plot2, PlotShape.of(PlotFixtures.point()), PlotReviewFindings.forestRisk());
        jdbcTemplate.update("UPDATE plot_review SET status = 'ACCEPTED', opened_at = ? WHERE registry_entry_id = ?",
                java.sql.Timestamp.valueOf("2026-01-01 00:00:00"), PLOT_2);
        PageQuery page = PageQuery.of(0, 20);

        assertThat(labels(reviewStatus(PlotReviewStatus.OPEN), page)).containsExactly("Ho A");
        assertThat(labels(reviewStatus(PlotReviewStatus.ACCEPTED), page)).containsExactly("Ho_B");
        assertThat(listMyPlots.execute(SELLER, reviewStatus(PlotReviewStatus.ACCEPTED), page).totalElements())
                .isEqualTo(1);
        // plots without such a review are left out
        assertThat(labels(reviewStatus(PlotReviewStatus.RISK_CONFIRMED), page)).isEmpty();

        // a newer open review on Ho_B is now its latest
        raiser.raise(plot2, PlotShape.of(PlotFixtures.point()), PlotReviewFindings.provinceMismatch());
        assertThat(labels(reviewStatus(PlotReviewStatus.ACCEPTED), page)).isEmpty();
        assertThat(labels(reviewStatus(PlotReviewStatus.OPEN), page)).containsExactlyInAnyOrder("Ho A", "Ho_B");

        // a review of an earlier shape does not count (D113)
        jdbcTemplate.update("UPDATE plot_review SET geometry_hash = REPEAT('0', 64) WHERE registry_entry_id = ?",
                PLOT);
        assertThat(labels(reviewStatus(PlotReviewStatus.OPEN), page)).containsExactly("Ho_B");
        assertThat(listMyPlots.execute(SELLER, reviewStatus(PlotReviewStatus.OPEN), page).totalElements())
                .isEqualTo(1);
    }

    private static PlotFilter reviewStatus(PlotReviewStatus status) {
        return new PlotFilter(null, null, null, status);
    }

    // #901 Q8: household label or seller id contains q, case-insensitive, % and _ literal
    @Test
    void listPlotReviews_qFilter() {
        raiser.raise(new RegistryEntryId(PLOT), PlotShape.of(PlotFixtures.point()), PlotReviewFindings.forestRisk());
        raiser.raise(new RegistryEntryId(PLOT_2), PlotShape.of(PlotFixtures.point()), PlotReviewFindings.forestRisk());
        raiser.raise(new RegistryEntryId(OTHERS_PLOT), PlotShape.of(PlotFixtures.point()),
                PlotReviewFindings.forestRisk());
        Set<PlotReviewStatus> open = EnumSet.of(PlotReviewStatus.OPEN, PlotReviewStatus.NEEDS_EVIDENCE);
        PageQuery page = PageQuery.of(0, 20);

        assertThat(listReviews.execute(open, null, "ho_", page).content()).extracting(r -> r.registryEntryId())
                .containsExactly(PLOT_2);
        assertThat(listReviews.execute(open, null, "SELLER-2", page).content()).extracting(r -> r.registryEntryId())
                .containsExactly(OTHERS_PLOT);
        assertThat(listReviews.execute(open, null, "ho", page).totalElements()).isEqualTo(3);
        assertThat(listReviews.execute(open, null, "%", page).totalElements()).isZero();
        assertThat(listReviews.execute(open, PlotReviewReason.FOREST_RISK, "seller-1", page).totalElements())
                .isEqualTo(2);
    }

    @Test
    void listPlotReviews_reasonFilter() {
        raiser.raise(new RegistryEntryId(PLOT), PlotShape.of(PlotFixtures.point()), PlotReviewFindings.forestRisk());
        raiser.raise(new RegistryEntryId(PLOT_2), PlotShape.of(PlotFixtures.point()),
                PlotReviewFindings.provinceMismatch());
        Set<PlotReviewStatus> open = EnumSet.of(PlotReviewStatus.OPEN, PlotReviewStatus.NEEDS_EVIDENCE);

        var forest = listReviews.execute(open, PlotReviewReason.FOREST_RISK, null, PageQuery.of(0, 20));
        assertThat(forest.content()).extracting(r -> r.registryEntryId()).containsExactly(PLOT);
        assertThat(forest.totalElements()).isEqualTo(1);
        assertThat(listReviews.execute(open, null, null, PageQuery.of(0, 20)).totalElements()).isEqualTo(2);
    }

    @Test
    void preview_reportsEachPlacemark_andSavesNothing() {
        String kml = """
                <?xml version="1.0" encoding="UTF-8"?>
                <kml xmlns="http://www.opengis.net/kml/2.2"><Document><Folder>
                <Placemark><name>Ho Moi</name>
                  <ExtendedData><Data name="area_ha"><value>1.5</value></Data></ExtendedData>
                  <Point><coordinates>108.050123,12.666789,0</coordinates></Point></Placemark>
                <Placemark><name>Ho A</name>
                  <ExtendedData><Data name="area_ha"><value>2</value></Data></ExtendedData>
                  <Point><coordinates>108.06,12.67,0</coordinates></Point></Placemark>
                <Placemark><name>Ho Khong Dien Tich</name>
                  <Point><coordinates>108.07,12.68,0</coordinates></Point></Placemark>
                </Folder></Document></kml>""";
        long before = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM plot_registry_entry", Long.class);

        PlotImportPreview result = preview.execute(SELLER, kml.getBytes(StandardCharsets.UTF_8), Province.DAK_LAK);

        assertThat(result.plots()).hasSize(3);
        assertThat(result.plots().get(0).ok()).isTrue();
        assertThat(result.plots().get(0).reason()).isNull();
        assertThat(result.plots().get(0).geoJson()).containsEntry("type", "Point");
        assertThat(result.plots().get(0).areaHectares()).isEqualByComparingTo("1.5");
        assertThat(result.plots().get(1).ok()).isFalse();
        assertThat(result.plots().get(1).reason()).isEqualTo("PLOT_LABEL_EXISTS");
        assertThat(result.plots().get(1).geoJson()).isNull();
        assertThat(result.plots().get(2).ok()).isFalse();
        assertThat(result.plots().get(2).reason()).contains("area");
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM plot_registry_entry", Long.class))
                .isEqualTo(before);
        // another seller's label is no conflict
        assertThat(preview.execute(OTHER_SELLER, kml.getBytes(StandardCharsets.UTF_8), Province.DAK_LAK)
                .plots().get(1).ok()).isTrue();
    }

    private List<String> labels(PlotFilter filter, PageQuery page) {
        return listMyPlots.execute(SELLER, filter, page).content().stream().map(PlotRegistryItem::householdLabel)
                .toList();
    }
}
