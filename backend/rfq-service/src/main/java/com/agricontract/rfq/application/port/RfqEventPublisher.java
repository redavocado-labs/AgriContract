package com.agricontract.rfq.application.port;

import com.agricontract.rfq.application.dto.Introduction;
import com.agricontract.rfq.domain.model.Rfq;

/** Appends rfq.* events to the outbox, in the caller's transaction; exchange agricontract.rfq. */
public interface RfqEventPublisher {
    void listingIntroduced(Introduction introduction, String correlationId);

    void updated(Rfq rfq, String correlationId);

    void closed(Rfq rfq, String correlationId);
}
