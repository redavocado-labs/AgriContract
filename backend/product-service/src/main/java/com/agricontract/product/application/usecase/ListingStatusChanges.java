package com.agricontract.product.application.usecase;

import com.agricontract.product.application.port.ListingChangePublisher;
import com.agricontract.product.application.port.TransactionRunner;
import com.agricontract.product.common.exception.IdempotencyKeyReusedException;
import com.agricontract.product.common.exception.ListingNotFoundException;
import com.agricontract.product.common.exception.NotListingSellerException;
import com.agricontract.product.common.exception.ReservationConflictException;
import com.agricontract.product.common.exception.WriteConflictException;
import com.agricontract.product.domain.model.Listing;
import com.agricontract.product.domain.model.vo.ListingChangeType;
import com.agricontract.product.domain.model.vo.ListingId;
import com.agricontract.product.domain.repository.ListingEditKeyRepository.EditKey;
import com.agricontract.product.domain.repository.ListingEditKeyRepository;
import com.agricontract.product.domain.repository.ListingRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Optional;
import java.util.function.Predicate;

/**
 * closeListing and reopenListing (#901): the owning seller's status change on the locked listing. The Idempotency-Key
 * shares the updateListing key space (listing_edit_keys): a repeat of the same operation on the same listing answers
 * again without a second change; the key used for another listing or operation is 409 IDEMPOTENCY_KEY_REUSED.
 */
@Component
@RequiredArgsConstructor
class ListingStatusChanges {

    enum Operation {
        CLOSE(ListingChangeType.CLOSED),
        REOPEN(ListingChangeType.REOPENED);

        private final ListingChangeType changeType;

        Operation(ListingChangeType changeType) {
            this.changeType = changeType;
        }
    }

    private final ListingRepository listingRepository;
    private final ListingEditKeyRepository editKeyRepository;
    private final ListingChangePublisher changePublisher;
    private final TransactionRunner transactionRunner;

    /**
     * @param change applies the change to the locked listing and says whether it changed anything
     */
    void apply(String sellerId, String listingId, String idempotencyKey, Operation operation,
               Predicate<Listing> change) {
        ListingRequests.requireIdempotencyKey(idempotencyKey);
        ListingId id = new ListingId(listingId);
        String fingerprint = fingerprint(operation);
        try {
            transactionRunner.inTransaction(() -> {
                Listing listing = listingRepository.lockForEdit(id)
                        .orElseThrow(() -> new ListingNotFoundException(listingId));
                if (!listing.isOwnedBy(sellerId)) {
                    throw new NotListingSellerException();
                }
                if (replayed(sellerId, idempotencyKey, id, fingerprint)) {
                    return null;
                }
                boolean changed;
                try {
                    changed = change.test(listing);
                } catch (IllegalStateException e) {
                    // not seller-closed, nothing left, or suspended (D158)
                    throw new ReservationConflictException(ReservationConflictException.LISTING_STATE_CONFLICT,
                            e.getMessage());
                }
                if (changed) {
                    changePublisher.changed(listingRepository.saveStatus(listing), operation.changeType);
                }
                editKeyRepository.record(sellerId, idempotencyKey, new EditKey(id, fingerprint));
                return null;
            });
        } catch (WriteConflictException e) {
            // a concurrent request with the same key committed first; this one changed nothing
            if (!transactionRunner.inTransaction(() -> replayed(sellerId, idempotencyKey, id, fingerprint))) {
                throw e;
            }
        }
    }

    private boolean replayed(String sellerId, String idempotencyKey, ListingId id, String fingerprint) {
        Optional<EditKey> applied = editKeyRepository.find(sellerId, idempotencyKey);
        if (applied.isEmpty()) {
            return false;
        }
        if (applied.get().listingId().equals(id) && applied.get().requestFingerprint().equals(fingerprint)) {
            return true;
        }
        throw new IdempotencyKeyReusedException();
    }

    static String fingerprint(Operation operation) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(("listing-status:" + operation.name()).getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is not available", e);
        }
    }
}
