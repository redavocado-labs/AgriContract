package com.agricontract.product.application.usecase;

import com.agricontract.product.application.dto.DecidePlotReviewRequest;
import com.agricontract.product.application.dto.PlotReviewDetail;
import com.agricontract.product.application.port.PlotEvidenceRequestPublisher;
import com.agricontract.product.application.port.TransactionRunner;
import com.agricontract.product.application.port.UserContactPort;
import com.agricontract.product.common.exception.EmailNotVerifiedException;
import com.agricontract.product.common.exception.IdempotencyKeyReusedException;
import com.agricontract.product.common.exception.PlotReviewClosedException;
import com.agricontract.product.common.exception.PlotReviewNotFoundException;
import com.agricontract.product.common.exception.UserProfileNotFoundException;
import com.agricontract.product.common.exception.UserServiceUnavailableException;
import com.agricontract.product.common.exception.WriteConflictException;
import com.agricontract.product.domain.model.PlotRegistryEntry;
import com.agricontract.product.domain.model.PlotReview;
import com.agricontract.product.domain.model.PlotReviewClosed;
import com.agricontract.product.domain.model.vo.PlotReviewDecision;
import com.agricontract.product.domain.model.vo.PlotReviewDecisionType;
import com.agricontract.product.domain.model.vo.PlotReviewId;
import com.agricontract.product.domain.repository.PlotRegistryRepository;
import com.agricontract.product.domain.repository.PlotReviewRepository;
import com.agricontract.product.domain.repository.PlotReviewRepository.DecisionKey;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;

/**
 * The seller's email for REQUEST_EVIDENCE is read from user-service before the transaction, so no remote call holds
 * the review lock; the decision, its key and the mail command then commit together.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class DecidePlotReviewUseCaseImpl implements DecidePlotReviewUseCase {

    static final int MAX_KEY_LENGTH = 255;

    private final PlotReviewRepository plotReviewRepository;
    private final PlotRegistryRepository plotRegistryRepository;
    private final UserContactPort userContactPort;
    private final PlotEvidenceRequestPublisher evidenceRequestPublisher;
    private final PlotReviewViews views;
    private final TransactionRunner transactionRunner;
    private final Clock clock;

    @Override
    public PlotReviewDetail execute(String reviewId, String operatorId, String idempotencyKey,
                                    DecidePlotReviewRequest request) {
        if (idempotencyKey == null || idempotencyKey.isBlank() || idempotencyKey.length() > MAX_KEY_LENGTH) {
            throw new IllegalArgumentException("Idempotency-Key must be 1 to " + MAX_KEY_LENGTH + " characters");
        }
        PlotReviewId id = new PlotReviewId(reviewId);
        String fingerprint = fingerprint(reviewId, request);

        Optional<PlotReviewDetail> replayed = replayOf(operatorId, idempotencyKey, id, fingerprint);
        if (replayed.isPresent()) {
            return replayed.get();
        }
        PlotReview current = plotReviewRepository.findById(id)
                .orElseThrow(() -> new PlotReviewNotFoundException(reviewId));
        PlotRegistryEntry plot = plotOf(current);
        String recipientEmail = request.decision() == PlotReviewDecisionType.REQUEST_EVIDENCE
                && current.getStatus().isOpen() ? emailOf(plot.getSellerId()) : null;

        try {
            return transactionRunner.inTransaction(
                    () -> decideLocked(id, operatorId, idempotencyKey, fingerprint, request, recipientEmail));
        } catch (WriteConflictException e) {
            // a concurrent request with the same key committed first; this one changed nothing
            return replayOf(operatorId, idempotencyKey, id, fingerprint).orElseThrow(() -> e);
        }
    }

    private String emailOf(String sellerId) {
        try {
            return userContactPort.getEmail(sellerId);
        } catch (UserProfileNotFoundException | EmailNotVerifiedException e) {
            // the seller's state, not the calling operator's
            throw new UserServiceUnavailableException("No verified email for seller " + sellerId, e);
        }
    }

    private PlotReviewDetail decideLocked(PlotReviewId id, String operatorId, String idempotencyKey,
                                          String fingerprint, DecidePlotReviewRequest request,
                                          String recipientEmail) {
        PlotReview review = plotReviewRepository.lockById(id)
                .orElseThrow(() -> new PlotReviewNotFoundException(id.value()));
        Optional<PlotReviewDetail> replayed = replayOf(operatorId, idempotencyKey, id, fingerprint);
        if (replayed.isPresent()) {
            return replayed.get();
        }
        PlotReviewDecision decision;
        try {
            decision = review.decide(request.decision(), request.note(), operatorId, clock.instant());
        } catch (PlotReviewClosed closed) {
            throw new PlotReviewClosedException(closed.getReviewId(), closed.getStatus().name());
        }
        plotReviewRepository.save(review);
        plotReviewRepository.recordDecision(id, decision, idempotencyKey, fingerprint);
        if (decision.decision() == PlotReviewDecisionType.REQUEST_EVIDENCE) {
            if (recipientEmail == null) {
                // only when the review was closed at the pre-read and reopened since, which a closed review cannot be
                throw new IllegalStateException("No seller email resolved for review " + id.value());
            }
            evidenceRequestPublisher.evidenceRequested(review, plotOf(review), recipientEmail, decision);
        }
        log.info("event=plot_review_decided reviewId={} decision={} status={} operatorId={}", id.value(),
                decision.decision(), review.getStatus(), operatorId);
        return views.detail(review);
    }

    /**
     * A decision this Operator already made with this key: the review as it is now, with no second change. The same
     * key for another review or another body is 409.
     */
    private Optional<PlotReviewDetail> replayOf(String operatorId, String idempotencyKey, PlotReviewId id,
                                                String fingerprint) {
        Optional<DecisionKey> applied = plotReviewRepository.findDecisionKey(operatorId, idempotencyKey);
        if (applied.isEmpty()) {
            return Optional.empty();
        }
        if (!applied.get().reviewId().equals(id) || !applied.get().requestFingerprint().equals(fingerprint)) {
            throw new IdempotencyKeyReusedException();
        }
        return Optional.of(views.detail(plotReviewRepository.findById(id)
                .orElseThrow(() -> new PlotReviewNotFoundException(id.value()))));
    }

    private PlotRegistryEntry plotOf(PlotReview review) {
        return plotRegistryRepository.findAllById(List.of(review.getRegistryEntryId())).stream().findFirst()
                .orElseThrow(() -> new IllegalStateException("Plot " + review.getRegistryEntryId().value()
                        + " of review " + review.getReviewId().value() + " not found"));
    }

    static String fingerprint(String reviewId, DecidePlotReviewRequest request) {
        String canonical = reviewId + "\n" + request.decision() + "\n" + request.note();
        try {
            return HexFormat.of().formatHex(
                    MessageDigest.getInstance("SHA-256").digest(canonical.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 not available", e);
        }
    }
}
