package com.agricontract.product.infrastructure.web;

import com.agricontract.product.application.dto.DecidePlotReviewRequest;
import com.agricontract.product.application.dto.PlotReviewDetail;
import com.agricontract.product.application.dto.PlotReviewPage;
import com.agricontract.product.application.dto.PlotReviewPageRequest;
import com.agricontract.product.application.usecase.DecidePlotReviewUseCase;
import com.agricontract.product.application.usecase.DownloadPlotReviewFileUseCase;
import com.agricontract.product.application.usecase.GetPlotReviewUseCase;
import com.agricontract.product.application.usecase.ListPlotReviewsUseCase;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.InputStreamResource;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

/**
 * UC12 Operator review of plots (supplementary contract listPlotReviews, getPlotReview, decidePlotReview; D104).
 * OPERATOR only, no ADMIN fallback (data-governance §5.4). The Operator id is the authenticated principal.
 */
@RestController
@RequestMapping("/api/v1/admin/plot-reviews")
@RequiredArgsConstructor
@PreAuthorize("hasRole('OPERATOR')")
public class AdminPlotReviewController {

    private final ListPlotReviewsUseCase listPlotReviewsUseCase;
    private final GetPlotReviewUseCase getPlotReviewUseCase;
    private final DecidePlotReviewUseCase decidePlotReviewUseCase;
    private final DownloadPlotReviewFileUseCase downloadPlotReviewFileUseCase;

    /** Default status OPEN and NEEDS_EVIDENCE, oldest opened first; {@code status=OPEN,ACCEPTED} filters. */
    @GetMapping
    public ResponseEntity<PlotReviewPage> list(@ModelAttribute @Valid PlotReviewPageRequest request) {
        return ResponseEntity.ok(listPlotReviewsUseCase.execute(request.statuses(), request.getReason(),
                request.getQ(), request.toPageQuery()));
    }

    @GetMapping("/{reviewId}")
    public ResponseEntity<PlotReviewDetail> get(@PathVariable String reviewId) {
        return ResponseEntity.ok(getPlotReviewUseCase.execute(reviewId));
    }

    @PostMapping("/{reviewId}/decision")
    public ResponseEntity<PlotReviewDetail> decide(
            @PathVariable String reviewId,
            @RequestHeader("Idempotency-Key") String idempotencyKey,
            @RequestBody @Valid DecidePlotReviewRequest request,
            @AuthenticationPrincipal String operatorId) {
        return ResponseEntity.ok(decidePlotReviewUseCase.execute(reviewId, operatorId, idempotencyKey, request));
    }

    /** downloadPlotReviewFile (#901): a READY file of the reviewed plot; files of other plots are 404. */
    @GetMapping("/{reviewId}/files/{fileId}")
    public ResponseEntity<InputStreamResource> downloadFile(@PathVariable String reviewId,
                                                            @PathVariable String fileId) {
        return PlotFileResponses.file(downloadPlotReviewFileUseCase.execute(reviewId, fileId));
    }
}
