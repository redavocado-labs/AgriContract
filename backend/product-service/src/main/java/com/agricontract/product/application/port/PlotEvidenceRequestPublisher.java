package com.agricontract.product.application.port;

import com.agricontract.product.domain.model.PlotRegistryEntry;
import com.agricontract.product.domain.model.PlotReview;
import com.agricontract.product.domain.model.vo.PlotReviewDecision;

/**
 * notification.plot_evidence_requested (notification-commands.yaml plotEvidenceRequested, D104 MSG26): mails the
 * seller that the Operator wants more evidence on a plot. Written in the transaction of the decision, once per
 * REQUEST_EVIDENCE.
 */
public interface PlotEvidenceRequestPublisher {

    void evidenceRequested(PlotReview review, PlotRegistryEntry plot, String recipientEmail,
                           PlotReviewDecision decision);
}
