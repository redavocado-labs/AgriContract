package com.agricontract.contract.domain.model.milestone;

import com.agricontract.contract.domain.model.terms.MilestoneTerm;
import com.agricontract.contract.domain.model.terms.VndAmount;

import com.agricontract.contract.domain.exception.ContractConflictException;
import com.agricontract.contract.domain.model.consent.SignerRole;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Objects;

/**
 * One delivery batch of an ACTIVE contract (milestone-escrow design §2.2): its own aggregate, loaded and saved on its
 * own, never as a child of Contract. Created for every MilestoneTerm when the contract becomes ACTIVE.
 *
 * <p>Funding (D63, D64): on {@code fundingScheduledDate} contract-service fixes {@code batchAmount} and asks escrow to
 * lock it ({@link #requestFunding}). Each milestone follows its own date and never waits for the previous one.
 * The milestone stays CREATED until escrow reports the lock ({@link #recordFunded}); only then does the seller's
 * delivery obligation start, and a late lock moves the deadline by {@code fundingDelayBusinessDays}.
 */
public final class Milestone {
    public static final int MAX_FAILURE_REASON = 500;

    private final String milestoneId;
    private final String contractId;
    private final int milestoneIndex;
    private final BigDecimal committedQuantity;
    private final LocalDate expectedDeliveryDate;
    private final int graceDays;
    private final LocalDate fundingScheduledDate;
    private MilestoneStatus status;
    private FundingStatus fundingStatus;
    private VndAmount effectiveUnitPrice;
    private VndAmount batchAmount;
    private Instant fundingRequestedAt;
    private Instant fundingLockedAt;
    private int fundingDelayBusinessDays;
    private String lastFundingFailureReason;
    private SellerWeighing sellerWeighing;
    private BuyerReceipt buyerReceipt;
    private MilestoneSettlement settlement;
    private MilestoneFlag flag;
    /** D127: business days the force majeure reviews paused the delivery deadline for, added to it. */
    private int forceMajeureDelayBusinessDays;
    /** D127: what the seller still owes after an approved partial force majeure claim, null when none. */
    private BigDecimal forceMajeureCommittedQuantity;

    private Milestone(String milestoneId, String contractId, int milestoneIndex, BigDecimal committedQuantity,
                      LocalDate expectedDeliveryDate, int graceDays, LocalDate fundingScheduledDate,
                      MilestoneStatus status, FundingStatus fundingStatus, VndAmount effectiveUnitPrice,
                      VndAmount batchAmount, Instant fundingRequestedAt, Instant fundingLockedAt,
                      int fundingDelayBusinessDays, String lastFundingFailureReason,
                      SellerWeighing sellerWeighing, BuyerReceipt buyerReceipt,
                      MilestoneSettlement settlement, MilestoneFlag flag) {
        this.flag = flag;
        this.milestoneId = milestoneId;
        this.contractId = contractId;
        this.milestoneIndex = milestoneIndex;
        this.committedQuantity = committedQuantity;
        this.expectedDeliveryDate = expectedDeliveryDate;
        this.graceDays = graceDays;
        this.fundingScheduledDate = fundingScheduledDate;
        this.status = status;
        this.fundingStatus = fundingStatus;
        this.effectiveUnitPrice = effectiveUnitPrice;
        this.batchAmount = batchAmount;
        this.fundingRequestedAt = fundingRequestedAt;
        this.fundingLockedAt = fundingLockedAt;
        this.fundingDelayBusinessDays = fundingDelayBusinessDays;
        this.lastFundingFailureReason = lastFundingFailureReason;
        this.sellerWeighing = sellerWeighing;
        this.buyerReceipt = buyerReceipt;
        this.settlement = settlement;
    }

    /**
     * A new milestone of a contract that just became ACTIVE, from its signed term. fundingScheduledDate is computed by
     * the caller on the Vietnam calendar: expectedDeliveryDate minus fundingLeadBusinessDays business days.
     */
    public static Milestone plan(String milestoneId, String contractId, MilestoneTerm term,
                                 LocalDate fundingScheduledDate) {
        Objects.requireNonNull(milestoneId, "milestoneId");
        Objects.requireNonNull(contractId, "contractId");
        Objects.requireNonNull(term, "term");
        Objects.requireNonNull(fundingScheduledDate, "fundingScheduledDate");
        if (!fundingScheduledDate.isBefore(term.expectedDeliveryDate())) {
            throw new IllegalArgumentException("fundingScheduledDate must be before expectedDeliveryDate");
        }
        return new Milestone(milestoneId, contractId, term.milestoneIndex(), term.committedQuantity(),
                term.expectedDeliveryDate(), term.graceDays(), fundingScheduledDate, MilestoneStatus.CREATED,
                FundingStatus.NOT_REQUESTED, null, null, null, null, 0, null, null, null, null, null);
    }

