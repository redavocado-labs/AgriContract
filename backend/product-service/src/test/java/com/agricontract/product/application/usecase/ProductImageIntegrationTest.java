package com.agricontract.product.application.usecase;

import com.agricontract.product.application.dto.PlotFileScan;
import com.agricontract.product.application.dto.ProductImageAccepted;
import com.agricontract.product.application.dto.ProductImageUpload;
import com.agricontract.product.application.port.PlotFileStore;
import com.agricontract.product.application.port.SellerOrganizationPort;
import com.agricontract.product.common.exception.FileServiceUnavailableException;
import com.agricontract.product.common.exception.ProductImageNotFoundException;
import com.agricontract.product.common.exception.ProductImageTooLargeException;
import com.agricontract.product.infrastructure.config.ClockConfig;
import com.agricontract.product.infrastructure.config.ProductImageConfig;
import com.agricontract.product.infrastructure.persistence.SpringTransactionRunner;
import com.agricontract.product.infrastructure.persistence.repository.PlotFileRepositoryImpl;
import com.agricontract.product.infrastructure.persistence.repository.ProcessedFileEventRepositoryImpl;
import com.agricontract.product.infrastructure.persistence.repository.ProductImageRepositoryImpl;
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

import java.io.ByteArrayInputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/** Product image upload, scan result and public read on real MySQL (#839); file-service is the PlotFileStore mock. */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({ProductImageRepositoryImpl.class, PlotFileRepositoryImpl.class, ProcessedFileEventRepositoryImpl.class,
        SpringTransactionRunner.class, ClockConfig.class, ProductOwnership.class, ProductImages.class, ProductImageConfig.class,
        UploadProductImageUseCaseImpl.class, GetProductImageUseCaseImpl.class, RecordPlotFileScanUseCaseImpl.class})
@TestPropertySource(properties = "product.image.public-base-url=https://gw.test/")
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Testcontainers(disabledWithoutDocker = true)
class ProductImageIntegrationTest {

