package com.agricontract.rfq.domain.model;

import java.time.Duration;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * RFQ aggregate (rfq-service design §2). DRAFT → OPEN → CLOSED, never reopened. An edit of an OPEN RFQ creates
 * a new version; a DRAFT edit rewrites version 1. expiresAt is at most 30 days after publishedAt, 14 by default.
 */
public final class Rfq {

    public static final Duration DEFAULT_OPEN_PERIOD = Duration.ofDays(14);
    public static final Duration MAX_OPEN_PERIOD = Duration.ofDays(30);
    /** §2.1: at most 20 OPEN RFQs per buyer organization (409 RFQ_OPEN_LIMIT). */
    public static final int MAX_OPEN_PER_ORGANIZATION = 20;

    private final UUID rfqId;
    private final UUID buyerOrganizationId;
    private final UUID createdByUserId;
    private final UUID copiedFromRfqId;
    private final Instant createdAt;
    private RfqTerms terms;
    private RfqStatus status;
    private CloseReason closeReason;
    private int version;
    private Instant publishedAt;
    private Instant expiresAt;
    private Instant updatedAt;
    private Instant closedAt;

    private Rfq(UUID rfqId, UUID buyerOrganizationId, UUID createdByUserId, UUID copiedFromRfqId, Instant createdAt,
                RfqTerms terms, RfqStatus status, CloseReason closeReason, int version, Instant publishedAt,
                Instant expiresAt, Instant updatedAt, Instant closedAt) {
        this.rfqId = Objects.requireNonNull(rfqId, "rfqId");
        this.buyerOrganizationId = Objects.requireNonNull(buyerOrganizationId, "buyerOrganizationId");
        this.createdByUserId = Objects.requireNonNull(createdByUserId, "createdByUserId");
        this.copiedFromRfqId = copiedFromRfqId;
        this.createdAt = Objects.requireNonNull(createdAt, "createdAt");
        this.terms = Objects.requireNonNull(terms, "terms");
        this.status = Objects.requireNonNull(status, "status");
        this.closeReason = closeReason;
        this.version = version;
        this.publishedAt = publishedAt;
        this.expiresAt = expiresAt;
        this.updatedAt = updatedAt;
        this.closedAt = closedAt;
    }

    public static Rfq draft(UUID rfqId, UUID buyerOrganizationId, UUID createdByUserId, RfqTerms terms,
                            Instant requestedExpiry, UUID copiedFromRfqId, Instant now) {
        requireFuture(requestedExpiry, now);
        return new Rfq(rfqId, buyerOrganizationId, createdByUserId, copiedFromRfqId, now, terms, RfqStatus.DRAFT,
                null, 1, null, requestedExpiry, null, null);
    }

    public static Rfq restore(UUID rfqId, UUID buyerOrganizationId, UUID createdByUserId, UUID copiedFromRfqId,
                              Instant createdAt, RfqTerms terms, RfqStatus status, CloseReason closeReason, int version,
                              Instant publishedAt, Instant expiresAt, Instant updatedAt, Instant closedAt) {
        return new Rfq(rfqId, buyerOrganizationId, createdByUserId, copiedFromRfqId, createdAt, terms, status,
                closeReason, version, publishedAt, expiresAt, updatedAt, closedAt);
    }

    /**
     * §2.2. Returns true when the edit created a new version (the RFQ was OPEN): the caller re-matches and publishes
     * rfq.updated. A null requestedExpiry keeps the current expiry of an OPEN RFQ.
     */
    public boolean edit(RfqTerms newTerms, Instant requestedExpiry, Instant now) {
        if (status == RfqStatus.CLOSED) {
            throw RfqRuleViolation.conflict("RFQ_CLOSED", "A closed RFQ cannot be edited; copy it instead");
        }
        if (newTerms.coffeeType() != terms.coffeeType()) {
            throw RfqRuleViolation.conflict("RFQ_COFFEE_TYPE_IMMUTABLE", "coffeeType cannot change; create a new RFQ");
        }
        requireFuture(requestedExpiry, now);
        if (status == RfqStatus.DRAFT) {
            terms = newTerms;
            expiresAt = requestedExpiry;
            updatedAt = now;
            return false;
        }
        if (requestedExpiry != null) {
            requireWithinMaxPeriod(requestedExpiry, publishedAt);
            expiresAt = requestedExpiry;
        }
        terms = newTerms;
        version++;
        updatedAt = now;
        return true;
    }

    public void publish(Instant now) {
        if (status != RfqStatus.DRAFT) {
            throw RfqRuleViolation.conflict("RFQ_NOT_DRAFT", "Only a DRAFT RFQ can be published");
        }
        if (expiresAt == null) {
            expiresAt = now.plus(DEFAULT_OPEN_PERIOD);
        } else {
            requireFuture(expiresAt, now);
            requireWithinMaxPeriod(expiresAt, now);
        }
        status = RfqStatus.OPEN;
        publishedAt = now;
        updatedAt = now;
    }

    public void close(Instant now) {
        if (status != RfqStatus.OPEN) {
            throw RfqRuleViolation.conflict("RFQ_NOT_OPEN", "Only an OPEN RFQ can be closed");
        }
        closeAs(CloseReason.BUYER_CLOSED, now);
    }

    /** The expiry job: true when this OPEN RFQ was past its expiry and is now CLOSED(EXPIRED). */
    public boolean expireIfDue(Instant now) {
        if (status != RfqStatus.OPEN || expiresAt == null || expiresAt.isAfter(now)) {
            return false;
        }
        closeAs(CloseReason.EXPIRED, now);
        return true;
    }

    public void requireDraft() {
        if (status != RfqStatus.DRAFT) {
            throw RfqRuleViolation.conflict("RFQ_NOT_DRAFT", "Only a DRAFT RFQ can be deleted; close it instead");
        }
    }

    public boolean isOpen() {
        return status == RfqStatus.OPEN;
    }

    private void closeAs(CloseReason reason, Instant now) {
        status = RfqStatus.CLOSED;
        closeReason = reason;
        closedAt = now;
        updatedAt = now;
    }

    private static void requireFuture(Instant expiry, Instant now) {
        if (expiry != null && !expiry.isAfter(now)) {
            throw RfqRuleViolation.invalid("VALIDATION_FAILED", "expiresAt must be in the future");
        }
    }

    private static void requireWithinMaxPeriod(Instant expiry, Instant publishedAt) {
        if (expiry.isAfter(publishedAt.plus(MAX_OPEN_PERIOD))) {
            throw RfqRuleViolation.invalid("RFQ_EXPIRY_TOO_LATE", "expiresAt must be at most 30 days after publishing");
        }
    }

    public UUID rfqId() { return rfqId; }
    public UUID buyerOrganizationId() { return buyerOrganizationId; }
    public UUID createdByUserId() { return createdByUserId; }
    public UUID copiedFromRfqId() { return copiedFromRfqId; }
    public Instant createdAt() { return createdAt; }
    public RfqTerms terms() { return terms; }
    public RfqStatus status() { return status; }
    public CloseReason closeReason() { return closeReason; }
    public int version() { return version; }
    public Instant publishedAt() { return publishedAt; }
    public Instant expiresAt() { return expiresAt; }
    public Instant updatedAt() { return updatedAt; }
    public Instant closedAt() { return closedAt; }
}