    public static Milestone reconstitute(String milestoneId, String contractId, int milestoneIndex,
                                         BigDecimal committedQuantity, LocalDate expectedDeliveryDate, int graceDays,
                                         LocalDate fundingScheduledDate, MilestoneStatus status,
                                         FundingStatus fundingStatus, VndAmount effectiveUnitPrice,
                                         VndAmount batchAmount, Instant fundingRequestedAt, Instant fundingLockedAt,
                                         int fundingDelayBusinessDays, String lastFundingFailureReason,
                                         SellerWeighing sellerWeighing, BuyerReceipt buyerReceipt,
                                         MilestoneSettlement settlement) {
        return reconstitute(milestoneId, contractId, milestoneIndex, committedQuantity, expectedDeliveryDate,
                graceDays, fundingScheduledDate, status, fundingStatus, effectiveUnitPrice, batchAmount,
                fundingRequestedAt, fundingLockedAt, fundingDelayBusinessDays, lastFundingFailureReason,
                sellerWeighing, buyerReceipt, settlement, null);
    }

    public static Milestone reconstitute(String milestoneId, String contractId, int milestoneIndex,
                                         BigDecimal committedQuantity, LocalDate expectedDeliveryDate, int graceDays,
                                         LocalDate fundingScheduledDate, MilestoneStatus status,
                                         FundingStatus fundingStatus, VndAmount effectiveUnitPrice,
                                         VndAmount batchAmount, Instant fundingRequestedAt, Instant fundingLockedAt,
                                         int fundingDelayBusinessDays, String lastFundingFailureReason,
                                         SellerWeighing sellerWeighing, BuyerReceipt buyerReceipt,
                                         MilestoneSettlement settlement, MilestoneFlag flag) {
        return new Milestone(milestoneId, contractId, milestoneIndex, committedQuantity, expectedDeliveryDate,
                graceDays, fundingScheduledDate, status, fundingStatus, effectiveUnitPrice, batchAmount,
                fundingRequestedAt, fundingLockedAt, fundingDelayBusinessDays, lastFundingFailureReason,
                sellerWeighing, buyerReceipt, settlement, flag);
    }

    /**
     * D127: the force majeure state a repository reads back with the row (the delay the reviews added to the delivery
     * deadline and the committed quantity an approved partial claim set). Not a transition.
     */
    public Milestone withForceMajeureState(int delayBusinessDays, BigDecimal committedAfterForceMajeure) {
        if (delayBusinessDays < 0) {
            throw new IllegalArgumentException("delayBusinessDays must not be negative");
        }
        this.forceMajeureDelayBusinessDays = delayBusinessDays;
        this.forceMajeureCommittedQuantity = committedAfterForceMajeure == null ? null
                : committedAfterForceMajeure.stripTrailingZeros();
        return this;
    }

    /**
     * True from fundingScheduledDate on (ICT date), while funding has not been requested. D127: a milestone a force
     * majeure decision already ended is never funded.
     */
    public boolean isFundingDue(LocalDate today) {
        return status != MilestoneStatus.SETTLED && fundingStatus == FundingStatus.NOT_REQUESTED
                && !today.isBefore(fundingScheduledDate);
    }

    /**
     * D127 (#244): the seller files a force majeure claim. Allowed on a CREATED, IN_PROGRESS or SELLER_WEIGHED
     * milestone (409 MILESTONE_ACTION_NOT_ALLOWED from BUYER_RECEIVED on: the goods were delivered, BF-04 applies).
     * The milestone waits in FORCE_MAJEURE_PENDING_REVIEW; the state it had is returned for the claim to keep. Funding
     * stays on its schedule (D127 point 6).
     */
    public MilestoneStatus claimForceMajeure() {
        if (status != MilestoneStatus.CREATED && status != MilestoneStatus.IN_PROGRESS
                && status != MilestoneStatus.SELLER_WEIGHED) {
            throw new ContractConflictException(ContractConflictException.MILESTONE_ACTION_NOT_ALLOWED,
                    "Force majeure is claimed on a CREATED, IN_PROGRESS or SELLER_WEIGHED milestone (" + status
                            + ").");
        }
        MilestoneStatus previous = status;
        this.status = MilestoneStatus.FORCE_MAJEURE_PENDING_REVIEW;
        return previous;
    }

