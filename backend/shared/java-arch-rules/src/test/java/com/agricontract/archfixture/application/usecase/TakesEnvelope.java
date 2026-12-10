package com.agricontract.archfixture.application.usecase;

import com.agricontract.eventing.FakeEnvelope;

/** Violates the eventing rule: a use case taking the messaging envelope. */
public class TakesEnvelope {
    public String handle(FakeEnvelope envelope) { return envelope.eventId(); }
}
