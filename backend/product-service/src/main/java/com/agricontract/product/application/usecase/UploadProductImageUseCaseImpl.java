package com.agricontract.product.application.usecase;

import com.agricontract.product.application.dto.ProductImageAccepted;
import com.agricontract.product.application.dto.ProductImageUpload;
import com.agricontract.product.application.port.PlotFileStore;
import com.agricontract.product.application.port.TransactionRunner;
import com.agricontract.product.common.exception.ProductImageTooLargeException;
import com.agricontract.product.common.exception.WriteConflictException;
import com.agricontract.product.domain.model.vo.ProductImage;
import com.agricontract.product.domain.model.vo.ProductImageStatus;
import com.agricontract.product.domain.repository.ProcessedFileEventRepository;
import com.agricontract.product.domain.repository.ProcessedFileEventRepository.RecordedScan;
import com.agricontract.product.domain.repository.ProductImageRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.Clock;
import java.util.Arrays;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * uploadProductImage (#839). The image is read whole (at most 5 MiB) so its bytes can be checked: it is later served to
 * anonymous browsers, and file-service trusts the Content-Type it is given. It is stored before any row is written, so
 * a file-service failure records nothing and the seller retries with the same key. A scan result that is already known
 * is applied with the insert; otherwise file.ready / file.failed applies it (RecordPlotFileScanUseCaseImpl).
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class UploadProductImageUseCaseImpl implements UploadProductImageUseCase {

    static final int MAX_BYTES = 5 * 1024 * 1024;
    private static final Pattern UUID_TEXT =
            Pattern.compile("^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$");
    private static final byte[] PNG_SIGNATURE = {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n'};

    private final ProductImageRepository imageRepository;
    private final ProcessedFileEventRepository processedFileEvents;
    private final PlotFileStore fileStore;
    private final ProductOwnership ownership;
    private final ProductImages images;
    private final TransactionRunner transactionRunner;
    private final Clock clock;

    @Override
    public ProductImageAccepted execute(ProductImageUpload upload) {
        String contentType = validate(upload);
        String key = upload.idempotencyKey().toLowerCase();
        Optional<ProductImage> replayed = imageRepository.findByUploaderAndKey(upload.sellerId(), key);
        if (replayed.isPresent()) {
            return accepted(replayed.get());
        }
        // the image can only go into a product of the same owner, so the same right is asked for
        String organizationId = ownership.organizationForNewProduct(upload.sellerId());

        byte[] bytes = readAll(upload);
        if (!("image/png".equals(contentType) ? isPng(bytes) : SubmitFieldPhotoUseCaseImpl.isJpeg(bytes))) {
            throw new IllegalArgumentException("The file is not a JPEG or PNG image");
        }
        // file-service knows one file per (seller, key) for every kind of upload; the prefix keeps a key the seller also
        // used for a plot file from answering with that file
        PlotFileStore.StoredFile stored = fileStore.store(upload.sellerId(), "product-image:" + key, contentType,
                bytes.length, new ByteArrayInputStream(bytes));
        ProductImage image = new ProductImage(UUID.randomUUID().toString(), stored.fileId(), organizationId,
                upload.sellerId(), key, ProductImageStatus.PROCESSING, contentType, bytes.length, clock.instant(),
                null, null);
        ProductImage recorded;
        try {
            recorded = transactionRunner.inTransaction(() -> record(image, stored.status()));
        } catch (WriteConflictException e) {
            // a concurrent request with the same key recorded the image first; this one changed nothing
            return accepted(imageRepository.findByUploaderAndKey(upload.sellerId(), key).orElseThrow(() -> e));
        }
        log.info("event=product_image_uploaded imageId={} fileId={} status={}", recorded.imageId(), recorded.fileId(),
                recorded.status());
        return accepted(recorded);
    }

    /** Already scanned: the event came before this insert, or a retry was answered with the terminal status. */
    private ProductImage record(ProductImage image, String fileServiceStatus) {
        imageRepository.insert(image);
        Optional<RecordedScan> scan = processedFileEvents.lockScanOf(image.fileId())
                .or(() -> "PROCESSING".equals(fileServiceStatus) ? Optional.empty()
                        : Optional.of(new RecordedScan("READY".equals(fileServiceStatus), null)));
        if (scan.isEmpty()) {
            return image;
        }
        ProductImage scanned = image.scanned(scan.get().ready(), scan.get().failureReason(), clock.instant());
        imageRepository.update(scanned);
        return scanned;
    }

    private ProductImageAccepted accepted(ProductImage image) {
        return new ProductImageAccepted(image.imageId(), images.urlOf(image.imageId()), image.status().name());
    }

    /** The contract's 400/413 before anything is read from the body. */
    private static String validate(ProductImageUpload upload) {
        if (upload.idempotencyKey() == null || !UUID_TEXT.matcher(upload.idempotencyKey()).matches()) {
            throw new IllegalArgumentException("Idempotency-Key is required and must be a UUID");
        }
        if (upload.contentLength() < 1) {
            throw new IllegalArgumentException("Content-Length is required");
        }
        if (upload.contentLength() > MAX_BYTES) {
            throw new ProductImageTooLargeException();
        }
        String type = upload.contentType() == null ? "" : upload.contentType().split(";")[0].trim().toLowerCase();
        if (!"image/jpeg".equals(type) && !"image/png".equals(type)) {
            throw new IllegalArgumentException("Content-Type must be image/jpeg or image/png");
        }
        return type;
    }

    private static byte[] readAll(ProductImageUpload upload) {
        try {
            byte[] bytes = upload.body().readNBytes(MAX_BYTES + 1);
            if (bytes.length > MAX_BYTES) {
                throw new ProductImageTooLargeException();
            }
            return bytes;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static boolean isPng(byte[] bytes) {
        return bytes.length > PNG_SIGNATURE.length
                && Arrays.equals(bytes, 0, PNG_SIGNATURE.length, PNG_SIGNATURE, 0, PNG_SIGNATURE.length);
    }
}