    /**
     * D127: a final rejection, or a final approval with something left to deliver. FORCE_MAJEURE_PENDING_REVIEW goes
     * back to the state the milestone had (IN_PROGRESS for one that was CREATED and got its lock meanwhile), the review
     * time is added to the delivery deadline, and an approval with {@code newCommittedQuantity} sets what the seller
     * still owes (null keeps it).
     */
    public void resumeAfterForceMajeure(MilestoneStatus previous, int pausedBusinessDays,
                                        BigDecimal newCommittedQuantity) {
        Objects.requireNonNull(previous, "previous");
        requireForceMajeurePending();
        if (pausedBusinessDays < 0) {
            throw new IllegalArgumentException("pausedBusinessDays must not be negative");
        }
        if (newCommittedQuantity != null && (newCommittedQuantity.signum() <= 0
                || newCommittedQuantity.compareTo(committedQuantity) > 0)) {
            throw new IllegalArgumentException("the new committed quantity must be above 0 and at most the original");
        }
        this.status = previous == MilestoneStatus.CREATED && fundingStatus == FundingStatus.LOCKED
                ? MilestoneStatus.IN_PROGRESS : previous;
        this.forceMajeureDelayBusinessDays += pausedBusinessDays;
        if (newCommittedQuantity != null) {
            this.forceMajeureCommittedQuantity = newCommittedQuantity.stripTrailingZeros();
        }
    }

    /**
     * D127: a final approval with nothing left to deliver. The milestone is SETTLED with nothing paid to the seller:
     * the locked batch, if any, goes back to the buyer. A lock still in flight (FUNDING_PENDING) cannot be settled yet.
     */
    public MilestoneSettlement settleByForceMajeure(Instant settledAt) {
        Objects.requireNonNull(settledAt, "settledAt");
        requireForceMajeurePending();
        if (fundingStatus == FundingStatus.FUNDING_PENDING) {
            throw new InvalidMilestoneTransitionException("Milestone " + milestoneId
                    + " has a funding lock in flight; it settles once escrow answers");
        }
        VndAmount zero = new VndAmount(BigDecimal.ZERO);
        VndAmount refund = fundingStatus == FundingStatus.LOCKED ? batchAmount : zero;
        this.settlement = new MilestoneSettlement(SettlementPath.FORCE_MAJEURE, BigDecimal.ZERO, zero, refund,
                settledAt);
        this.status = MilestoneStatus.SETTLED;
        return settlement;
    }

    private void requireForceMajeurePending() {
        if (status != MilestoneStatus.FORCE_MAJEURE_PENDING_REVIEW) {
            throw new InvalidMilestoneTransitionException("Milestone " + milestoneId
                    + " has no force majeure claim under review (" + status + ")");
        }
    }

    /**
     * D123 rounding, reused by D127: every Vietnam business day the review touched is given back to the seller.
     */
    public static int businessDaysTouched(Instant from, Instant to,
                                          com.agricontract.calendar.VietnamBusinessDays calendar) {
        return FundingCure.businessDaysTouched(from, to.isBefore(from) ? from : to, calendar);
    }

    /** D127: what the seller owes for this milestone: the committed quantity, or less after a partial approval. */
    public BigDecimal deliverableQuantity() {
        return forceMajeureCommittedQuantity != null ? forceMajeureCommittedQuantity : committedQuantity;
    }

    public BigDecimal forceMajeureCommittedQuantity() {
        return forceMajeureCommittedQuantity;
    }

    public int forceMajeureDelayBusinessDays() {
        return forceMajeureDelayBusinessDays;
    }

    /**
     * Fixes batchAmount = committedQuantity × effectiveUnitPrice, rounded once to the whole đồng (D65), and moves to
     * FUNDING_PENDING. Called once; the caller writes milestone.funding_requested in the same transaction.
     */
    public VndAmount requestFunding(VndAmount unitPrice, Instant requestedAt) {
        Objects.requireNonNull(unitPrice, "unitPrice");
        Objects.requireNonNull(requestedAt, "requestedAt");
        if (fundingStatus != FundingStatus.NOT_REQUESTED) {
            throw new InvalidMilestoneTransitionException("Milestone " + milestoneId + " funding was already requested ("
                    + fundingStatus + ")");
        }
        VndAmount amount = VndAmount.ofDong(committedQuantity.multiply(unitPrice.value()));
        if (amount.value().signum() <= 0) {
            throw new InvalidMilestoneTransitionException("Milestone " + milestoneId + " batch amount rounds to 0 VND");
        }
        this.effectiveUnitPrice = unitPrice;
        this.batchAmount = amount;
        this.fundingRequestedAt = requestedAt;
        this.fundingStatus = FundingStatus.FUNDING_PENDING;
        return amount;
    }

