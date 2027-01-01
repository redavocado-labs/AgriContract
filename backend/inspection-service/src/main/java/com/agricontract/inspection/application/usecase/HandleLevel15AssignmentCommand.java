package com.agricontract.inspection.application.usecase;

import com.agricontract.inspection.application.dto.Level15AssignmentRequestedCommand;
import com.agricontract.inspection.application.dto.Level15AssignmentCancelledCommand;
import com.agricontract.inspection.application.dto.StaffAccountChangedCommand;
import com.agricontract.inspection.application.port.ProcessedEvents;
import com.agricontract.inspection.application.port.TransactionRunner;
import com.agricontract.inspection.application.port.DeadLetterProposals;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class HandleLevel15AssignmentCommand {
    private final ManageLevel15Assignments assignments;
    private final ProcessedEvents processedEvents;
    private final TransactionRunner transactions;
    private final DeadLetterProposals deadLetters;

    public void requested(Level15AssignmentRequestedCommand command) {
        transactions.inReadCommittedTransaction(() -> {
            if (processedEvents.claim(command.eventId(), command.eventType())) assignments.requested(command);
        });
    }

    public void cancelled(Level15AssignmentCancelledCommand command) {
        transactions.inReadCommittedTransaction(() -> {
            if (processedEvents.claim(command.eventId(), command.eventType()))
                assignments.cancel(command.contractId(), command.milestoneId(), command.cancelledAt(),
                        command.correlationId(), command.eventId().toString());
        });
    }

    public void staffChanged(StaffAccountChangedCommand command) {
        transactions.inReadCommittedTransaction(() -> {
            if (processedEvents.claim(command.eventId(), command.eventType())) {
                assignments.staffChanged(command);
                if (command.action() == StaffAccountChangedCommand.Action.LOCKED)
                    deadLetters.cancelForLockedStaff(command.userId(), command.eventId());
            }
        });
    }
}
