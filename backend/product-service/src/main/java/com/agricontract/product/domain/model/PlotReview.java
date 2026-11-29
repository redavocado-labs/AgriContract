package com.agricontract.product.domain.model;

import com.agricontract.product.domain.model.vo.PlotOverlap;
import com.agricontract.product.domain.model.vo.PlotReviewDecision;
import com.agricontract.product.domain.model.vo.PlotReviewDecisionType;
import com.agricontract.product.domain.model.vo.PlotReviewFindings;
import com.agricontract.product.domain.model.vo.PlotReviewId;
import com.agricontract.product.domain.model.vo.PlotReviewReason;
import com.agricontract.product.domain.model.vo.PlotReviewStatus;
import com.agricontract.product.domain.model.vo.RegistryEntryId;
import lombok.Getter;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Aggregate Root — the UC12 review of one plot (design §2.3c, D104).
 * OPEN ⇄ NEEDS_EVIDENCE while open; ACCEPTED and RISK_CONFIRMED are final. A plot has at most one open review: new
 * findings are added to it. The outcome is a label for buyers only; it never blocks the plot or a listing.
 */
@Getter
public class PlotReview {

    public static final int MAX_NOTE_LENGTH = 1000;

    private PlotReviewId reviewId;
    private RegistryEntryId registryEntryId;
    private PlotReviewStatus status;
    private Set<PlotReviewReason> reasons;
    // keyed by the other plot; a later check of the same pair replaces the percentage
    private Map<RegistryEntryId, PlotOverlap> overlaps;
    // oldest first
    private List<PlotReviewDecision> decisions;
    private Instant openedAt;
    private long version;

    private PlotReview() {
    }

    public static PlotReview open(PlotReviewId reviewId, RegistryEntryId registryEntryId, PlotReviewFindings findings,
                                  Instant now) {
        if (reviewId == null) throw new IllegalArgumentException("reviewId must not be null");
        if (registryEntryId == null) throw new IllegalArgumentException("registryEntryId must not be null");
        if (findings == null || findings.isEmpty()) throw new IllegalArgumentException("A review needs a reason");
        if (now == null) throw new IllegalArgumentException("now must not be null");
        PlotReview review = new PlotReview();
        review.reviewId = reviewId;
        review.registryEntryId = registryEntryId;
        review.status = PlotReviewStatus.OPEN;
        review.reasons = EnumSet.noneOf(PlotReviewReason.class);
        review.overlaps = new LinkedHashMap<>();
        review.decisions = new ArrayList<>();
        review.openedAt = now;
        review.add(findings);
        return review;
    }

    public static PlotReview reconstruct(PlotReviewId reviewId, RegistryEntryId registryEntryId,
                                         PlotReviewStatus status, Set<PlotReviewReason> reasons,
                                         List<PlotOverlap> overlaps, List<PlotReviewDecision> decisions,
                                         Instant openedAt, long version) {
        PlotReview review = new PlotReview();
        review.reviewId = reviewId;
        review.registryEntryId = registryEntryId;
        review.status = status;
        review.reasons = reasons.isEmpty() ? EnumSet.noneOf(PlotReviewReason.class) : EnumSet.copyOf(reasons);
        review.overlaps = new LinkedHashMap<>();
        overlaps.forEach(o -> review.overlaps.put(o.otherRegistryEntryId(), o));
        review.decisions = new ArrayList<>(decisions);
        review.openedAt = openedAt;
        review.version = version;
        return review;
    }

    /** Adds the reasons and overlaps of a later check to this open review; its status does not change. */
    public void addFindings(PlotReviewFindings findings) {
        if (findings == null || findings.isEmpty()) throw new IllegalArgumentException("findings must not be empty");
        if (!status.isOpen()) {
            throw new IllegalStateException("Review " + reviewId.value() + " is " + status + "; open a new one");
        }
        add(findings);
    }

