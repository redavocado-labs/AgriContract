package com.agricontract.inspection;

import com.agricontract.inspection.application.port.ReportAttachmentConfirmation;
import com.agricontract.inspection.application.port.ReportSubmissionIdempotency;
import com.agricontract.inspection.application.usecase.*;
import com.agricontract.inspection.domain.model.InspectionSettlementResultV1;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class SubmitLevel15ReportTest {
    private final ConfirmLevel15Report confirmation = mock(ConfirmLevel15Report.class);
    private final InspectorEligibilityGate eligibility = mock(InspectorEligibilityGate.class);
    private final ReportSubmissionIdempotency receipts = mock(ReportSubmissionIdempotency.class);
    private final ReportAttachmentConfirmation attachments = mock(ReportAttachmentConfirmation.class);
    private final InspectionSettlementResultV1 result = mock(InspectionSettlementResultV1.class);
    private final SubmitLevel15Report submission = new SubmitLevel15Report(confirmation, eligibility, receipts, attachments);

    @Test void confirmsAttachmentOnlyAfterSuccessfulIdempotentConfirmationIncludingReplays() {
        when(confirmation.confirmIdempotent("c", "m", "f", "json", result, "key", eligibility, receipts)).thenReturn("report");
        submission.submit("c", "m", "f", "json", result, "key");
        submission.submit("c", "m", "f", "json", result, "key");
        var order = inOrder(confirmation, attachments);
        for (int attempt = 0; attempt < 2; attempt++) {
            order.verify(confirmation).confirmIdempotent("c", "m", "f", "json", result, "key", eligibility, receipts);
            order.verify(attachments).confirmOne("f");
        }
    }

    @Test void failedConfirmationDoesNotAcknowledgeAttachment() {
        when(confirmation.confirmIdempotent("c", "m", "f", "json", result, "key", eligibility, receipts))
                .thenThrow(new ConfirmLevel15Report.IdempotencyConflict());
        assertThatThrownBy(() -> submission.submit("c", "m", "f", "json", result, "key"))
                .isInstanceOf(ConfirmLevel15Report.IdempotencyConflict.class);
        verifyNoInteractions(attachments);
    }
}
