package com.agricontract.product.application.usecase;

import com.agricontract.product.application.dto.PlotFileAccepted;
import com.agricontract.product.application.dto.PlotFileUpload;
import com.agricontract.product.application.port.PlotFileStore;
import com.agricontract.product.application.port.TransactionRunner;
import com.agricontract.product.common.exception.NotPlotOwnerException;
import com.agricontract.product.common.exception.PlotFileInvalidException;
import com.agricontract.product.common.exception.PlotFileTooLargeException;
import com.agricontract.product.common.exception.PlotNotFoundException;
import com.agricontract.product.common.exception.WriteConflictException;
import com.agricontract.product.domain.model.PlotRegistryEntry;
import com.agricontract.product.domain.model.vo.PlotFile;
import com.agricontract.product.domain.model.vo.PlotFileKind;
import com.agricontract.product.domain.model.vo.PlotFileStatus;
import com.agricontract.product.domain.model.vo.RegistryEntryId;
import com.agricontract.product.domain.repository.PlotFileRepository;
import com.agricontract.product.domain.repository.PlotRegistryRepository;
import com.agricontract.product.domain.repository.ProcessedFileEventRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * UC10 (design §2.3c, D104). The body is streamed to file-service before any row is written, so a file-service
 * failure records nothing and the seller retries with the same key. The plot then shows PENDING_SCAN; the extract in
 * force changes only when the file is scanned READY. The scan result is applied in the transaction that records the
 * file when it is already known: file-service answers a retried upload with the file's terminal status, and a
 * file.ready / file.failed that arrived before this insert is recorded (RecordPlotFileScanUseCaseImpl).
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class UploadCadastralExtractUseCaseImpl implements UploadCadastralExtractUseCase {

    public static final long MAX_BYTES = 10L * 1024 * 1024;
    static final Set<String> CONTENT_TYPES = Set.of("image/jpeg", "image/png", "application/pdf");
    private static final Pattern KEY = Pattern.compile("^[\\x20-\\x7E]{1,255}$");

    private final PlotRegistryRepository plotRegistryRepository;
    private final PlotFileRepository plotFileRepository;
    private final PlotFileStore plotFileStore;
    private final ProcessedFileEventRepository processedFileEvents;
    private final PlotFileScans plotFileScans;
    private final TransactionRunner transactionRunner;
    private final Clock clock;

    @Override
    public PlotFileAccepted execute(PlotFileUpload upload) {
        String contentType = validate(upload);
        RegistryEntryId plotId = new RegistryEntryId(upload.registryEntryId());
        // a deleted plot is gone for its seller too (D113), like updatePlot and deletePlot answer it
        PlotRegistryEntry plot = plotRegistryRepository.findAllById(List.of(plotId)).stream()
                .filter(p -> !p.isDeleted())
                .findFirst()
                .orElseThrow(() -> new PlotNotFoundException(upload.registryEntryId()));
        if (!plot.isOwnedBy(upload.sellerId())) {
            throw new NotPlotOwnerException(upload.registryEntryId());
        }
        Optional<PlotFileAccepted> replayed = replayOf(upload, plotId);
        if (replayed.isPresent()) {
            return replayed.get();
        }

        PlotFileStore.StoredFile stored = plotFileStore.store(upload.sellerId(), upload.idempotencyKey(), contentType,
                upload.contentLength(), upload.body());
        PlotFile file = new PlotFile(stored.fileId(), plotId, PlotFileKind.CADASTRAL_EXTRACT,
                PlotFileStatus.PENDING_SCAN, upload.sellerId(), upload.idempotencyKey(), contentType,
                upload.contentLength(), clock.instant(), null, null);
        PlotFileStatus recorded;
        try {
            recorded = transactionRunner.inTransaction(() -> {
                plotRegistryRepository.lockForReview(plotId);
                plotFileRepository.insert(file);
                PlotRegistryEntry current = plotRegistryRepository.findAllById(List.of(plotId)).get(0);
                current.cadastralExtractUploaded();
                plotRegistryRepository.update(current);
                // already scanned: the event came before this insert (with its failure reason), or a retry was
                // answered with the terminal status
                Optional<ProcessedFileEventRepository.RecordedScan> scan = processedFileEvents
                        .lockScanOf(stored.fileId()).or(() -> terminal(stored.status()));
                if (scan.isPresent()) {
                    plotFileScans.apply(file, scan.get().ready(), scan.get().failureReason());
                    return scan.get().ready() ? PlotFileStatus.READY : PlotFileStatus.FAILED;
                }
                return PlotFileStatus.PENDING_SCAN;
            });
        } catch (WriteConflictException e) {
            // a concurrent request with the same key recorded the file first; this one changed nothing
            return replayOf(upload, plotId).orElseThrow(() -> e);
        }
        log.info("event=cadastral_extract_uploaded plotId={} fileId={} status={}", plotId.value(), stored.fileId(),
                recorded);
        return new PlotFileAccepted(plotId.value(), stored.fileId(), wireStatus(recorded));
    }

    // file-service's status on a retry of an upload it already scanned; its event may be long gone
    private static Optional<ProcessedFileEventRepository.RecordedScan> terminal(String fileServiceStatus) {
        return switch (fileServiceStatus) {
            case "READY" -> Optional.of(new ProcessedFileEventRepository.RecordedScan(true, null));
            case "FAILED" -> Optional.of(new ProcessedFileEventRepository.RecordedScan(false, null));
            default -> Optional.empty();
        };
    }

    /** The contract's 400/413 before anything is read from the body or sent to file-service. */
    static String validate(PlotFileUpload upload) {
        if (upload.idempotencyKey() == null || !KEY.matcher(upload.idempotencyKey()).matches()) {
            throw new PlotFileInvalidException("Idempotency-Key is required (1 to 255 printable ASCII characters)");
        }
        if (upload.contentLength() < 1) {
            throw new PlotFileInvalidException("Content-Length is required");
        }
        if (upload.contentLength() > MAX_BYTES) {
            throw new PlotFileTooLargeException();
        }
        String type = upload.contentType() == null ? "" : upload.contentType().split(";")[0].trim().toLowerCase();
        if (!CONTENT_TYPES.contains(type)) {
            throw new PlotFileInvalidException("Content-Type must be image/jpeg, image/png or application/pdf");
        }
        return type;
    }

    /**
     * The file this seller already stored with this key: answered again without a second store. The same key for
     * another plot is a different request, refused rather than attached to the wrong plot.
     */
    private Optional<PlotFileAccepted> replayOf(PlotFileUpload upload, RegistryEntryId plotId) {
        return plotFileRepository.findByUploaderAndKey(upload.sellerId(), upload.idempotencyKey(),
                PlotFileKind.CADASTRAL_EXTRACT).map(file -> {
                    if (!file.registryEntryId().equals(plotId)) {
                        throw new PlotFileInvalidException("This Idempotency-Key was already used for another plot");
                    }
                    return new PlotFileAccepted(plotId.value(), file.fileId(), wireStatus(file.status()));
                });
    }

    private static String wireStatus(PlotFileStatus status) {
        return switch (status) {
            case PENDING_SCAN -> "PROCESSING";
            case READY -> "READY";
            case FAILED -> "FAILED";
        };
    }
}
