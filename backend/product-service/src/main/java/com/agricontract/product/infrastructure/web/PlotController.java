package com.agricontract.product.infrastructure.web;

import com.agricontract.product.application.dto.AddPlotRequest;
import com.agricontract.product.application.dto.MyPlotDetail;
import com.agricontract.product.application.dto.PlotFileAccepted;
import com.agricontract.product.application.dto.PlotFileRow;
import com.agricontract.product.application.dto.PlotFileUpload;
import com.agricontract.product.application.dto.PlotImportPreview;
import com.agricontract.product.application.dto.PlotImportResult;
import com.agricontract.product.application.dto.PlotPageRequest;
import com.agricontract.product.application.dto.PlotRegistryItem;
import com.agricontract.product.application.dto.PlotRegistryPage;
import com.agricontract.product.application.dto.PlotResponse;
import com.agricontract.product.application.dto.UpdatePlotPinRequest;
import com.agricontract.product.application.usecase.AddPlotManuallyUseCase;
import com.agricontract.product.application.usecase.DeletePlotUseCase;
import com.agricontract.product.application.usecase.DownloadMyPlotFileUseCase;
import com.agricontract.product.application.usecase.GetMyPlotUseCase;
import com.agricontract.product.application.usecase.ImportPlotsFromKmlUseCase;
import com.agricontract.product.application.usecase.ListMyPlotFilesUseCase;
import com.agricontract.product.application.usecase.ListMyPlotsUseCase;
import com.agricontract.product.application.usecase.PreviewPlotImportUseCase;
import com.agricontract.product.application.usecase.SubmitFieldPhotoUseCase;
import com.agricontract.product.application.usecase.UpdatePlotUseCase;
import com.agricontract.product.application.usecase.UploadCadastralExtractUseCase;
import com.agricontract.product.domain.model.vo.Province;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.InputStreamResource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.io.IOException;
import java.io.InputStream;
import java.util.List;

/**
 * registerPlot (supplementary contract): one path, two inputs told apart by Content-Type —
 * a KML file (main path, design §2.2) or a JSON manual pin (POINT-only fallback).
 * Registering never updates a plot (D111): a household label the seller already has is PLOT_LABEL_EXISTS.
 * updatePlot takes the same two inputs for one plot; deletePlot is a soft delete (D113).
 */
@RestController
@RequestMapping("/api/v1/plots")
@RequiredArgsConstructor
@PreAuthorize("hasRole('SELLER')")
public class PlotController {

    static final String KML = "application/vnd.google-earth.kml+xml";
    static final int MAX_KML_BYTES = 5 * 1024 * 1024;

    private final ImportPlotsFromKmlUseCase importPlotsFromKmlUseCase;
    private final AddPlotManuallyUseCase addPlotManuallyUseCase;
    private final ListMyPlotsUseCase listMyPlotsUseCase;
    private final UpdatePlotUseCase updatePlotUseCase;
    private final DeletePlotUseCase deletePlotUseCase;
    private final UploadCadastralExtractUseCase uploadCadastralExtractUseCase;
    private final SubmitFieldPhotoUseCase submitFieldPhotoUseCase;
    private final GetMyPlotUseCase getMyPlotUseCase;
    private final ListMyPlotFilesUseCase listMyPlotFilesUseCase;
    private final DownloadMyPlotFileUseCase downloadMyPlotFileUseCase;
    private final PreviewPlotImportUseCase previewPlotImportUseCase;

    /** listMyPlots: the caller's own entries only; there is no parameter that names another seller. */
    @GetMapping
    public ResponseEntity<PlotRegistryPage> listMyPlots(
            @ModelAttribute @Valid PlotPageRequest request,
            @AuthenticationPrincipal String sellerId) {
        return ResponseEntity.ok(listMyPlotsUseCase.execute(sellerId, request.toFilter(), request.toPageQuery()));
    }

    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<PlotResponse> addPlotManually(
            @RequestHeader("Idempotency-Key") String idempotencyKey,
            @RequestBody @Valid AddPlotRequest request,
            @AuthenticationPrincipal String sellerId) {
        return ResponseEntity.status(HttpStatus.CREATED).body(addPlotManuallyUseCase.execute(sellerId, idempotencyKey, request));
    }

