package com.agricontract.product.application.port;

import com.agricontract.product.domain.model.Listing;
import com.agricontract.product.domain.model.vo.ListingModerationAction;

import java.time.Instant;

/**
 * notification.listing_moderation_requested (notification-commands.yaml listingModerationRequested, D158): mails the
 * seller that an OPERATOR suspended or unsuspended the listing, with the reason. Written in the transaction of the
 * change.
 */
public interface ListingModerationNotifier {

    void moderated(Listing listing, String recipientEmail, ListingModerationAction action, String reason,
                   Instant occurredAt);
}
