package com.agricontract.rfq.application.usecase;

import com.agricontract.rfq.application.dto.Actor;
import com.agricontract.rfq.application.dto.Membership;
import com.agricontract.rfq.application.dto.RfqInput;
import com.agricontract.rfq.application.dto.RfqView;
import com.agricontract.rfq.application.exception.IdempotencyKeyReusedException;
import com.agricontract.rfq.application.exception.RfqNotFoundException;
import com.agricontract.rfq.application.port.IdempotencyStore;
import com.agricontract.rfq.application.port.RfqEventPublisher;
import com.agricontract.rfq.application.port.TransactionRunner;
import com.agricontract.rfq.domain.model.Rfq;
import com.agricontract.rfq.domain.model.RfqRuleViolation;
import com.agricontract.rfq.domain.model.RfqTerms;
import com.agricontract.rfq.domain.repository.RfqRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * Buyer writes on an RFQ (design §2): create, update, publish, close, copy, delete a draft. Every write but delete
 * takes an Idempotency-Key, claimed in the command's transaction; a replay returns the current state. Matching runs
 * after the commit of a publish or an OPEN edit, outside the transaction.
 */
@Service
@RequiredArgsConstructor
public class ManageRfqs {

    static final String CREATE = "CREATE_RFQ";
    static final String UPDATE = "UPDATE_RFQ";
    static final String PUBLISH = "PUBLISH_RFQ";
    static final String CLOSE = "CLOSE_RFQ";
    static final String COPY = "COPY_RFQ";

    private final RfqRepository rfqs;
    private final RfqAccess access;
    private final IdempotencyStore idempotency;
    private final RfqEventPublisher events;
    private final TransactionRunner transactions;
    private final MatchRfq matcher;
    private final ReadRfqs reads;
    private final Clock clock;

    public RfqView create(Actor actor, UUID key, RfqInput input) {
        Membership member = access.trader(actor);
        RfqTerms terms = RfqMapping.terms(input);
        String hash = RfqMapping.hash(CREATE, RfqMapping.hashInput(input));
        UUID rfqId = transactions.inTransaction(() -> {
            switch (idempotency.claim(actor.userId(), CREATE, key, hash)) {
                case CONFLICT -> throw new IdempotencyKeyReusedException();
                case REPLAY -> {
                    return replayed(actor, CREATE, key);
                }
                default -> {
                    Rfq rfq = Rfq.draft(UUID.randomUUID(), member.organizationId(), actor.userId(), terms,
                            input.expiresAt(), null, clock.instant());
                    rfqs.insert(rfq);
                    idempotency.recordResult(actor.userId(), CREATE, key, rfq.rfqId().toString());
                    return rfq.rfqId();
                }
            }
        });
        return reads.view(load(rfqId));
    }

    public RfqView update(Actor actor, UUID rfqId, UUID key, RfqInput input) {
        Membership member = access.trader(actor);
        RfqTerms terms = RfqMapping.terms(input);
        String hash = RfqMapping.hash(UPDATE, rfqId, RfqMapping.hashInput(input));
        boolean newVersion = transactions.inTransaction(() -> {
            if (claimed(actor, UPDATE, key, hash)) {
                return false;
            }
            Rfq rfq = rfqs.lockById(rfqId).orElseThrow(RfqNotFoundException::new);
            access.requireOwner(rfq, member);
            boolean bumped = rfq.edit(terms, input.expiresAt(), clock.instant());
            rfqs.update(rfq, bumped);
            if (bumped) {
                events.updated(rfq, actor.correlationId());
            }
            return bumped;
        });
        if (newVersion) {
            matcher.matchQuietly(rfqId, actor.correlationId());
        }
        return reads.view(owned(rfqId, member));
    }