    /**
     * escrow.milestone_funded: LOCKED, and CREATED becomes IN_PROGRESS. delayBusinessDays is counted by the caller
     * from fundingRequestedAt to lockedAt on the Vietnam calendar. Returns false for a milestone already LOCKED (a
     * repeated report). A lock after FUNDING_FAILED is accepted: escrow retried and the buyer paid.
     */
    public boolean recordFunded(Instant lockedAt, int delayBusinessDays) {
        Objects.requireNonNull(lockedAt, "lockedAt");
        if (fundingStatus == FundingStatus.LOCKED) {
            return false;
        }
        if (fundingStatus != FundingStatus.FUNDING_PENDING && fundingStatus != FundingStatus.FUNDING_FAILED) {
            throw new InvalidMilestoneTransitionException("Milestone " + milestoneId + " cannot be funded in "
                    + fundingStatus);
        }
        if (lockedAt.isBefore(fundingRequestedAt)) {
            throw new InvalidMilestoneTransitionException("Milestone " + milestoneId + " locked before it was requested");
        }
        if (delayBusinessDays < 0) {
            throw new IllegalArgumentException("delayBusinessDays must not be negative");
        }
        this.fundingStatus = FundingStatus.LOCKED;
        this.fundingLockedAt = lockedAt;
        this.fundingDelayBusinessDays = delayBusinessDays;
        if (status == MilestoneStatus.CREATED) {
            this.status = MilestoneStatus.IN_PROGRESS;
        }
        return true;
    }

    public void retryFailedFunding() {
        if (fundingStatus != FundingStatus.FUNDING_FAILED) {
            throw new InvalidMilestoneTransitionException("Milestone " + milestoneId + " has no failed funding lock");
        }
        fundingStatus = FundingStatus.FUNDING_PENDING;
    }

    /**
     * escrow.milestone_funding_failed: FUNDING_FAILED with the reason. Returns false when already FUNDING_FAILED. The
     * cure window is tracked separately from the funding status.
     */
    public boolean recordFundingFailed(String reason) {
        if (fundingStatus == FundingStatus.FUNDING_FAILED) {
            return false;
        }
        if (fundingStatus != FundingStatus.FUNDING_PENDING) {
            throw new InvalidMilestoneTransitionException("Milestone " + milestoneId + " funding cannot fail in "
                    + fundingStatus);
        }
        this.fundingStatus = FundingStatus.FUNDING_FAILED;
        this.lastFundingFailureReason = reason == null || reason.length() <= MAX_FAILURE_REASON ? reason
                : reason.substring(0, MAX_FAILURE_REASON);
        return true;
    }

    /**
     * Whose turn it is to upload weighing evidence (D71, design §3.2.1): the SELLER while IN_PROGRESS, or while
     * SELLER_WEIGHED inside the correction window (D75); the BUYER while SELLER_WEIGHED. Anything else is
     * MILESTONE_ACTION_NOT_ALLOWED.
     */
    public void requireEvidenceUploadTurn(SignerRole role, Instant now, Duration correctionWindow) {
        // D125 (#240): either party may also add files a breach report or a contest names: the buyer while the
        // delivery is due, both once the milestone is SETTLED (a late delivery, a shortfall, a wrongful rejection).
        // D127 (#244): the seller's force majeure evidence on any milestone a claim can be filed on, and either
        // party's contest evidence while a claim is under review.
        boolean allowed = status == MilestoneStatus.SETTLED || status == MilestoneStatus.FORCE_MAJEURE_PENDING_REVIEW
                || (role == SignerRole.SELLER
                ? status == MilestoneStatus.CREATED || status == MilestoneStatus.IN_PROGRESS
                        || status == MilestoneStatus.SELLER_WEIGHED
                : status == MilestoneStatus.SELLER_WEIGHED || status == MilestoneStatus.IN_PROGRESS);
        if (!allowed) {
            throw new ContractConflictException(ContractConflictException.MILESTONE_ACTION_NOT_ALLOWED,
                    "It is not your turn to upload evidence for this milestone (" + status + ").");
        }
    }

