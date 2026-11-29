package com.agricontract.product.application.usecase;

import com.agricontract.product.application.port.TransactionRunner;
import com.agricontract.product.domain.model.PlotRegistryEntry;
import com.agricontract.product.domain.model.PlotReview;
import com.agricontract.product.domain.model.vo.PlotReviewFindings;
import com.agricontract.product.domain.model.vo.PlotReviewId;
import com.agricontract.product.domain.model.vo.PlotShape;
import com.agricontract.product.domain.model.vo.RegistryEntryId;
import com.agricontract.product.domain.repository.PlotRegistryRepository;
import com.agricontract.product.domain.repository.PlotReviewRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.util.Optional;
import java.util.UUID;

/**
 * Opens the UC12 review of a plot, or adds new findings to its open one (design §2.3c, D104). The plot row is locked
 * first, so the registration and the forest job checking the same plot at once never open two reviews. Joins the
 * caller's transaction when there is one.
 */
@Slf4j
@Component
@RequiredArgsConstructor
class PlotReviewRaiser {

    private final PlotReviewRepository plotReviewRepository;
    private final PlotRegistryRepository plotRegistryRepository;
    private final TransactionRunner transactionRunner;
    private final Clock clock;

    /**
     * @param checked the shape the findings were computed on (D113: hash, and the declared area of a POINT). When the
     *                plot no longer has that shape under the lock, the findings are stale and change nothing: they
     *                neither open nor extend a review.
     */
    void raise(RegistryEntryId registryEntryId, PlotShape checked, PlotReviewFindings findings) {
        if (findings.isEmpty()) {
            return;
        }
        transactionRunner.inTransaction(() -> {
            PlotRegistryEntry plot = plotRegistryRepository.lockById(registryEntryId)
                    .orElseThrow(() -> new IllegalStateException("Plot " + registryEntryId.value() + " not found"));
            if (plot.isDeleted()) {
                // deleted after its check started: a deleted plot is no longer compared or reviewed (D113)
                log.info("event=plot_review_skipped_deleted plotId={} reasons={}", registryEntryId.value(),
                        findings.reasons());
                return;
            }
            if (!plot.shape().equals(checked)) {
                // the plot was edited after its check started: the findings belong to a shape it no longer has
                log.info("event=plot_review_skipped_stale plotId={} reasons={}", registryEntryId.value(),
                        findings.reasons());
                return;
            }
            Optional<PlotReview> open = plotReviewRepository.findOpenFor(registryEntryId);
            PlotReview review;
            if (open.isPresent()) {
                review = open.get();
                review.addFindings(findings);
            } else {
                // on the plot's shape now; it cannot change while the review is open (D111/D113)
                review = PlotReview.open(new PlotReviewId(UUID.randomUUID().toString()), registryEntryId,
                        plot.shape(), findings, clock.instant());
            }
            plotReviewRepository.save(review);
            log.info("event=plot_review_raised reviewId={} plotId={} reasons={} new={}", review.getReviewId().value(),
                    registryEntryId.value(), findings.reasons(), open.isEmpty());
        });
    }

    /**
     * New evidence on the plot (UC10 cadastral extract, UC11 field photo): a review waiting for it goes back to OPEN.
     *
     * @return whether a review moved back to OPEN
     */
    boolean evidenceSubmitted(RegistryEntryId registryEntryId) {
        return transactionRunner.inTransaction(() -> {
            plotRegistryRepository.lockForReview(registryEntryId);
            Optional<PlotReview> open = plotReviewRepository.findOpenFor(registryEntryId);
            if (open.isEmpty() || !open.get().evidenceSubmitted()) {
                return false;
            }
            plotReviewRepository.save(open.get());
            log.info("event=plot_review_reopened reviewId={} plotId={}", open.get().getReviewId().value(),
                    registryEntryId.value());
            return true;
        });
    }
}
