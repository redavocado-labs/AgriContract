package com.agricontract.contract.domain.model.milestone;

/** How a milestone reached SETTLED: golden-flow-api.yaml MilestoneSettlementView.path (D164). */
public enum SettlementPath {
    /** The buyer confirmed the receipt. */
    CLEAN_CONFIRMED,
    /** The confirm window passed without a buyer action (confirmedBy SYSTEM_TIMEOUT). */
    CLEAN_AUTO_CONFIRMED,
    /** A QUANTITY flag the seller left unanswered: settled on the buyer's weight (D82). */
    SELLER_SILENT_QUANTITY,
    /**
     * The confirmed inspection report decided it: a mandatory inspection found the goods CONFORMING (D77), or the
     * RemedyDecision of a CONTESTED milestone applied its computedResolution (D81/D83, remedy.finalized).
     */
    INSPECTION_RESOLVED,
    /** One party conceded the dispute (D57, D92). */
    CONCEDED,
    /** The parties agreed the amount that ends the dispute (D57). */
    MUTUAL_SETTLEMENT,
    /** A final force majeure approval left nothing to deliver; the locked batch goes back to the buyer (D127). */
    FORCE_MAJEURE,
    /** The RemedyDecision of a NON_DELIVERY or FAILURE_TO_RECEIVE case settled a milestone never received (D125). */
    BREACH_DECISION
}
