package com.agricontract.product.domain.repository;

import com.agricontract.product.domain.model.vo.ListingId;

import java.time.Instant;
import java.util.Collection;
import java.util.Set;

/** A buyer account's saved listings (#901, answer Q2: keyed by userId and listingId). */
public interface SavedListingRepository {

    /** Saves it; already saved is no change (the first savedAt stays). */
    void save(String userId, ListingId listingId, Instant savedAt);

    /** Removes it; not saved is no change. */
    void remove(String userId, ListingId listingId);

    /** Which of these listings the user saved. */
    Set<ListingId> savedAmong(String userId, Collection<ListingId> listingIds);
}
