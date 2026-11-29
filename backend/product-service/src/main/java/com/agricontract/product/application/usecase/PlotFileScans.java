package com.agricontract.product.application.usecase;

import com.agricontract.product.domain.model.PlotRegistryEntry;
import com.agricontract.product.domain.model.vo.PlotFile;
import com.agricontract.product.domain.model.vo.PlotFileKind;
import com.agricontract.product.domain.model.vo.PlotFileStatus;
import com.agricontract.product.domain.repository.FieldPhotoAttemptRepository;
import com.agricontract.product.domain.repository.PlotFileRepository;
import com.agricontract.product.domain.repository.PlotRegistryRepository;
import com.agricontract.product.domain.repository.ProcessedFileEventRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * Applies file-service's scan result to a recorded plot file (UC10, UC11, D104), in the caller's transaction, whichever
 * comes first: the file.ready / file.failed event, or the upload that records the file.
 * <ul>
 *   <li>Cadastral extract: READY makes the plot CADASTRAL_BACKED with that extract unless a newer one is already in
 *   force; FAILED leaves the level as it was. The status shown is the latest upload's.</li>
 *   <li>Field photo: it already passed the EXIF checks; READY sets fieldPhotoVerifiedAt while the plot still has the
 *   shape the photo was checked against (D113), FAILED leaves it.</li>
 * </ul>
 * A READY file is new evidence, so a review waiting for it goes back to OPEN (UC12).
 */
@Slf4j
@Component
@RequiredArgsConstructor
class PlotFileScans {

    private final PlotFileRepository plotFileRepository;
    private final PlotRegistryRepository plotRegistryRepository;
    private final PlotReviewRaiser reviewRaiser;
    private final ProcessedFileEventRepository processedFileEvents;
    private final FieldPhotoAttemptRepository fieldPhotoAttempts;
    private final Clock clock;

    /**
     * In the transaction that records a new plot file: applies its scan result when it is already known, i.e. an
     * event recorded before this insert (with its failure reason), or the terminal status file-service answers a
     * retried upload with.
     *
     * @param fileServiceStatus file-service's answer to the store: PROCESSING, READY or FAILED
     * @return the file's status after this
     */
    PlotFileStatus applyKnown(PlotFile file, String fileServiceStatus) {
        Optional<ProcessedFileEventRepository.RecordedScan> scan = processedFileEvents.lockScanOf(file.fileId())
                .or(() -> switch (fileServiceStatus) {
                    case "READY" -> Optional.of(new ProcessedFileEventRepository.RecordedScan(true, null));
                    case "FAILED" -> Optional.of(new ProcessedFileEventRepository.RecordedScan(false, null));
                    default -> Optional.empty();
                });
        if (scan.isEmpty()) {
            return PlotFileStatus.PENDING_SCAN;
        }
        apply(file, scan.get().ready(), scan.get().failureReason());
        return scan.get().ready() ? PlotFileStatus.READY : PlotFileStatus.FAILED;
    }

    static String wireStatus(PlotFileStatus status) {
        return switch (status) {
            case PENDING_SCAN -> "PROCESSING";
            case READY -> "READY";
            case FAILED -> "FAILED";
        };
    }

    /** @return whether the result was applied; a file already scanned keeps its first result */
    boolean apply(PlotFile file, boolean ready, String failureReason) {
        plotRegistryRepository.lockForReview(file.registryEntryId());
        PlotFile current = plotFileRepository.findById(file.fileId()).orElseThrow();
        if (current.status() != PlotFileStatus.PENDING_SCAN) {
            log.warn("event=plot_file_scanned_twice fileId={} status={} ready={}", current.fileId(), current.status(),
                    ready);
            return false;
        }
        Instant now = clock.instant();
        plotFileRepository.update(current.scanned(ready, failureReason, now));

        PlotRegistryEntry plot = plotRegistryRepository.findAllById(List.of(current.registryEntryId())).get(0);
        if (current.kind() == PlotFileKind.FIELD_PHOTO) {
            // a plot reshaped after the photo was checked: the photo says nothing about the new shape
            boolean verified = ready && plot.fieldPhotoVerified(
                    fieldPhotoAttempts.checkedShapeOf(current.fileId()).orElseThrow(), now);
            if (verified) {
                plotRegistryRepository.update(plot);
                reviewRaiser.evidenceSubmitted(current.registryEntryId());
            }
            log.info("event=field_photo_scanned plotId={} fileId={} ready={} verified={}",
                    current.registryEntryId().value(), current.fileId(), ready, verified);
            return true;
        }
        Optional<PlotFile> inForce = Optional.ofNullable(plot.getCadastralExtractFileId())
                .flatMap(plotFileRepository::findById);
        boolean newest = inForce.isEmpty() || current.uploadedAt().isAfter(inForce.get().uploadedAt());
        boolean latest = plotFileRepository.latestOf(current.registryEntryId(), PlotFileKind.CADASTRAL_EXTRACT)
                .map(f -> f.fileId().equals(current.fileId())).orElse(true);
        plot.cadastralExtractScanned(current.fileId(), ready, newest, latest);
        plotRegistryRepository.update(plot);
        if (ready) {
            reviewRaiser.evidenceSubmitted(current.registryEntryId());
        }
        log.info("event=cadastral_extract_scanned plotId={} fileId={} ready={} inForce={} level={}",
                current.registryEntryId().value(), current.fileId(), ready, plot.getCadastralExtractFileId(),
                plot.getVerificationLevel());
        return true;
    }
}
