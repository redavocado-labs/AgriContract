package com.agricontract.product.application.usecase;

import com.agricontract.product.domain.model.vo.PlotShape;
import com.agricontract.product.application.dto.PlotFileAccepted;
import com.agricontract.product.application.dto.PlotFileScan;
import com.agricontract.product.application.dto.PlotFileUpload;
import com.agricontract.product.application.dto.PlotRegistryItem;
import com.agricontract.product.application.port.PlotFileStore;
import com.agricontract.product.common.exception.FileServiceUnavailableException;
import com.agricontract.product.common.exception.NotPlotOwnerException;
import com.agricontract.product.common.exception.PlotFileInvalidException;
import com.agricontract.product.common.exception.PlotFileTooLargeException;
import com.agricontract.product.common.exception.PlotNotFoundException;
import com.agricontract.product.domain.model.PlotRegistryEntry;
import com.agricontract.product.domain.model.vo.CadastralExtractStatus;
import com.agricontract.product.domain.model.vo.PlotReviewDecisionType;
import com.agricontract.product.domain.model.vo.PlotReviewFindings;
import com.agricontract.product.domain.model.vo.PlotReviewStatus;
import com.agricontract.product.domain.model.vo.PlotSource;
import com.agricontract.product.domain.model.vo.Province;
import com.agricontract.product.domain.model.vo.RegistryEntryId;
import com.agricontract.product.domain.model.vo.VerificationLevel;
import com.agricontract.product.domain.repository.PageQuery;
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
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/**
 * UC10 on real MySQL (D104, issue #723): upload, file.ready / file.failed, the extract in force and the status shown,
 * the history kept, the Idempotency-Key and the reopened review. file-service itself is the PlotFileStore mock.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({PlotRegistryRepositoryImpl.class, PlotRegistryMapperImpl.class, PlotFileRepositoryImpl.class,
        ProcessedFileEventRepositoryImpl.class, PlotReviewRepositoryImpl.class, SpringTransactionRunner.class,
        FieldPhotoAttemptRepositoryImpl.class,
        ClockConfig.class, PlotReviewRaiser.class, PlotFileScans.class, UploadCadastralExtractUseCaseImpl.class,
        RecordPlotFileScanUseCaseImpl.class, ProductImageRepositoryImpl.class, ListMyPlotsUseCaseImpl.class})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Testcontainers(disabledWithoutDocker = true)
class PlotFileIntegrationTest {

    private static final String SELLER = "seller-1";
    private static final String PLOT = "11111111-1111-4111-8111-111111111111";

    @Container
    @ServiceConnection
    static MySQLContainer<?> mysql = new MySQLContainer<>("mysql:8.0");

    @MockBean private PlotFileStore fileStore;
    @Autowired private UploadCadastralExtractUseCase upload;
    @Autowired private RecordPlotFileScanUseCase recordScan;
    @Autowired private ListMyPlotsUseCase listMyPlots;
    @Autowired private PlotRegistryRepository plots;
    @Autowired private PlotReviewRepository reviews;
    @Autowired private PlotReviewRaiser raiser;
    @Autowired private JdbcTemplate jdbcTemplate;

    @BeforeEach
    void setUp() {
        jdbcTemplate.update("DELETE FROM processed_file_events");
        jdbcTemplate.update("DELETE FROM plot_file");
        PlotFixtures.deletePlotsAndListings(jdbcTemplate);
        plots.create(PlotRegistryEntry.register(new RegistryEntryId(PLOT), SELLER, "Ho A", PlotFixtures.point(),
                PlotSource.MANUAL_PIN, null, Province.DAK_LAK, Instant.now()));
    }

    private PlotFileAccepted send(String key, String fileId) {
        when(fileStore.store(eq(SELLER), eq(key), any(), anyLong(), any()))
                .thenReturn(new PlotFileStore.StoredFile(fileId, "PROCESSING"));
        return upload.execute(new PlotFileUpload(PLOT, SELLER, key, "application/pdf", 3,
                new ByteArrayInputStream(new byte[]{1, 2, 3})));
    }

    private void scanned(String fileId, boolean ready) {
        recordScan.execute(new PlotFileScan(UUID.randomUUID(), ready ? "file.ready" : "file.failed", fileId, ready,
                ready ? null : "VIRUS_DETECTED"));
    }

    private PlotRegistryItem plot() {
        return listMyPlots.execute(SELLER, PageQuery.of(0, 20)).content().get(0);
    }

    private String inForce() {
        return jdbcTemplate.queryForObject("SELECT cadastral_extract_file_id FROM plot_registry_entry "
                + "WHERE registry_entry_id = ?", String.class, PLOT);
    }

    @Test
    void readyExtract_makesThePlotCadastralBacked() {
        String file = UUID.randomUUID().toString();
        PlotFileAccepted accepted = send("k1", file);

        assertThat(accepted).isEqualTo(new PlotFileAccepted(PLOT, file, "PROCESSING"));
        assertThat(plot().cadastralExtractStatus()).isEqualTo(CadastralExtractStatus.PENDING_SCAN);
        assertThat(plot().verificationLevel()).isEqualTo(VerificationLevel.SELF_DECLARED);

        scanned(file, true);

        assertThat(plot().verificationLevel()).isEqualTo(VerificationLevel.CADASTRAL_BACKED);
        assertThat(plot().cadastralExtractStatus()).isEqualTo(CadastralExtractStatus.ACCEPTED);
        assertThat(inForce()).isEqualTo(file);
    }

    @Test
    void failedExtract_leavesTheLevel_andIsRejected() {
        String file = UUID.randomUUID().toString();
        send("k1", file);

        scanned(file, false);

        assertThat(plot().verificationLevel()).isEqualTo(VerificationLevel.SELF_DECLARED);
        assertThat(plot().cadastralExtractStatus()).isEqualTo(CadastralExtractStatus.REJECTED);
        assertThat(jdbcTemplate.queryForObject("SELECT failure_reason FROM plot_file WHERE file_id = ?", String.class,
                file)).isEqualTo("VIRUS_DETECTED");
    }

    @Test
    void reupload_keepsTheOldExtractInForce_untilTheNewOneIsReady_andKeepsEveryFile() throws Exception {
        String first = UUID.randomUUID().toString();
        String second = UUID.randomUUID().toString();
        String third = UUID.randomUUID().toString();
        send("k1", first);
        scanned(first, true);

        send("k2", second);
        assertThat(inForce()).isEqualTo(first);
        assertThat(plot().cadastralExtractStatus()).isEqualTo(CadastralExtractStatus.PENDING_SCAN);
        assertThat(plot().verificationLevel()).isEqualTo(VerificationLevel.CADASTRAL_BACKED);
        scanned(second, false);
        assertThat(inForce()).isEqualTo(first);
        assertThat(plot().cadastralExtractStatus()).isEqualTo(CadastralExtractStatus.REJECTED);

        Thread.sleep(2);
        send("k3", third);
        scanned(third, true);
        assertThat(inForce()).isEqualTo(third);
        assertThat(plot().cadastralExtractStatus()).isEqualTo(CadastralExtractStatus.ACCEPTED);
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM plot_file WHERE registry_entry_id = ?",
                Integer.class, PLOT)).isEqualTo(3);
    }

    @Test
    void sameKeyTwice_isOneFile_andOneStore() {
        String file = UUID.randomUUID().toString();
        send("k1", file);
        PlotFileAccepted again = upload.execute(new PlotFileUpload(PLOT, SELLER, "k1", "application/pdf", 3,
                new ByteArrayInputStream(new byte[]{1, 2, 3})));

        assertThat(again.fileId()).isEqualTo(file);
        verify(fileStore, times(1)).store(any(), any(), any(), anyLong(), any());
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM plot_file", Integer.class)).isEqualTo(1);
    }

    @Test
    void sameKeyForAnotherPlot_isRefused() {
        String other = "22222222-2222-4222-8222-222222222222";
        plots.create(PlotRegistryEntry.register(new RegistryEntryId(other), SELLER, "Ho B", PlotFixtures.point(),
                PlotSource.MANUAL_PIN, null, Province.DAK_LAK, Instant.now()));
        send("k1", UUID.randomUUID().toString());

        assertThatThrownBy(() -> upload.execute(new PlotFileUpload(other, SELLER, "k1", "image/png", 3,
                new ByteArrayInputStream(new byte[3])))).isInstanceOf(PlotFileInvalidException.class);
    }

    @Test
    void anotherSellersPlot_is403_andUnknownPlot_is404_beforeAnyStore() {
        assertThatThrownBy(() -> upload.execute(new PlotFileUpload(PLOT, "seller-2", "k1", "image/png", 3,
                new ByteArrayInputStream(new byte[3])))).isInstanceOf(NotPlotOwnerException.class);
        assertThatThrownBy(() -> upload.execute(new PlotFileUpload("33333333-3333-4333-8333-333333333333", SELLER,
                "k1", "image/png", 3, new ByteArrayInputStream(new byte[3]))))
                .isInstanceOf(PlotNotFoundException.class);
        verifyNoInteractions(fileStore);
    }

    // D113: a plot its seller deleted takes no file
    @Test
    void deletedPlot_is404_andNothingIsStored() {
        jdbcTemplate.update("UPDATE plot_registry_entry SET deleted_at = UTC_TIMESTAMP(6) WHERE registry_entry_id = ?",
                PLOT);

        assertThatThrownBy(() -> upload.execute(new PlotFileUpload(PLOT, SELLER, "k1", "application/pdf", 3,
                new ByteArrayInputStream(new byte[3])))).isInstanceOf(PlotNotFoundException.class);

        verifyNoInteractions(fileStore);
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM plot_file", Integer.class)).isZero();
        assertThat(jdbcTemplate.queryForObject("SELECT cadastral_extract_status FROM plot_registry_entry "
                + "WHERE registry_entry_id = ?", String.class, PLOT)).isNull();
    }

    @Test
    void tooLargeOrWrongType_isRefusedBeforeAnyStore() {
        assertThatThrownBy(() -> upload.execute(new PlotFileUpload(PLOT, SELLER, "k1", "application/pdf",
                10L * 1024 * 1024 + 1, new ByteArrayInputStream(new byte[0]))))
                .isInstanceOf(PlotFileTooLargeException.class);
        assertThatThrownBy(() -> upload.execute(new PlotFileUpload(PLOT, SELLER, "k1", "image/gif", 3,
                new ByteArrayInputStream(new byte[3])))).isInstanceOf(PlotFileInvalidException.class);
        assertThatThrownBy(() -> upload.execute(new PlotFileUpload(PLOT, SELLER, null, "image/png", 3,
                new ByteArrayInputStream(new byte[3])))).isInstanceOf(PlotFileInvalidException.class);
        verifyNoInteractions(fileStore);
    }

    @Test
    void fileServiceDown_recordsNothing() {
        when(fileStore.store(any(), any(), any(), anyLong(), any())).thenThrow(new FileServiceUnavailableException());

        assertThatThrownBy(() -> upload.execute(new PlotFileUpload(PLOT, SELLER, "k1", "image/png", 3,
                new ByteArrayInputStream(new byte[3])))).isInstanceOf(FileServiceUnavailableException.class);
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM plot_file", Integer.class)).isZero();
        assertThat(plot().cadastralExtractStatus()).isNull();
    }

    @Test
    void redeliveredScan_isAppliedOnce_andOtherServicesFilesChangeNothing() {
        String file = UUID.randomUUID().toString();
        send("k1", file);
        PlotFileScan ready = new PlotFileScan(UUID.randomUUID(), "file.ready", file, true, null);

        recordScan.execute(ready);
        recordScan.execute(ready);
        recordScan.execute(new PlotFileScan(UUID.randomUUID(), "file.ready", UUID.randomUUID().toString(), true,
                null));

        // the redelivery is not recorded twice; another service's file is recorded, but no plot file has it
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM processed_file_events", Integer.class))
                .isEqualTo(2);
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM plot_file", Integer.class)).isEqualTo(1);
        assertThat(plot().verificationLevel()).isEqualTo(VerificationLevel.CADASTRAL_BACKED);
    }

    // ---------- the scan finishes before product-service records the file (#754 review) ----------

    private PlotFileAccepted sendAnswered(String key, String fileId, String fileServiceStatus) {
        when(fileStore.store(eq(SELLER), eq(key), any(), anyLong(), any()))
                .thenReturn(new PlotFileStore.StoredFile(fileId, fileServiceStatus));
        return upload.execute(new PlotFileUpload(PLOT, SELLER, key, "application/pdf", 3,
                new ByteArrayInputStream(new byte[]{1, 2, 3})));
    }

    private String fileStatus(String fileId) {
        return jdbcTemplate.queryForObject("SELECT status FROM plot_file WHERE file_id = ?", String.class, fileId);
    }

    // file.ready is consumed before the upload's insert: it is kept, and the upload applies it
    @Test
    void readyScanBeforeTheUploadRecordsTheFile_isAppliedByTheUpload() {
        String file = UUID.randomUUID().toString();
        scanned(file, true);
        assertThat(plot().cadastralExtractStatus()).isNull();

        PlotFileAccepted accepted = send("k1", file);

        assertThat(accepted.status()).isEqualTo("READY");
        assertThat(fileStatus(file)).isEqualTo("READY");
        assertThat(plot().verificationLevel()).isEqualTo(VerificationLevel.CADASTRAL_BACKED);
        assertThat(plot().cadastralExtractStatus()).isEqualTo(CadastralExtractStatus.ACCEPTED);
        assertThat(inForce()).isEqualTo(file);
    }

    @Test
    void failedScanBeforeTheUploadRecordsTheFile_isAppliedWithItsReason() {
        String file = UUID.randomUUID().toString();
        scanned(file, false);

        PlotFileAccepted accepted = send("k1", file);

        assertThat(accepted.status()).isEqualTo("FAILED");
        assertThat(plot().cadastralExtractStatus()).isEqualTo(CadastralExtractStatus.REJECTED);
        assertThat(plot().verificationLevel()).isEqualTo(VerificationLevel.SELF_DECLARED);
        assertThat(jdbcTemplate.queryForObject("SELECT failure_reason FROM plot_file WHERE file_id = ?", String.class,
                file)).isEqualTo("VIRUS_DETECTED");
    }

    // the first try stored the file at file-service but recorded nothing here; the retry is answered READY
    @Test
    void retryAnsweredWithATerminalStatus_appliesIt_withoutWaitingForAnEvent() {
        String ready = UUID.randomUUID().toString();
        String failed = UUID.randomUUID().toString();

        assertThat(sendAnswered("k1", ready, "READY").status()).isEqualTo("READY");
        assertThat(fileStatus(ready)).isEqualTo("READY");
        assertThat(plot().cadastralExtractStatus()).isEqualTo(CadastralExtractStatus.ACCEPTED);
        assertThat(plot().verificationLevel()).isEqualTo(VerificationLevel.CADASTRAL_BACKED);

        assertThat(sendAnswered("k2", failed, "FAILED").status()).isEqualTo("FAILED");
        assertThat(fileStatus(failed)).isEqualTo("FAILED");
        // the latest upload is rejected; the extract in force stays
        assertThat(plot().cadastralExtractStatus()).isEqualTo(CadastralExtractStatus.REJECTED);
        assertThat(inForce()).isEqualTo(ready);
    }

    // the late event for a file the upload already applied changes nothing more
    @Test
    void eventAfterATerminalAnswer_isRecordedOnce_andChangesNothing() {
        String file = UUID.randomUUID().toString();
        sendAnswered("k1", file, "READY");

        scanned(file, true);

        assertThat(fileStatus(file)).isEqualTo("READY");
        assertThat(plot().cadastralExtractStatus()).isEqualTo(CadastralExtractStatus.ACCEPTED);
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM processed_file_events", Integer.class))
                .isEqualTo(1);
    }

    @Test
    void readyExtract_sendsAReviewWaitingForEvidenceBackToOpen() {
        RegistryEntryId plotId = new RegistryEntryId(PLOT);
        raiser.raise(plotId, PlotShape.of(PlotFixtures.point()), PlotReviewFindings.forestRisk());
        var review = reviews.findOpenFor(plotId).orElseThrow();
        review.decide(PlotReviewDecisionType.REQUEST_EVIDENCE, "Please upload the extract", "op-1", Instant.now());
        reviews.save(review);
        String file = UUID.randomUUID().toString();
        send("k1", file);

        scanned(file, true);

        assertThat(reviews.findOpenFor(plotId).orElseThrow().getStatus()).isEqualTo(PlotReviewStatus.OPEN);
        assertThat(plots.findAllById(List.of(plotId)).get(0).getVerificationLevel())
                .isEqualTo(VerificationLevel.CADASTRAL_BACKED);
    }
}
