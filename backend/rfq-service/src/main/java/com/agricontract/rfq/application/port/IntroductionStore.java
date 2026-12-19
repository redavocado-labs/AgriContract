package com.agricontract.rfq.application.port;

import com.agricontract.rfq.application.dto.Introduction;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** rfq_introduction, UNIQUE (rfq_id, seller_organization_id). Runs in the caller's transaction. */
public interface IntroductionStore {

    /** False when this seller organization was already introduced for this RFQ (nothing written). */
    boolean tryInsert(Introduction introduction);

    Set<UUID> introducedSellers(UUID rfqId);

    /** listingId → introductionId of the introductions made for this RFQ. */
    Map<UUID, UUID> introducedListings(UUID rfqId);
}
