package com.agricontract.product.application.usecase;

import com.agricontract.product.application.dto.PlotFileAccepted;
import com.agricontract.product.application.dto.PlotFileUpload;
import com.agricontract.product.application.port.PhotoExifReader;
import com.agricontract.product.application.port.PlotFileStore;
import com.agricontract.product.application.port.TransactionRunner;
import com.agricontract.product.common.exception.FieldPhotoRejectedException;
import com.agricontract.product.common.exception.NotPlotOwnerException;
import com.agricontract.product.common.exception.PlotFileInvalidException;
import com.agricontract.product.common.exception.PlotFileTooLargeException;
import com.agricontract.product.common.exception.PlotNotFoundException;
import com.agricontract.product.common.exception.PlotReevaluationNotAllowedException;
import com.agricontract.product.common.exception.WriteConflictException;
import com.agricontract.product.domain.model.PlotRegistryEntry;
import com.agricontract.product.domain.model.vo.FieldPhotoAttempt;
import com.agricontract.product.domain.model.vo.FieldPhotoOutcome;
import com.agricontract.product.domain.model.vo.PhotoExif;
import com.agricontract.product.domain.model.vo.PlotFile;
import com.agricontract.product.domain.model.vo.PlotFileKind;
import com.agricontract.product.domain.model.vo.PlotFileStatus;
import com.agricontract.product.domain.model.vo.PlotShape;
import com.agricontract.product.domain.model.vo.RegistryEntryId;
import com.agricontract.product.domain.repository.FieldPhotoAttemptRepository;
import com.agricontract.product.domain.repository.PlotFileRepository;
import com.agricontract.product.domain.repository.PlotRegistryRepository;
import com.agricontract.product.domain.service.FieldPhotoCheck;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * UC11 (design §2.3c, D104). The photo is read whole (at most 10 MiB) so product-service can check its EXIF before
 * anything is stored: a refused photo is recorded with its reason and never reaches file-service. Content-Type alone
 * proves nothing, so the bytes must be a JPEG too (its start-of-image marker) before any metadata is read. An accepted
 * photo is stored like a cadastral extract, and its scan result is applied as for an extract (PlotFileScans): by
 * file.ready / file.failed, or by this upload when the result is already known.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SubmitFieldPhotoUseCaseImpl implements SubmitFieldPhotoUseCase {

    private static final Map<FieldPhotoOutcome, String> MESSAGES = Map.of(
            FieldPhotoOutcome.PHOTO_GPS_MISSING, "The photo has no GPS position; take it with location turned on",
            FieldPhotoOutcome.PHOTO_TOO_OLD, "The photo has no capture date or was taken more than 7 days ago",
            FieldPhotoOutcome.PHOTO_OUTSIDE_PLOT, "The photo was not taken inside the plot");

    private final PlotRegistryRepository plotRegistryRepository;
    private final PlotFileRepository plotFileRepository;
    private final FieldPhotoAttemptRepository attempts;
    private final PlotFileStore plotFileStore;
    private final PhotoExifReader exifReader;
    private final PlotFileScans plotFileScans;
    private final TransactionRunner transactionRunner;
    private final Clock clock;

    @Override
    public PlotFileAccepted execute(PlotFileUpload upload) {
        validate(upload);
        RegistryEntryId plotId = new RegistryEntryId(upload.registryEntryId());
        // a deleted plot is gone for its seller too (D113), as for the cadastral extract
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
        if (!plot.acceptsFieldPhoto()) {
            throw new PlotReevaluationNotAllowedException(upload.registryEntryId());
        }

        byte[] photo = readAll(upload);
        if (!isJpeg(photo)) {
            // file-service trusts the Content-Type it is given, and the metadata reader also reads PNG, HEIC, TIFF...
            throw new PlotFileInvalidException("The file is not a JPEG image");
        }
        Instant now = clock.instant();
        PhotoExif exif = exifReader.read(photo);
        FieldPhotoOutcome outcome = FieldPhotoCheck.check(plot.getGeometry(), exif, now);
        PlotShape checkedShape = plot.shape();
        if (outcome != FieldPhotoOutcome.ACCEPTED) {
            attempts.record(new FieldPhotoAttempt(plotId, upload.sellerId(), now, exif, checkedShape, outcome, null));
            log.info("event=field_photo_refused plotId={} outcome={}", plotId.value(), outcome);
            throw new FieldPhotoRejectedException(outcome.name(), MESSAGES.get(outcome));
        }

        PlotFileStore.StoredFile stored = plotFileStore.store(upload.sellerId(), upload.idempotencyKey(),
                "image/jpeg", photo.length, new ByteArrayInputStream(photo));
        PlotFile file = new PlotFile(stored.fileId(), plotId, PlotFileKind.FIELD_PHOTO, PlotFileStatus.PENDING_SCAN,
                upload.sellerId(), upload.idempotencyKey(), "image/jpeg", photo.length, now, null, null);
        PlotFileStatus recorded;
        try {
            recorded = transactionRunner.inTransaction(() -> {
                plotRegistryRepository.lockForReview(plotId);
                plotFileRepository.insert(file);
                attempts.record(new FieldPhotoAttempt(plotId, upload.sellerId(), now, exif, checkedShape, outcome,
                        stored.fileId()));
                // already scanned: the event came before this insert, or a retry was answered with the terminal status
                return plotFileScans.applyKnown(file, stored.status());
            });
        } catch (WriteConflictException e) {
            return replayOf(upload, plotId).orElseThrow(() -> e);
        }
        log.info("event=field_photo_accepted plotId={} fileId={} status={}", plotId.value(), stored.fileId(),
                recorded);
        return new PlotFileAccepted(plotId.value(), stored.fileId(), PlotFileScans.wireStatus(recorded));
    }

    private static void validate(PlotFileUpload upload) {
        if (upload.idempotencyKey() == null
                || !upload.idempotencyKey().matches("^[\\x20-\\x7E]{1,255}$")) {
            throw new PlotFileInvalidException("Idempotency-Key is required (1 to 255 printable ASCII characters)");
        }
        if (upload.contentLength() < 1) {
            throw new PlotFileInvalidException("Content-Length is required");
        }
        if (upload.contentLength() > UploadCadastralExtractUseCaseImpl.MAX_BYTES) {
            throw new PlotFileTooLargeException();
        }
        String type = upload.contentType() == null ? "" : upload.contentType().split(";")[0].trim().toLowerCase();
        if (!"image/jpeg".equals(type)) {
            throw new PlotFileInvalidException("Content-Type must be image/jpeg");
        }
    }

    // every JPEG starts with the SOI marker FF D8 followed by another marker (FF)
    static boolean isJpeg(byte[] bytes) {
        return bytes.length >= 3 && (bytes[0] & 0xFF) == 0xFF && (bytes[1] & 0xFF) == 0xD8
                && (bytes[2] & 0xFF) == 0xFF;
    }

    private static byte[] readAll(PlotFileUpload upload) {
        try {
            byte[] photo = upload.body().readNBytes((int) UploadCadastralExtractUseCaseImpl.MAX_BYTES + 1);
            if (photo.length > UploadCadastralExtractUseCaseImpl.MAX_BYTES) {
                throw new PlotFileTooLargeException();
            }
            return photo;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private Optional<PlotFileAccepted> replayOf(PlotFileUpload upload, RegistryEntryId plotId) {
        return plotFileRepository.findByUploaderAndKey(upload.sellerId(), upload.idempotencyKey(),
                PlotFileKind.FIELD_PHOTO).map(file -> {
                    if (!file.registryEntryId().equals(plotId)) {
                        throw new PlotFileInvalidException("This Idempotency-Key was already used for another plot");
                    }
                    return new PlotFileAccepted(plotId.value(), file.fileId(), switch (file.status()) {
                        case PENDING_SCAN -> "PROCESSING";
                        case READY -> "READY";
                        case FAILED -> "FAILED";
                    });
                });
    }
}