    /**
     * The seller declares the loaded weight (D72-D75). From IN_PROGRESS: SELLER_WEIGHED with declaration 1, whatever
     * the delivery deadline (D73). On SELLER_WEIGHED: a correction, only within {@code correctionWindow} of the first
     * declaration (a correction never extends it). Once the buyer has recorded receipt (or the milestone moved on in
     * any other way) the declaration is closed: WEIGH_CORRECTION_CLOSED. Returns the new declaration number.
     */
    public int declareSellerWeight(BigDecimal weight, String evidenceFileId, String deliveryCertificateFileId,
                                   Instant declaredAt, Duration correctionWindow) {
        Objects.requireNonNull(declaredAt, "declaredAt");
        SellerWeight.requireValid(weight);
        Objects.requireNonNull(evidenceFileId, "evidenceFileId");
        if (status == MilestoneStatus.IN_PROGRESS) {
            this.sellerWeighing = new SellerWeighing(weight, evidenceFileId, deliveryCertificateFileId, declaredAt, 1);
            this.status = MilestoneStatus.SELLER_WEIGHED;
            return 1;
        }
        if (sellerWeighing == null) {
            throw new ContractConflictException(ContractConflictException.MILESTONE_ACTION_NOT_ALLOWED,
                    "This milestone cannot be weighed now (" + status + ").");
        }
        if (!isCorrectable(declaredAt, correctionWindow)) {
            throw new ContractConflictException(ContractConflictException.WEIGH_CORRECTION_CLOSED,
                    status == MilestoneStatus.SELLER_WEIGHED
                            ? "The correction window closed at " + correctionDeadline(correctionWindow) + "."
                            : "The buyer has already recorded receipt; the weight can no longer be corrected.");
        }
        int number = sellerWeighing.declarationCount() + 1;
        this.sellerWeighing = new SellerWeighing(weight, evidenceFileId, deliveryCertificateFileId,
                sellerWeighing.firstDeclaredAt(), number);
        return number;
    }

    /**
     * The buyer records the unloaded weight (D76 step 1): SELLER_WEIGHED becomes BUYER_RECEIVED. This closes the
     * seller's correction window at once (isCorrectable needs SELLER_WEIGHED). There is no correction: any other
     * state, a second receipt included, is MILESTONE_ACTION_NOT_ALLOWED. The weight is not compared with the seller's.
     */
    public void recordBuyerReceipt(BigDecimal weight, String evidenceFileId, String certificateFileId,
                                   Instant receivedAt) {
        Objects.requireNonNull(receivedAt, "receivedAt");
        SellerWeight.requireValid(weight);
        Objects.requireNonNull(evidenceFileId, "evidenceFileId");
        if (status != MilestoneStatus.SELLER_WEIGHED) {
            throw new ContractConflictException(ContractConflictException.MILESTONE_ACTION_NOT_ALLOWED,
                    "The receipt can only be recorded on a SELLER_WEIGHED milestone (" + status + ").");
        }
        this.buyerReceipt = new BuyerReceipt(weight, evidenceFileId, certificateFileId, receivedAt);
        this.status = MilestoneStatus.BUYER_RECEIVED;
    }

    /**
     * Clean settlement (D77, D78): BUYER_RECEIVED becomes SETTLED with the computed money. Only from BUYER_RECEIVED
     * with a locked batch, so a second settle (or a settle after a flag) is MILESTONE_ACTION_NOT_ALLOWED.
     */
    public MilestoneSettlement settleClean(SettlementPath path, BigDecimal toleranceRate, Instant settledAt) {
        Objects.requireNonNull(path, "path");
        Objects.requireNonNull(settledAt, "settledAt");
        if (status != MilestoneStatus.BUYER_RECEIVED || buyerReceipt == null || sellerWeighing == null) {
            throw new ContractConflictException(ContractConflictException.MILESTONE_ACTION_NOT_ALLOWED,
                    "Only a BUYER_RECEIVED milestone can be settled (" + status + ").");
        }
        if (batchAmount == null || effectiveUnitPrice == null) {
            throw new InvalidMilestoneTransitionException("Milestone " + milestoneId + " has no locked batch");
        }
        CleanSettlement.Result result = CleanSettlement.compute(sellerWeighing.declaredWeight(),
                buyerReceipt.receivedWeight(), toleranceRate, effectiveUnitPrice, batchAmount);
        this.settlement = new MilestoneSettlement(path, result.billableKg(), result.sellerAmount(),
                result.buyerRefund(), settledAt);
        this.status = MilestoneStatus.SETTLED;
        return settlement;
    }

    /**
     * The buyer's flag (D80, D82): BUYER_RECEIVED becomes AWAITING_SELLER_RESPONSE. Only from BUYER_RECEIVED, so a
     * second flag is MILESTONE_ACTION_NOT_ALLOWED. The confirm window and the contract state are checked by the caller.
     */
    public void flagIssue(FlagIssueType issueType, Instant flaggedAt) {
        flagIssue(issueType, null, flaggedAt);
    }

