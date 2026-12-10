package com.agricontract.inspection.infrastructure.web;

import com.agricontract.inspection.application.usecase.ConfirmLevel15Report;
import com.agricontract.inspection.application.usecase.SubmitLevel15Report;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.server.ResponseStatusException;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class ReportSubmissionControllerTest {
    private final SubmitLevel15Report submission = mock(SubmitLevel15Report.class);
    private final ReportSubmissionController controller = new ReportSubmissionController(submission);
    private final UUID contract = UUID.randomUUID(), milestone = UUID.randomUUID();

    @Test void validBodyAndKeyReachUseCaseUnchanged() {
        String body = new InspectionReportSubmissionParserTest().valid();
        var parsed = new InspectionReportSubmissionParser().parse(body);
        var request = new MockHttpServletRequest();
        request.addHeader("Idempotency-Key", "same-key");
        controller.submit(contract, milestone, body, request);
        verify(submission).submit(contract.toString(), milestone.toString(), parsed.reportFileId(), body, parsed.normalizedResult(), "same-key");
    }

    @Test void duplicateHeadersAreRejectedBeforeApplicationWork() {
        var request = new MockHttpServletRequest();
        request.addHeader("Idempotency-Key", "one");
        request.addHeader("Idempotency-Key", "two");
        assertThatThrownBy(() -> controller.submit(contract, milestone, "{}", request))
                .isInstanceOfSatisfying(ResponseStatusException.class, e -> {
                    assertThat(e.getStatusCode().value()).isEqualTo(400);
                    assertThat(e.getReason()).isEqualTo("VALIDATION_ERROR");
                });
        verifyNoInteractions(submission);
    }

    @Test void idempotencyConflictKeepsHttpErrorMapping() {
        var request = new MockHttpServletRequest();
        request.addHeader("Idempotency-Key", "key");
        doThrow(new ConfirmLevel15Report.IdempotencyConflict()).when(submission)
                .submit(anyString(), anyString(), anyString(), anyString(), any(), anyString());
        assertThatThrownBy(() -> controller.submit(contract, milestone, new InspectionReportSubmissionParserTest().valid(), request))
                .isInstanceOfSatisfying(ResponseStatusException.class, e -> {
                    assertThat(e.getStatusCode().value()).isEqualTo(409);
                    assertThat(e.getReason()).isEqualTo("REPORT_STATE_CONFLICT");
                });
    }
}
