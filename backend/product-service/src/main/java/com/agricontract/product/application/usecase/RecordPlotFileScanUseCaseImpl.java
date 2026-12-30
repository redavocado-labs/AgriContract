package com.agricontract.product.application.usecase;

import com.agricontract.product.application.dto.PlotFileScan;
import com.agricontract.product.application.port.TransactionRunner;
import com.agricontract.product.domain.model.vo.PlotFile;
import com.agricontract.product.domain.model.vo.ProductImage;
import com.agricontract.product.domain.model.vo.ProductImageStatus;
import com.agricontract.product.domain.repository.PlotFileRepository;
import com.agricontract.product.domain.repository.ProcessedFileEventRepository;
import com.agricontract.product.domain.repository.ProductImageRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.util.Optional;

/**
 * file.ready / file.failed (UC10, D104). Every scan event is recorded, with its result, in one transaction with its
 * effect: a file file-service scanned before the upload recorded it on its plot (the scan can finish between
 * file-service's answer and product-service's insert) keeps its result, and the upload applies it when it records the
 * file. A file that never becomes a plot file (other services' evidence, inspection reports) only leaves that record.
 * A product image (#839) is recorded and scanned the same way, on its own row.
 * The plot file row is read with a lock, so the event and the upload of the same file never miss each other.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class RecordPlotFileScanUseCaseImpl implements RecordPlotFileScanUseCase {

    private final PlotFileRepository plotFileRepository;
    private final ProcessedFileEventRepository processedFileEvents;
    private final PlotFileScans plotFileScans;
    private final ProductImageRepository productImageRepository;
    private final Clock clock;
    private final TransactionRunner transactionRunner;

    @Override
    public void execute(PlotFileScan scan) {
        transactionRunner.inTransaction(() -> {
            // locked, or the gap where it would be: an upload recording this file waits until this event is stored
            Optional<PlotFile> file = plotFileRepository.lockById(scan.fileId());
            Optional<ProductImage> image = productImageRepository.lockByFileId(scan.fileId());
            if (!processedFileEvents.record(scan.eventId(), scan.eventType(), scan.fileId(), scan.failureReason())) {
                log.info("event=plot_file_scan_duplicate eventId={} fileId={}", scan.eventId(), scan.fileId());
                return;
            }
            if (image.isPresent()) {
                applyTo(image.get(), scan);
                return;
            }
            if (file.isEmpty()) {
                // neither a plot file nor a product image, or one whose upload has not recorded it yet: that upload
                // applies this result
                log.debug("event=file_scan_recorded_without_plot_file fileId={}", scan.fileId());
                return;
            }
            plotFileScans.apply(file.get(), scan.ready(), scan.failureReason());
        });
    }

    /** A product image (#839): a file already scanned keeps its first result, like a plot file. */
    private void applyTo(ProductImage image, PlotFileScan scan) {
        if (image.status() != ProductImageStatus.PROCESSING) {
            log.warn("event=product_image_scanned_twice imageId={} status={} ready={}", image.imageId(),
                    image.status(), scan.ready());
            return;
        }
        productImageRepository.update(image.scanned(scan.ready(), scan.failureReason(), clock.instant()));
        log.info("event=product_image_scanned imageId={} fileId={} ready={}", image.imageId(), image.fileId(),
                scan.ready());
    }
}
