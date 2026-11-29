package com.agricontract.inspection.application.port;

/** Explicit integration boundaries. Neither a stale commission nor a guessed encoding satisfies them. */
public interface Level2ReviewContracts {
    interface Operator { String requireOperator(); }
    interface CurrentContext {
        /** Verify current BUYER_RECEIVED/CONTESTED, COFFEE and signed organisation for these exact IDs.
         * Called under the report/commission transaction. Missing context must fail closed. */
        void requireReviewable(Level2IntakeStore.Commission commission);
    }
    interface HashComposition {
        /** No default encoding exists for LEVEL_2 actorOrSourceIdentity in the frozen contract. */
        void requireApprovedEncoding();
    }
}
