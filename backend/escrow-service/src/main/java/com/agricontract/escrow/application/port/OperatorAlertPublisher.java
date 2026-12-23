package com.agricontract.escrow.application.port;

import com.agricontract.escrow.domain.model.DepositLeg;
import com.agricontract.escrow.domain.model.RemedyLeg;

import java.time.Instant;

/**
 * Staff-only notification commands of escrow (#609, D93; notification-commands.yaml). No recipients: notification-
 * service mails notification.operatorEmail. Must run inside the caller's transaction.
 */
public interface OperatorAlertPublisher {

    /** notification.escrow_leg_alert_requested stages (D68). */
    enum DepositLegStage {
        /** The leg waits on the bank longer than escrow.leg-monitor.stuck-after. */
        STUCK,
        /** A leg alerted STUCK got its bank result. */
        RESOLVED,
        /** A return failed and no resend is left. */
        RETURN_EXHAUSTED
    }

    /**
     * notification.escrow_leg_alert_requested (D68). bankCommandEventId is what OPERATOR greps in the bank log; since
     * is when the wait began, or the last failed return for RETURN_EXHAUSTED.
     */
    void depositLeg(DepositLeg leg, DepositLegStage stage, String bankCommandEventId, Instant since,
                    String correlationId, String causationId);

    /**
     * notification.escrow_remedy_leg_alert_requested: the leg was refused with no resend left. party is the payee
     * role, since the time of the last refusal.
     */
    void remedyLegFailed(RemedyLeg leg, String party, Instant since, String correlationId, String causationId);

    /** notification.escrow_remedy_rejected_requested: the whole decision was refused, no bank command sent. */
    void remedyRejected(String contractId, String remedyDecisionId, String reason, Instant rejectedAt,
                        String correlationId, String causationId);
}