    /**
     * The plot's shape changed (re-import with a new geometry): the overlaps of the old shape no longer exist, so the
     * open review takes the cross-seller findings of the new shape instead (decided by Cường, 29/11).
     * <ul>
     *   <li>new overlaps → they replace the old ones, and OVERLAP/DUPLICATE are the new shape's;</li>
     *   <li>no overlap any more → the overlap list is emptied but the reasons stay, since a review always has at least
     *   one (contract minItems 1); the Operator sees there is no current overlap and concludes;</li>
     *   <li>FOREST_RISK is not a cross-seller finding and stays as it is.</li>
     * </ul>
     *
     * @param current the OVERLAP/DUPLICATE findings of the new shape (possibly none)
     */
    public void plotReshaped(PlotReviewFindings current) {
        if (current == null) throw new IllegalArgumentException("current must not be null");
        if (!status.isOpen()) {
            throw new IllegalStateException("Review " + reviewId.value() + " is " + status + "; open a new one");
        }
        overlaps.clear();
        current.overlaps().forEach(o -> overlaps.put(o.otherRegistryEntryId(), o));
        if (!current.isEmpty()) {
            reasons.removeAll(EnumSet.of(PlotReviewReason.OVERLAP, PlotReviewReason.DUPLICATE));
            reasons.addAll(current.reasons());
        }
    }

    /**
     * The Operator's decision; {@code note} is required for every decision. REQUEST_EVIDENCE keeps the review open
     * as NEEDS_EVIDENCE and may be repeated; ACCEPT and CONFIRM_RISK close it.
     *
     * @throws PlotReviewClosed when the review is already ACCEPTED or RISK_CONFIRMED
     */
    public PlotReviewDecision decide(PlotReviewDecisionType decision, String note, String operatorId, Instant now) {
        if (decision == null) throw new IllegalArgumentException("decision must not be null");
        if (note == null || note.isBlank()) throw new IllegalArgumentException("note must not be blank");
        if (note.length() > MAX_NOTE_LENGTH) {
            throw new IllegalArgumentException("note must be at most " + MAX_NOTE_LENGTH + " characters");
        }
        if (operatorId == null || operatorId.isBlank()) throw new IllegalArgumentException("operatorId is required");
        if (now == null) throw new IllegalArgumentException("now must not be null");
        if (!status.isOpen()) {
            throw new PlotReviewClosed(reviewId.value(), status);
        }
        status = switch (decision) {
            case ACCEPT -> PlotReviewStatus.ACCEPTED;
            case CONFIRM_RISK -> PlotReviewStatus.RISK_CONFIRMED;
            case REQUEST_EVIDENCE -> PlotReviewStatus.NEEDS_EVIDENCE;
        };
        PlotReviewDecision made = new PlotReviewDecision(decision, note, operatorId, now);
        decisions.add(made);
        return made;
    }

    /**
     * The seller sent new evidence for the plot (a cadastral extract, UC10, or a field photo, UC11): a review that
     * was waiting for it goes back to the Operator.
     *
     * @return whether the review moved back to OPEN
     */
    public boolean evidenceSubmitted() {
        if (status != PlotReviewStatus.NEEDS_EVIDENCE) {
            return false;
        }
        status = PlotReviewStatus.OPEN;
        return true;
    }

    public Set<PlotReviewReason> getReasons() {
        return Collections.unmodifiableSet(reasons);
    }

    /** Largest overlap first, then by the other plot's id. */
    public List<PlotOverlap> getOverlaps() {
        return overlaps.values().stream()
                .sorted(Comparator.comparing(PlotOverlap::overlapPercent).reversed()
                        .thenComparing(o -> o.otherRegistryEntryId().value()))
                .toList();
    }

    public List<PlotReviewDecision> getDecisions() {
        return List.copyOf(decisions);
    }

    /** The largest overlap with another seller's plot; empty without OVERLAP/DUPLICATE. */
    public Optional<BigDecimal> largestOverlapPercent() {
        return getOverlaps().stream().findFirst().map(PlotOverlap::overlapPercent);
    }

    public Optional<PlotReviewDecision> lastDecision() {
        return decisions.isEmpty() ? Optional.empty() : Optional.of(decisions.get(decisions.size() - 1));
    }

    private void add(PlotReviewFindings findings) {
        reasons.addAll(findings.reasons());
        findings.overlaps().forEach(o -> overlaps.put(o.otherRegistryEntryId(), o));
    }
}
