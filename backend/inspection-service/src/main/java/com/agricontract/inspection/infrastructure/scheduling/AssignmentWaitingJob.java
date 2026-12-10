package com.agricontract.inspection.infrastructure.scheduling;

import com.agricontract.inspection.application.usecase.ManageLevel15Assignments;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "inspection.assignment.scheduler-enabled", havingValue = "true", matchIfMissing = true)
public class AssignmentWaitingJob {
    private final ManageLevel15Assignments lifecycle;

    @Scheduled(fixedDelayString = "${inspection.assignment.waiting-retry-interval-ms:3600000}")
    public void scan() {
        lifecycle.retryPending();
    }
}