    /** {@link #flagIssue(FlagIssueType, Instant)} with the buyer's optional note (D186). */
    public void flagIssue(FlagIssueType issueType, String note, Instant flaggedAt) {
        Objects.requireNonNull(issueType, "issueType");
        Objects.requireNonNull(flaggedAt, "flaggedAt");
        if (status != MilestoneStatus.BUYER_RECEIVED || buyerReceipt == null || sellerWeighing == null) {
            throw new ContractConflictException(ContractConflictException.MILESTONE_ACTION_NOT_ALLOWED,
                    "Only a BUYER_RECEIVED milestone can be flagged (" + status + ").");
        }
        this.flag = new MilestoneFlag(issueType, flaggedAt, null, null, null, note, null);
        this.status = MilestoneStatus.AWAITING_SELLER_RESPONSE;
    }

    /**
     * The contest step (D80, D82), by the seller or by the system for a silent QUALITY flag: AWAITING_SELLER_RESPONSE
     * becomes CONTESTED and remembers the BreachCase opened for it. Only from AWAITING_SELLER_RESPONSE.
     */
    public void contest(ContestedBy by, String breachCaseId, Instant contestedAt) {
        contest(by, breachCaseId, null, contestedAt);
    }

    /** {@link #contest(ContestedBy, String, Instant)} with the seller's optional note (D186). */
    public void contest(ContestedBy by, String breachCaseId, String responseNote, Instant contestedAt) {
        Objects.requireNonNull(by, "by");
        Objects.requireNonNull(breachCaseId, "breachCaseId");
        Objects.requireNonNull(contestedAt, "contestedAt");
        requireAwaitingSellerResponse("contested");
        this.flag = new MilestoneFlag(flag.issueType(), flag.flaggedAt(), contestedAt, by, breachCaseId, flag.note(),
                responseNote);
        this.status = MilestoneStatus.CONTESTED;
    }

    /**
     * D82: a QUANTITY flag the seller left unanswered settles on the buyer's weight. Only from
     * AWAITING_SELLER_RESPONSE with a QUANTITY flag and a locked batch.
     */
    public MilestoneSettlement settleSellerSilentQuantity(Instant settledAt) {
        Objects.requireNonNull(settledAt, "settledAt");
        requireAwaitingSellerResponse("settled on the seller's silence");
        if (flag.issueType() != FlagIssueType.QUANTITY) {
            throw new ContractConflictException(ContractConflictException.MILESTONE_ACTION_NOT_ALLOWED,
                    "Only a QUANTITY flag settles on the seller's silence (" + flag.issueType() + ").");
        }
        if (batchAmount == null || effectiveUnitPrice == null) {
            throw new InvalidMilestoneTransitionException("Milestone " + milestoneId + " has no locked batch");
        }
        CleanSettlement.Result result = SellerSilenceSettlement.compute(buyerReceipt.receivedWeight(),
                effectiveUnitPrice, batchAmount);
        this.settlement = new MilestoneSettlement(SettlementPath.SELLER_SILENT_QUANTITY, result.billableKg(),
                result.sellerAmount(), result.buyerRefund(), settledAt);
        this.status = MilestoneStatus.SETTLED;
        return settlement;
    }

    /**
     * Mandatory inspection (D77): the confirmed report found the goods CONFORMING. BUYER_RECEIVED becomes SETTLED on
     * the money the report computed; sellerAmount + buyerRefund must equal the locked batch.
     */
    public MilestoneSettlement settleInspectedConforming(BigDecimal acceptedQuantityKg, VndAmount sellerAmount,
                                                         VndAmount buyerRefund, Instant settledAt) {
        Objects.requireNonNull(acceptedQuantityKg, "acceptedQuantityKg");
        Objects.requireNonNull(sellerAmount, "sellerAmount");
        Objects.requireNonNull(buyerRefund, "buyerRefund");
        Objects.requireNonNull(settledAt, "settledAt");
        if (status != MilestoneStatus.BUYER_RECEIVED || buyerReceipt == null || sellerWeighing == null) {
            throw new ContractConflictException(ContractConflictException.MILESTONE_ACTION_NOT_ALLOWED,
                    "Only a BUYER_RECEIVED milestone can be settled (" + status + ").");
        }
        if (batchAmount == null || effectiveUnitPrice == null) {
            throw new InvalidMilestoneTransitionException("Milestone " + milestoneId + " has no locked batch");
        }
        if (sellerAmount.value().add(buyerRefund.value()).compareTo(batchAmount.value()) != 0) {
            throw new InvalidMilestoneTransitionException("Settlement of milestone " + milestoneId
                    + " does not add up to the locked batch");
        }
        this.settlement = new MilestoneSettlement(SettlementPath.INSPECTION_RESOLVED,
                acceptedQuantityKg.stripTrailingZeros(), sellerAmount, buyerRefund, settledAt);
        this.status = MilestoneStatus.SETTLED;
        return settlement;
    }

