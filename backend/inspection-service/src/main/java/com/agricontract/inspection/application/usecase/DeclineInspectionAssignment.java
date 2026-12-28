package com.agricontract.inspection.application.usecase;

import com.agricontract.inspection.application.exception.Level2OperationException;
import com.agricontract.inspection.application.port.AssignmentDeclineReceipts;
import com.agricontract.inspection.application.port.Level2Identity;
import com.agricontract.inspection.application.port.TransactionRunner;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import static com.agricontract.inspection.application.exception.Level2OperationException.Code.*;

@Service
@RequiredArgsConstructor
public class DeclineInspectionAssignment {
    private final Level2Identity identity;
    private final TransactionRunner transactions;
    private final AssignmentDeclineReceipts receipts;
    private final ManageLevel15Assignments assignments;

    public void decline(String commissionId, String key, String reason) {
        var actor = Level2Access.require(identity, "INSPECTOR");
        Level2Access.id(commissionId); Level2Access.id(key);
        if (reason == null || reason.isEmpty() || reason.codePointCount(0, reason.length()) > 500)
            throw new Level2OperationException(VALIDATION_ERROR);
        String commission = UUID.fromString(commissionId).toString();
        String canonicalKey = UUID.fromString(key).toString();
        transactions.inReadCommittedTransaction(() -> {
            var receipt = receipts.claim(actor.id(), canonicalKey, commission, reason);
            if (!commission.equals(receipt.commissionId()) || !reason.equals(receipt.reason()))
                throw new Level2OperationException(IDEMPOTENCY_KEY_REUSED);
            if (receipt.completed()) return;
            assignments.decline(commission, actor.id(), canonicalKey);
            receipts.complete(actor.id(), canonicalKey);
        });
    }
}