    public RfqView publish(Actor actor, UUID rfqId, UUID key) {
        Membership member = access.trader(actor);
        String hash = RfqMapping.hash(PUBLISH, rfqId);
        boolean published = transactions.inTransaction(() -> {
            if (claimed(actor, PUBLISH, key, hash)) {
                return false;
            }
            rfqs.lockOrganization(member.organizationId());
            Rfq rfq = rfqs.lockById(rfqId).orElseThrow(RfqNotFoundException::new);
            access.requireOwner(rfq, member);
            rfq.requireDraft(); // before the limit: an OPEN RFQ counts itself
            if (rfqs.countOpen(member.organizationId()) >= Rfq.MAX_OPEN_PER_ORGANIZATION) {
                throw RfqRuleViolation.conflict("RFQ_OPEN_LIMIT",
                        "At most " + Rfq.MAX_OPEN_PER_ORGANIZATION + " OPEN RFQs per organization");
            }
            rfq.publish(clock.instant());
            rfqs.update(rfq, false);
            return true;
        });
        if (published) {
            matcher.matchQuietly(rfqId, actor.correlationId());
        }
        return reads.view(owned(rfqId, member));
    }

    public void close(Actor actor, UUID rfqId, UUID key) {
        Membership member = access.trader(actor);
        String hash = RfqMapping.hash(CLOSE, rfqId);
        transactions.run(() -> {
            if (claimed(actor, CLOSE, key, hash)) {
                return;
            }
            Rfq rfq = rfqs.lockById(rfqId).orElseThrow(RfqNotFoundException::new);
            access.requireOwner(rfq, member);
            rfq.close(clock.instant());
            rfqs.update(rfq, false);
            events.closed(rfq, actor.correlationId());
        });
    }

    public RfqView copy(Actor actor, UUID rfqId, UUID key) {
        Membership member = access.trader(actor);
        String hash = RfqMapping.hash(COPY, rfqId);
        UUID copyId = transactions.inTransaction(() -> {
            switch (idempotency.claim(actor.userId(), COPY, key, hash)) {
                case CONFLICT -> throw new IdempotencyKeyReusedException();
                case REPLAY -> {
                    return replayed(actor, COPY, key);
                }
                default -> {
                    Rfq source = rfqs.findById(rfqId).orElseThrow(RfqNotFoundException::new);
                    access.requireOwner(source, member);
                    // Content only: the expiry was a point in time of the source; consent and matches are not copied.
                    Rfq copy = Rfq.draft(UUID.randomUUID(), member.organizationId(), actor.userId(), source.terms(),
                            null, source.rfqId(), clock.instant());
                    rfqs.insert(copy);
                    idempotency.recordResult(actor.userId(), COPY, key, copy.rfqId().toString());
                    return copy.rfqId();
                }
            }
        });
        return reads.view(load(copyId));
    }

    public void deleteDraft(Actor actor, UUID rfqId) {
        Membership member = access.trader(actor);
        transactions.run(() -> {
            Rfq rfq = rfqs.lockById(rfqId).orElseThrow(RfqNotFoundException::new);
            access.requireOwner(rfq, member);
            rfq.requireDraft();
            rfqs.delete(rfqId);
        });
    }

    /** The expiry job: closes OPEN RFQs past expiresAt as EXPIRED and publishes rfq.closed. */
    public int expireDue(int limit) {
        Instant now = clock.instant();
        int closed = 0;
        for (UUID rfqId : transactions.inTransaction(() -> rfqs.findExpiredOpenIds(now, limit))) {
            boolean expired = transactions.inTransaction(() -> {
                Rfq rfq = rfqs.lockById(rfqId).orElse(null);
                if (rfq == null || !rfq.expireIfDue(clock.instant())) {
                    return false;
                }
                rfqs.update(rfq, false);
                events.closed(rfq, UUID.randomUUID().toString());
                return true;
            });
            closed += expired ? 1 : 0;
        }
        return closed;
    }

    /** True for a replay (nothing to do), throws for a reused key, false for a first request. */
    private boolean claimed(Actor actor, String operation, UUID key, String hash) {
        return switch (idempotency.claim(actor.userId(), operation, key, hash)) {
            case CONFLICT -> throw new IdempotencyKeyReusedException();
            case REPLAY -> true;
            case FIRST -> false;
        };
    }

    private UUID replayed(Actor actor, String operation, UUID key) {
        return idempotency.resultOf(actor.userId(), operation, key).map(UUID::fromString)
                .orElseThrow(RfqNotFoundException::new);
    }

    private Rfq owned(UUID rfqId, Membership member) {
        Rfq rfq = load(rfqId);
        access.requireOwner(rfq, member);
        return rfq;
    }

    private Rfq load(UUID rfqId) {
        return transactions.inTransaction(() -> rfqs.findById(rfqId)).orElseThrow(RfqNotFoundException::new);
    }
}