    private static final String SELLER = "seller-1";
    private static final String KEY = "0f0e0d0c-0b0a-4908-8706-050403020100";
    private static final byte[] JPEG = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 1, 2};
    private static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n', 0};

    @Container
    @ServiceConnection
    static MySQLContainer<?> mysql = new MySQLContainer<>("mysql:8.0");

    @MockBean private PlotFileStore fileStore;
    @MockBean private SellerOrganizationPort organizationPort;
    @MockBean private PlotFileScans plotFileScans;
    @Autowired private UploadProductImageUseCase upload;
    @Autowired private GetProductImageUseCase getImage;
    @Autowired private RecordPlotFileScanUseCase recordScan;
    @Autowired private JdbcTemplate jdbc;

    private final String fileId = UUID.randomUUID().toString();

    @BeforeEach
    void setUp() {
        jdbc.update("DELETE FROM processed_file_events");
        jdbc.update("DELETE FROM product_image");
        when(organizationPort.membershipOf(any())).thenReturn(Optional.empty());
        fileServiceAnswers("PROCESSING");
    }

    private void fileServiceAnswers(String status) {
        when(fileStore.store(any(), any(), any(), anyLong(), any()))
                .thenReturn(new PlotFileStore.StoredFile(fileId, status));
    }

    private ProductImageAccepted send(String key, String contentType, byte[] body) {
        return upload.execute(new ProductImageUpload(SELLER, key, contentType, body.length,
                new ByteArrayInputStream(body)));
    }

    private void scanned(boolean ready) {
        recordScan.execute(new PlotFileScan(UUID.randomUUID(), ready ? "file.ready" : "file.failed", fileId, ready,
                ready ? null : "VIRUS_DETECTED"));
    }

    private int images() {
        return jdbc.queryForObject("SELECT COUNT(*) FROM product_image", Integer.class);
    }

    private void assertNotServed(String imageId) {
        assertThatThrownBy(() -> getImage.execute(imageId)).isInstanceOf(ProductImageNotFoundException.class);
    }

    @Test
    void uploadedImage_isServedOnlyOnceReady() throws Exception {
        ProductImageAccepted accepted = send(KEY, "image/jpeg", JPEG);

        assertThat(accepted.status()).isEqualTo("PROCESSING");
        assertThat(accepted.imageUrl()).isEqualTo("https://gw.test/api/v1/product-images/" + accepted.imageId());
        assertThat(accepted.imageId()).isNotEqualTo(fileId);
        assertNotServed(accepted.imageId());

        scanned(true);
        when(fileStore.open(fileId)).thenReturn(new PlotFileStore.FileContent("text/html", JPEG.length,
                new ByteArrayInputStream(JPEG)));

        var content = getImage.execute(accepted.imageId());
        assertThat(content.contentType()).isEqualTo("image/jpeg");
        assertThat(content.body().readAllBytes()).isEqualTo(JPEG);
        verifyNoInteractions(plotFileScans);
    }

    @Test
    void failedImage_andUnknownId_areNotServed_andTheFirstResultStays() {
        ProductImageAccepted accepted = send(KEY, "image/png", PNG);
        scanned(false);
        scanned(true);

        assertNotServed(accepted.imageId());
        assertNotServed(UUID.randomUUID().toString());
        assertNotServed("not-a-uuid");
        assertThat(send(KEY, "image/png", PNG).status()).isEqualTo("FAILED");
        verify(fileStore, never()).open(any());
    }

    @Test
    void scanResultBeforeTheUploadIsRecorded_isApplied() {
        scanned(true);
        assertThat(send(KEY, "image/png", PNG).status()).isEqualTo("READY");
    }

    @Test
    void terminalStatusOfFileService_isApplied() {
        fileServiceAnswers("FAILED");
        assertThat(send(KEY, "image/png", PNG).status()).isEqualTo("FAILED");
    }

    @Test
    void sameKey_returnsTheSameImage_andStoresOnce() {
        ProductImageAccepted first = send(KEY, "image/png", PNG);

        assertThat(send(KEY.toUpperCase(), "image/png", PNG)).isEqualTo(first);
        verify(fileStore, times(1)).store(eq(SELLER), eq("product-image:" + KEY), eq("image/png"),
                eq((long) PNG.length), any());
    }

    @Test
    void sameKeySentAtOnce_recordsOneImage() throws Exception {
        CyclicBarrier start = new CyclicBarrier(4);
        ExecutorService pool = Executors.newFixedThreadPool(4);
        try {
            List<Future<ProductImageAccepted>> answers = new ArrayList<>();
            for (int i = 0; i < 4; i++) {
                answers.add(pool.submit(() -> {
                    start.await();
                    return send(KEY, "image/png", PNG);
                }));
            }
            String imageId = answers.get(0).get().imageId();
            for (Future<ProductImageAccepted> answer : answers) {
                assertThat(answer.get().imageId()).isEqualTo(imageId);
            }
        } finally {
            pool.shutdownNow();
        }
        assertThat(images()).isEqualTo(1);
    }

    @Test
    void wrongKeyTypeOrBytes_isRefusedBeforeAnythingIsStored() {
        assertInvalid(null, "image/png", PNG);
        assertInvalid("key-1", "image/png", PNG);
        assertInvalid(KEY, null, PNG);
        assertInvalid(KEY, "application/pdf", PNG);
        assertInvalid(KEY, "image/png", JPEG);
        assertInvalid(KEY, "image/jpeg", "<html></html>".getBytes());
        assertInvalid(KEY, "image/jpeg", new byte[0]);
        verifyNoInteractions(fileStore);
    }

    private void assertInvalid(String key, String contentType, byte[] body) {
        assertThatThrownBy(() -> send(key, contentType, body)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void moreThan5MiB_is413_evenWhenContentLengthLies() {
        byte[] exact = new byte[5 * 1024 * 1024];
        System.arraycopy(PNG, 0, exact, 0, PNG.length);
        byte[] over = new byte[exact.length + 1];
        System.arraycopy(PNG, 0, over, 0, PNG.length);

        assertThatThrownBy(() -> send(KEY, "image/png", over)).isInstanceOf(ProductImageTooLargeException.class);
        assertThatThrownBy(() -> upload.execute(new ProductImageUpload(SELLER, KEY, "image/png", 10,
                new ByteArrayInputStream(over)))).isInstanceOf(ProductImageTooLargeException.class);
        verifyNoInteractions(fileStore);
        assertThat(send(KEY, "image/png", exact).status()).isEqualTo("PROCESSING");
    }

    @Test
    void fileServiceDown_recordsNothing() {
        when(fileStore.store(any(), any(), any(), anyLong(), any())).thenThrow(new FileServiceUnavailableException());

        assertThatThrownBy(() -> send(KEY, "image/png", PNG)).isInstanceOf(FileServiceUnavailableException.class);
        assertThat(images()).isZero();
    }
}
