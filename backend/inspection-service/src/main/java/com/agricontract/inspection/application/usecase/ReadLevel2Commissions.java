package com.agricontract.inspection.application.usecase;

import com.agricontract.inspection.application.dto.Level2Operations.CommissionDetails;
import com.agricontract.inspection.application.exception.Level2OperationException;
import com.agricontract.inspection.application.port.*;
import java.util.List;
import java.util.Set;
import static com.agricontract.inspection.application.exception.Level2OperationException.Code.*;

public final class ReadLevel2Commissions {
    private static final Set<String> STATUSES = Set.of("REQUESTED", "CASE_ID_CONFIRMED", "REPORT_UNDER_REVIEW", "CONFIRMED");
    private final Level2CommissionQuery commissions;
    private final Level2Identity identity;
    private final TransactionRunner transactions;
    public ReadLevel2Commissions(Level2CommissionQuery commissions, Level2Identity identity, TransactionRunner transactions) {
        this.commissions = commissions; this.identity = identity; this.transactions = transactions;
    }
    public CommissionDetails status(String contractId, String milestoneId) {
        var actor = Level2Access.authenticated(identity);
        Level2Access.id(contractId); Level2Access.id(milestoneId);
        boolean staff = actor.hasRole("ARBITRATOR") || actor.hasRole("OPERATOR");
        if (!staff && !actor.hasRole("BUYER") && !actor.hasRole("SELLER")) throw new Level2OperationException(FORBIDDEN);
        return transactions.inReadOnlyTransaction(() -> {
            var row = commissions.latest(contractId, milestoneId).orElseThrow(
                    () -> new Level2OperationException(staff ? LEVEL2_COMMISSION_NOT_FOUND : FORBIDDEN));
            boolean party = (actor.hasRole("BUYER") && actor.id().equals(row.buyerId()))
                    || (actor.hasRole("SELLER") && actor.id().equals(row.sellerId()));
            if (!staff && !party) throw new Level2OperationException(FORBIDDEN);
            return row;
        });
    }
    public List<CommissionDetails> list(String status) {
        return list(status, null);
    }
    public List<CommissionDetails> list(String status, String q) {
        Level2Access.require(identity, "OPERATOR");
        if (status != null && !STATUSES.contains(status)) throw new Level2OperationException(VALIDATION_ERROR);
        if (q != null && (q.isEmpty() || q.codePointCount(0, q.length()) > 100))
            throw new Level2OperationException(VALIDATION_ERROR);
        return transactions.inReadOnlyTransaction(() -> commissions.list(status, q));
    }
}
