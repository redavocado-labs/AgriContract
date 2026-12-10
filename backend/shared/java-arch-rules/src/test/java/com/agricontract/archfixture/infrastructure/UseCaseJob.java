package com.agricontract.archfixture.infrastructure;

import com.agricontract.archfixture.application.usecase.SomeUseCase;
import org.springframework.scheduling.annotation.Scheduled;

/** Allowed: a scheduled job calling a use case. */
public class UseCaseJob {
    private final SomeUseCase useCase;

    public UseCaseJob(SomeUseCase useCase) { this.useCase = useCase; }

    @Scheduled
    public void run() { useCase.execute("x"); }
}
