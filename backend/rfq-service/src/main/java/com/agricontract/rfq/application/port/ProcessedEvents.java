package com.agricontract.rfq.application.port;

import java.util.UUID;

/** processed_event dedupe by (consumer, eventId). */
public interface ProcessedEvents {

    /** In the caller's transaction: false when already processed. */
    boolean markProcessed(String consumer, UUID eventId, String eventType);

    boolean isProcessed(String consumer, UUID eventId);
}
