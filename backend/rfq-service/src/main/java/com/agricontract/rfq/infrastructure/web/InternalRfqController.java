package com.agricontract.rfq.infrastructure.web;

import com.agricontract.rfq.application.dto.RfqSummaryView;
import com.agricontract.rfq.application.usecase.ReadRfqs;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

/** getRfqSummaryInternal: service-to-service, for conversation-service (D150 adds buyerOrganizationId). */
@RestController
public class InternalRfqController {

    private final ReadRfqs reads;

    public InternalRfqController(ReadRfqs reads) {
        this.reads = reads;
    }

    @GetMapping("/internal/v1/rfqs/{rfqId}/summary")
    public RfqSummaryView getRfqSummaryInternal(@PathVariable UUID rfqId) {
        return reads.summary(rfqId);
    }
}
