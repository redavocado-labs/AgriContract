package com.agricontract.product.application.port;

import com.agricontract.product.domain.model.Listing;
import com.agricontract.product.domain.model.vo.ListingChangeType;

/**
 * listing.changed (golden-flow-events.yaml listingChanged, product design §8d), which makes rfq-service match the
 * listing again. Written in the transaction of the change.
 */
public interface ListingChangePublisher {

    /** @param listing the listing as stored by the change, with its new version token */
    void changed(Listing listing, ListingChangeType changeType);
}
