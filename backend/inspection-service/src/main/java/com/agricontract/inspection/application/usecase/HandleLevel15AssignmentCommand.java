package com.agricontract.inspection.application.usecase;

import com.agricontract.eventing.EventEnvelope;
import com.agricontract.eventing.inbox.ProcessedEventStore;
import com.agricontract.inspection.application.dto.Level15AssignmentRequestedCommand;
import com.agricontract.inspection.application.port.TransactionRunner;
import java.time.Instant;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class HandleLevel15AssignmentCommand {
    private static final String CONSUMER_NAME = "inspection.level1_5_requested";
    private final ManageLevel15Assignments assignments;
    private final ProcessedEventStore processedEvents;
    private final TransactionRunner transactions;

    public void requested(EventEnvelope event, Level15AssignmentRequestedCommand command) {
        transactions.inReadCommittedTransaction(() -> {
            if (processedEvents.markProcessed(CONSUMER_NAME, event)) assignments.requested(command);
        });
    }

    public void cancelled(EventEnvelope event, String contract, String milestone, Instant cancelledAt, String correlation) {
        transactions.inReadCommittedTransaction(() -> {
            if (processedEvents.markProcessed(CONSUMER_NAME, event))
                assignments.cancel(contract, milestone, cancelledAt, correlation, event.eventId().toString());
        });
    }
}
