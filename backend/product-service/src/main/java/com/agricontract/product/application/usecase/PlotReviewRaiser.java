package com.agricontract.product.application.usecase;

import com.agricontract.product.application.port.TransactionRunner;
import com.agricontract.product.domain.model.PlotReview;
import com.agricontract.product.domain.model.vo.PlotReviewFindings;
import com.agricontract.product.domain.model.vo.PlotReviewId;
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

    void raise(RegistryEntryId registryEntryId, PlotReviewFindings findings) {
        if (findings.isEmpty()) {
            return;
        }
        transactionRunner.inTransaction(() -> {
            plotRegistryRepository.lockForReview(registryEntryId);
            Optional<PlotReview> open = plotReviewRepository.findOpenFor(registryEntryId);
            PlotReview review;
            if (open.isPresent()) {
                review = open.get();
                review.addFindings(findings);
            } else {
                review = PlotReview.open(new PlotReviewId(UUID.randomUUID().toString()), registryEntryId, findings,
                        clock.instant());
            }
            plotReviewRepository.save(review);
            log.info("event=plot_review_raised reviewId={} plotId={} reasons={} new={}", review.getReviewId().value(),
                    registryEntryId.value(), findings.reasons(), open.isEmpty());
        });
    }

    /**
     * A re-imported plot with a new shape: its open review follows the new shape's cross-seller findings
     * ({@link PlotReview#plotReshaped}); without an open review, new findings open one as for a new plot.
     */
    void plotReshaped(RegistryEntryId registryEntryId, PlotReviewFindings current) {
        transactionRunner.inTransaction(() -> {
            plotRegistryRepository.lockForReview(registryEntryId);
            Optional<PlotReview> open = plotReviewRepository.findOpenFor(registryEntryId);
            if (open.isEmpty()) {
                if (!current.isEmpty()) {
                    PlotReview review = PlotReview.open(new PlotReviewId(UUID.randomUUID().toString()),
                            registryEntryId, current, clock.instant());
                    plotReviewRepository.save(review);
                    log.info("event=plot_review_raised reviewId={} plotId={} reasons={} new=true",
                            review.getReviewId().value(), registryEntryId.value(), current.reasons());
                }
                return;
            }
            PlotReview review = open.get();
            review.plotReshaped(current);
            plotReviewRepository.save(review);
            log.info("event=plot_review_reshaped reviewId={} plotId={} reasons={} overlaps={}",
                    review.getReviewId().value(), registryEntryId.value(), review.getReasons(),
                    review.getOverlaps().size());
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
