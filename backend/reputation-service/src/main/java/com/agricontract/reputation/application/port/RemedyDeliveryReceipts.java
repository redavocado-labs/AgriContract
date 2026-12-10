package com.agricontract.reputation.application.port;

import java.util.UUID;

/** Delivery claim and fingerprint comparison must join the caller's transaction. */
public interface RemedyDeliveryReceipts {
    boolean claim(UUID eventId, String fingerprint);
}
