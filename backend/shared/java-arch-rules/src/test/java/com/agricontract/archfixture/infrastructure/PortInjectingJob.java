package com.agricontract.archfixture.infrastructure;

import com.agricontract.archfixture.application.port.SomePort;
import org.springframework.scheduling.annotation.Scheduled;

/** Violates #874: a scheduled job injecting a port. */
public class PortInjectingJob {
    private final SomePort port;

    public PortInjectingJob(SomePort port) { this.port = port; }

    @Scheduled
    public void run() { port.save("x"); }
}