    /**
     * Mandatory inspection (D77): the confirmed report found the goods PARTIALLY or NON conforming and nobody flagged.
     * BUYER_RECEIVED becomes CONTESTED by the system with the BreachCase it opened, as a QUALITY dispute.
     */
    public void contestByInspection(String breachCaseId, Instant contestedAt) {
        Objects.requireNonNull(breachCaseId, "breachCaseId");
        Objects.requireNonNull(contestedAt, "contestedAt");
        if (status != MilestoneStatus.BUYER_RECEIVED || buyerReceipt == null || sellerWeighing == null) {
            throw new ContractConflictException(ContractConflictException.MILESTONE_ACTION_NOT_ALLOWED,
                    "Only a BUYER_RECEIVED milestone can be contested by its inspection (" + status + ").");
        }
        this.flag = new MilestoneFlag(FlagIssueType.QUALITY, contestedAt, contestedAt, ContestedBy.SYSTEM,
                breachCaseId);
        this.status = MilestoneStatus.CONTESTED;
    }

    /**
     * #137: the RemedyDecision of a contested milestone is final. CONTESTED becomes SETTLED on the money of its
     * MILESTONE_PAYMENT legs; sellerAmount + buyerRefund must equal the locked batch. billableQuantityKg is the
     * accepted quantity of the report (0 when the goods were NON_CONFORMING and nothing is paid).
     */
    public MilestoneSettlement settleDisputeResolved(BigDecimal billableQuantityKg, VndAmount sellerAmount,
                                                     VndAmount buyerRefund, Instant settledAt) {
        return settleContested(SettlementPath.INSPECTION_RESOLVED, billableQuantityKg, sellerAmount, buyerRefund,
                settledAt);
    }

    private MilestoneSettlement settleContested(SettlementPath path, BigDecimal billableQuantityKg,
                                                VndAmount sellerAmount, VndAmount buyerRefund, Instant settledAt) {
        Objects.requireNonNull(billableQuantityKg, "billableQuantityKg");
        Objects.requireNonNull(sellerAmount, "sellerAmount");
        Objects.requireNonNull(buyerRefund, "buyerRefund");
        Objects.requireNonNull(settledAt, "settledAt");
        if (status != MilestoneStatus.CONTESTED || flag == null) {
            throw new ContractConflictException(ContractConflictException.MILESTONE_ACTION_NOT_ALLOWED,
                    "Only a CONTESTED milestone can be settled by its remedy (" + status + ").");
        }
        if (batchAmount == null || effectiveUnitPrice == null) {
            throw new InvalidMilestoneTransitionException("Milestone " + milestoneId + " has no locked batch");
        }
        if (sellerAmount.value().add(buyerRefund.value()).compareTo(batchAmount.value()) != 0) {
            throw new InvalidMilestoneTransitionException("Settlement of milestone " + milestoneId
                    + " does not add up to the locked batch");
        }
        this.settlement = new MilestoneSettlement(path, billableQuantityKg.stripTrailingZeros(), sellerAmount,
                buyerRefund, settledAt);
        this.status = MilestoneStatus.SETTLED;
        return settlement;
    }

    /**
     * D125 (#240): the RemedyDecision of a NON_DELIVERY or FAILURE_TO_RECEIVE case is final. IN_PROGRESS (nothing was
     * weighed) or SELLER_WEIGHED (the buyer never received) becomes SETTLED on the money of its MILESTONE_PAYMENT legs,
     * on the BREACH_DECISION path; sellerAmount + buyerRefund must equal the locked batch.
     */
    public MilestoneSettlement settleByBreachDecision(BigDecimal billableQuantityKg, VndAmount sellerAmount,
                                                      VndAmount buyerRefund, Instant settledAt) {
        Objects.requireNonNull(billableQuantityKg, "billableQuantityKg");
        Objects.requireNonNull(sellerAmount, "sellerAmount");
        Objects.requireNonNull(buyerRefund, "buyerRefund");
        Objects.requireNonNull(settledAt, "settledAt");
        if (status != MilestoneStatus.IN_PROGRESS && status != MilestoneStatus.SELLER_WEIGHED) {
            throw new ContractConflictException(ContractConflictException.MILESTONE_ACTION_NOT_ALLOWED,
                    "Only an IN_PROGRESS or SELLER_WEIGHED milestone settles by a delivery breach decision ("
                            + status + ").");
        }
        if (batchAmount == null || effectiveUnitPrice == null) {
            throw new InvalidMilestoneTransitionException("Milestone " + milestoneId + " has no locked batch");
        }
        if (sellerAmount.value().add(buyerRefund.value()).compareTo(batchAmount.value()) != 0) {
            throw new InvalidMilestoneTransitionException("Settlement of milestone " + milestoneId
                    + " does not add up to the locked batch");
        }
        this.settlement = new MilestoneSettlement(SettlementPath.BREACH_DECISION,
                billableQuantityKg.stripTrailingZeros(), sellerAmount, buyerRefund, settledAt);
        this.status = MilestoneStatus.SETTLED;
        return settlement;
    }

