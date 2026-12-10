package com.agricontract.inspection.application.usecase;

import com.agricontract.inspection.application.port.ReportAttachmentConfirmation;
import com.agricontract.inspection.application.port.ReportSubmissionIdempotency;
import com.agricontract.inspection.domain.model.InspectionSettlementResultV1;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/** Confirms atomically, then attempts attachment acknowledgement outside the report transaction. */
@Service
@RequiredArgsConstructor
public class SubmitLevel15Report {
    private final ConfirmLevel15Report confirmation;
    private final InspectorEligibilityGate eligibility;
    private final ReportSubmissionIdempotency receipts;
    private final ReportAttachmentConfirmation attachments;

    public void submit(String contract, String milestone, String file, String content,
                       InspectionSettlementResultV1 result, String key) {
        confirmation.confirmIdempotent(contract, milestone, file, content, result, key, eligibility, receipts);
        attachments.confirmOne(file);
    }
}
