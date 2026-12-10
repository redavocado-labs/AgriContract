package com.agricontract.inspection.application.port;

import java.util.UUID;

/** Claims join the caller's transaction so failed work can be redelivered. */
public interface ProcessedEvents {
    boolean claim(UUID eventId, String eventType);
}
