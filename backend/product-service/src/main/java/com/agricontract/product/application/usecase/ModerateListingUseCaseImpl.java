package com.agricontract.product.application.usecase;

import com.agricontract.product.application.port.ListingChangePublisher;
import com.agricontract.product.application.port.ListingModerationNotifier;
import com.agricontract.product.application.port.TransactionRunner;
import com.agricontract.product.application.port.UserContactPort;
import com.agricontract.product.common.exception.EmailNotVerifiedException;
import com.agricontract.product.common.exception.IdempotencyKeyReusedException;
import com.agricontract.product.common.exception.ListingNotFoundException;
import com.agricontract.product.common.exception.UserProfileNotFoundException;
import com.agricontract.product.common.exception.UserServiceUnavailableException;
import com.agricontract.product.common.exception.WriteConflictException;
import com.agricontract.product.domain.model.Listing;
import com.agricontract.product.domain.model.vo.ListingChangeType;
import com.agricontract.product.domain.model.vo.ListingId;
import com.agricontract.product.domain.model.vo.ListingModerationAction;
import com.agricontract.product.domain.repository.ListingModerationRepository;
import com.agricontract.product.domain.repository.ListingModerationRepository.ModerationEvent;
import com.agricontract.product.domain.repository.ListingRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Instant;

/**
 * D158. The seller's email is read from user-service before the transaction; when it cannot be read nothing changes
 * and the answer is 503. The flag, the append-only event, the notification command and listing.changed commit
 * together.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ModerateListingUseCaseImpl implements ModerateListingUseCase {

    private final ListingRepository listingRepository;
    private final ListingModerationRepository moderationRepository;
    private final ListingModerationNotifier notifier;
    private final ListingChangePublisher changePublisher;
    private final UserContactPort userContactPort;
    private final TransactionRunner transactionRunner;
    private final Clock clock;

    @Override
    public void execute(String operatorId, String listingId, String idempotencyKey, ListingModerationAction action,
                        String reason) {
        ListingRequests.requireIdempotencyKey(idempotencyKey);
        ListingId id = new ListingId(listingId);
        if (replayed(operatorId, idempotencyKey, id, action, reason)) {
            return;
        }
        Listing listing = listingRepository.findById(id).orElseThrow(() -> new ListingNotFoundException(listingId));
        String recipientEmail = emailOf(listing.getSellerId());
        try {
            transactionRunner.inTransaction(() -> moderateLocked(operatorId, id, idempotencyKey, action, reason,
                    recipientEmail));
        } catch (WriteConflictException e) {
            // a concurrent request with the same key committed first; this one changed nothing
            if (!replayed(operatorId, idempotencyKey, id, action, reason)) {
                throw e;
            }
        }
    }

    private void moderateLocked(String operatorId, ListingId id, String idempotencyKey,
                                ListingModerationAction action, String reason, String recipientEmail) {
        Listing listing = listingRepository.lockForEdit(id)
                .orElseThrow(() -> new ListingNotFoundException(id.value()));
        if (replayed(operatorId, idempotencyKey, id, action, reason)) {
            return;
        }
        Instant now = clock.instant();
        // a repeat suspend, or unsuspend of a listing that is not suspended: IllegalStateException, 409
        if (action == ListingModerationAction.SUSPEND) {
            listing.suspend(reason, operatorId, now);
        } else {
            listing.unsuspend();
        }
        listingRepository.saveSuspension(listing);
        moderationRepository.record(new ModerationEvent(id, action, operatorId, reason, idempotencyKey, now));
        notifier.moderated(listing, recipientEmail, action, reason, now);
        changePublisher.changed(listing, action == ListingModerationAction.SUSPEND
                ? ListingChangeType.SUSPENDED : ListingChangeType.UNSUSPENDED);
        log.info("event=listing_moderated listingId={} action={} operatorId={}", id.value(), action, operatorId);
    }

    private boolean replayed(String operatorId, String idempotencyKey, ListingId id, ListingModerationAction action,
                             String reason) {
        return moderationRepository.findByActorAndKey(operatorId, idempotencyKey)
                .map(applied -> {
                    if (!applied.listingId().equals(id) || applied.action() != action
                            || !applied.reason().equals(reason)) {
                        throw new IdempotencyKeyReusedException();
                    }
                    return true;
                })
                .orElse(false);
    }

    private String emailOf(String sellerId) {
        try {
            return userContactPort.getEmail(sellerId);
        } catch (UserProfileNotFoundException | EmailNotVerifiedException e) {
            // the seller's state, not the calling operator's
            throw new UserServiceUnavailableException("No email for seller " + sellerId, e);
        }
    }
}
