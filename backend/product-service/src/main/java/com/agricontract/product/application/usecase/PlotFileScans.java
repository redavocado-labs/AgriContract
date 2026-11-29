package com.agricontract.product.application.usecase;

import com.agricontract.product.domain.model.PlotRegistryEntry;
import com.agricontract.product.domain.model.vo.PlotFile;
import com.agricontract.product.domain.model.vo.PlotFileKind;
import com.agricontract.product.domain.model.vo.PlotFileStatus;
import com.agricontract.product.domain.repository.PlotFileRepository;
import com.agricontract.product.domain.repository.PlotRegistryRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.util.List;
import java.util.Optional;

/**
 * Applies file-service's scan result to a recorded plot file (UC10, D104), in the caller's transaction, whichever comes
 * first: the file.ready / file.failed event, or the upload that records the file. file.ready makes the plot
 * CADASTRAL_BACKED with that extract unless a newer one is already in force; file.failed leaves the level as it was.
 * The status shown is the latest upload's. A READY extract is new evidence, so a review waiting for it goes back to
 * OPEN (UC12).
 */
@Slf4j
@Component
@RequiredArgsConstructor
class PlotFileScans {

    private final PlotFileRepository plotFileRepository;
    private final PlotRegistryRepository plotRegistryRepository;
    private final PlotReviewRaiser reviewRaiser;
    private final Clock clock;

    /** @return whether the result was applied; a file already scanned keeps its first result */
    boolean apply(PlotFile file, boolean ready, String failureReason) {
        plotRegistryRepository.lockForReview(file.registryEntryId());
        PlotFile current = plotFileRepository.findById(file.fileId()).orElseThrow();
        if (current.status() != PlotFileStatus.PENDING_SCAN) {
            log.warn("event=plot_file_scanned_twice fileId={} status={} ready={}", current.fileId(), current.status(),
                    ready);
            return false;
        }
        plotFileRepository.update(current.scanned(ready, failureReason, clock.instant()));

        PlotRegistryEntry plot = plotRegistryRepository.findAllById(List.of(current.registryEntryId())).get(0);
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
