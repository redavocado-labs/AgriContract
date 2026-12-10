package com.agricontract.archfixture.infrastructure;

import com.agricontract.archfixture.application.port.SomePort;
import com.agricontract.eventing.FakeEnvelope;

/** Allowed: an outbound adapter implements a port and may use the eventing library. */
public class PortAdapter implements SomePort {
    @Override
    public void save(String value) { new FakeEnvelope(value); }
}
