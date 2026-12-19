package com.agricontract.rfq.application.port;

import com.agricontract.rfq.application.dto.StoredMatch;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

/**
 * rfq_match: listings scoring at least 75, per (rfqId, rfqVersion, listingId), and the version last fully matched.
 * Runs in the caller's transaction.
 */
public interface MatchStore {

    /** A full match of one version: replaces every row of that version and marks it matched. */
    void replaceAll(UUID rfqId, int rfqVersion, List<StoredMatch> matches);

    /** A re-check of some listings (listing.changed): upserts the passing ones, removes the rest of {@code listingIds}. */
    void replaceListings(UUID rfqId, int rfqVersion, Collection<UUID> listingIds, List<StoredMatch> passing);

    /** The highest version fully matched, 0 if none. */
    int matchedVersion(UUID rfqId);

    List<StoredMatch> page(UUID rfqId, int rfqVersion, int page, int size);

    List<StoredMatch> all(UUID rfqId, int rfqVersion);

    long count(UUID rfqId, int rfqVersion);

    /** OPEN RFQs whose current version was never fully matched (a failed match run); the retry job reads it. */
    List<UUID> staleOpenRfqIds(int limit);
}