    /** updatePlot with a manual pin (D111): the household label, when sent, must be the plot's own (D113). */
    @PatchMapping(path = "/{registryEntryId}", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<PlotRegistryItem> updatePlotWithPin(
            @PathVariable String registryEntryId,
            @RequestHeader("Idempotency-Key") String idempotencyKey,
            @RequestBody @Valid UpdatePlotPinRequest request,
            @AuthenticationPrincipal String sellerId) {
        return ResponseEntity.ok(updatePlotUseCase.withPin(sellerId, registryEntryId, idempotencyKey, request));
    }

    /** updatePlot with a KML of exactly one placemark, named like the plot's household (D111/D113). */
    @PatchMapping(path = "/{registryEntryId}", consumes = {KML, MediaType.APPLICATION_XML_VALUE})
    public ResponseEntity<PlotRegistryItem> updatePlotWithKml(
            @PathVariable String registryEntryId,
            @RequestHeader("Idempotency-Key") String idempotencyKey,
            @RequestParam Province declaredProvince,
            InputStream body,
            @AuthenticationPrincipal String sellerId) throws IOException {
        return ResponseEntity.ok(updatePlotUseCase.withKml(sellerId, registryEntryId, idempotencyKey,
                readLimited(body), declaredProvince));
    }

    /** deletePlot (D113): 204; a repeat answers 404, which the client treats as done. */
    @DeleteMapping("/{registryEntryId}")
    public ResponseEntity<Void> deletePlot(@PathVariable String registryEntryId,
                                           @AuthenticationPrincipal String sellerId) {
        deletePlotUseCase.execute(sellerId, registryEntryId);
        return ResponseEntity.noContent().build();
    }

    /**
     * 201 when at least one placemark was registered, 400 NO_PLACEMARK_IMPORTED when none could be (D111/D113).
     * Rejected placemarks are always listed by name.
     */
    @PostMapping(consumes = {KML, MediaType.APPLICATION_XML_VALUE})
    public ResponseEntity<PlotImportResult> importKml(
            @RequestHeader("Idempotency-Key") String idempotencyKey,
            @RequestParam Province declaredProvince,
            InputStream body,
            @AuthenticationPrincipal String sellerId) throws IOException {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(importPlotsFromKmlUseCase.execute(sellerId, idempotencyKey, readLimited(body), declaredProvince));
    }

    /**
     * uploadCadastralExtract (UC10, D104): the raw JPG/PNG/PDF body, at most 10 MiB, streamed to file-service.
     * Content-Type, Content-Length and Idempotency-Key are checked by the use case, so a missing one is the
     * contract's 400 VALIDATION_ERROR rather than Spring's 415.
     */
    @PostMapping("/{registryEntryId}/cadastral-extract")
    public ResponseEntity<PlotFileAccepted> uploadCadastralExtract(
            @PathVariable String registryEntryId,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            @RequestHeader(value = HttpHeaders.CONTENT_TYPE, required = false) String contentType,
            HttpServletRequest request,
            @AuthenticationPrincipal String sellerId) throws IOException {
        PlotFileAccepted accepted = uploadCadastralExtractUseCase.execute(new PlotFileUpload(registryEntryId, sellerId,
                idempotencyKey, contentType, request.getContentLengthLong(), request.getInputStream()));
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(accepted);
    }

    /**
     * submitFieldPhoto (UC11, D104): a raw JPEG taken at a HIGH_RISK or INCONCLUSIVE plot. Its EXIF is checked
     * before anything is stored; a refused photo is 422 with the reason and is recorded, not stored.
     */
    @PostMapping("/{registryEntryId}/field-photos")
    public ResponseEntity<PlotFileAccepted> submitFieldPhoto(
            @PathVariable String registryEntryId,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            @RequestHeader(value = HttpHeaders.CONTENT_TYPE, required = false) String contentType,
            HttpServletRequest request,
            @AuthenticationPrincipal String sellerId) throws IOException {
        PlotFileAccepted accepted = submitFieldPhotoUseCase.execute(new PlotFileUpload(registryEntryId, sellerId,
                idempotencyKey, contentType, request.getContentLengthLong(), request.getInputStream()));
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(accepted);
    }

    /** getMyPlot (#901): 404 for an unknown or deleted plot, 403 for another seller's. */
    @GetMapping("/{registryEntryId}")
    public ResponseEntity<MyPlotDetail> getMyPlot(@PathVariable String registryEntryId,
                                                  @AuthenticationPrincipal String sellerId) {
        return ResponseEntity.ok(getMyPlotUseCase.execute(sellerId, registryEntryId));
    }

    /** listMyPlotFiles (#901): every cadastral extract and field photo of the plot, newest first. */
    @GetMapping("/{registryEntryId}/files")
    public ResponseEntity<List<PlotFileRow>> listMyPlotFiles(@PathVariable String registryEntryId,
                                                             @AuthenticationPrincipal String sellerId) {
        return ResponseEntity.ok(listMyPlotFilesUseCase.execute(sellerId, registryEntryId));
    }

    /** downloadMyPlotFile (#901): a READY file of the seller's own plot. */
    @GetMapping("/{registryEntryId}/files/{fileId}")
    public ResponseEntity<InputStreamResource> downloadMyPlotFile(@PathVariable String registryEntryId,
                                                                  @PathVariable String fileId,
                                                                  @AuthenticationPrincipal String sellerId) {
        return PlotFileResponses.file(downloadMyPlotFileUseCase.execute(sellerId, registryEntryId, fileId));
    }

    /** previewPlotImport (#901): what registerPlot would do with each placemark of the KML, nothing saved. */
    @PostMapping(path = "/import-preview", consumes = {KML, MediaType.APPLICATION_XML_VALUE})
    public ResponseEntity<PlotImportPreview> previewPlotImport(@RequestParam Province declaredProvince,
                                                               InputStream body,
                                                               @AuthenticationPrincipal String sellerId)
            throws IOException {
        return ResponseEntity.ok(previewPlotImportUseCase.execute(sellerId, readLimited(body), declaredProvince));
    }

    // read at most MAX_KML_BYTES + 1 so an oversized upload is refused without buffering all of it
    private static byte[] readLimited(InputStream body) throws IOException {
        byte[] bytes = body.readNBytes(MAX_KML_BYTES + 1);
        if (bytes.length > MAX_KML_BYTES) {
            throw new IllegalArgumentException("KML file is larger than 5 MB; split it into several imports");
        }
        return bytes;
    }
}
