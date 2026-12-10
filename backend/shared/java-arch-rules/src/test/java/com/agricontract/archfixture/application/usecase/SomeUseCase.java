package com.agricontract.archfixture.application.usecase;

import com.agricontract.archfixture.application.port.SomePort;

public class SomeUseCase {
    private final SomePort port;

    public SomeUseCase(SomePort port) { this.port = port; }

    public void execute(String value) { port.save(value); }
}