    /**
     * D57, D92: the parties ended the dispute themselves (a concession or an agreed settlement). From
     * AWAITING_SELLER_RESPONSE (the case opened for the exit is remembered on the flag, which stays uncontested) or from
     * CONTESTED, the milestone becomes SETTLED on the money of the MUTUAL RemedyDecision, on the CONCEDED or
     * MUTUAL_SETTLEMENT path; sellerAmount + buyerRefund must equal the locked batch.
     */
    public MilestoneSettlement settleByAgreement(String breachCaseId, SettlementPath path,
                                                 BigDecimal billableQuantityKg, VndAmount sellerAmount,
                                                 VndAmount buyerRefund, Instant settledAt) {
        Objects.requireNonNull(breachCaseId, "breachCaseId");
        if (path != SettlementPath.CONCEDED && path != SettlementPath.MUTUAL_SETTLEMENT) {
            throw new IllegalArgumentException("A dispute ends by agreement on CONCEDED or MUTUAL_SETTLEMENT, not "
                    + path);
        }
        if (status == MilestoneStatus.AWAITING_SELLER_RESPONSE && flag != null) {
            this.flag = new MilestoneFlag(flag.issueType(), flag.flaggedAt(), null, null, breachCaseId, flag.note(),
                    flag.responseNote());
            this.status = MilestoneStatus.CONTESTED;
        } else if (status != MilestoneStatus.CONTESTED || flag == null || !breachCaseId.equals(flag.breachCaseId())) {
            throw new ContractConflictException(ContractConflictException.DISPUTE_EXIT_NOT_ALLOWED,
                    "Only a flagged or contested milestone can end its dispute by agreement (" + status + ").");
        }
        return settleContested(path, billableQuantityKg, sellerAmount, buyerRefund, settledAt);
    }

    private void requireAwaitingSellerResponse(String action) {
        if (status != MilestoneStatus.AWAITING_SELLER_RESPONSE || flag == null || buyerReceipt == null
                || sellerWeighing == null) {
            throw new ContractConflictException(ContractConflictException.MILESTONE_ACTION_NOT_ALLOWED,
                    "Only an AWAITING_SELLER_RESPONSE milestone can be " + action + " (" + status + ").");
        }
    }

    /** The buyer's flag and the contest, null until flagged. */
    public MilestoneFlag flag() {
        return flag;
    }

    /** The settlement, null until SETTLED. */
    public MilestoneSettlement settlement() {
        return settlement;
    }

    /** SELLER_WEIGHED and still before firstDeclaredAt + window (D75). */
    public boolean isCorrectable(Instant now, Duration correctionWindow) {
        return status == MilestoneStatus.SELLER_WEIGHED && sellerWeighing != null
                && now.isBefore(correctionDeadline(correctionWindow));
    }

    private Instant correctionDeadline(Duration correctionWindow) {
        return sellerWeighing.firstDeclaredAt().plus(correctionWindow);
    }

    /** The declaration in force, null before the seller weighed. */
    public SellerWeighing sellerWeighing() {
        return sellerWeighing;
    }

    /** The buyer's receipt, null before the buyer recorded it. */
    public BuyerReceipt buyerReceipt() {
        return buyerReceipt;
    }

    public String milestoneId() {
        return milestoneId;
    }

    public String contractId() {
        return contractId;
    }

    public int milestoneIndex() {
        return milestoneIndex;
    }

    public BigDecimal committedQuantity() {
        return committedQuantity;
    }

    public LocalDate expectedDeliveryDate() {
        return expectedDeliveryDate;
    }

    public int graceDays() {
        return graceDays;
    }

    public LocalDate fundingScheduledDate() {
        return fundingScheduledDate;
    }

    public MilestoneStatus status() {
        return status;
    }

    public FundingStatus fundingStatus() {
        return fundingStatus;
    }

    public VndAmount effectiveUnitPrice() {
        return effectiveUnitPrice;
    }

    public VndAmount batchAmount() {
        return batchAmount;
    }

    public Instant fundingRequestedAt() {
        return fundingRequestedAt;
    }

    public Instant fundingLockedAt() {
        return fundingLockedAt;
    }

    public int fundingDelayBusinessDays() {
        return fundingDelayBusinessDays;
    }

    public String lastFundingFailureReason() {
        return lastFundingFailureReason;
    }
}
