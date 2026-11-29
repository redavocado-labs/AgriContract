package com.agricontract.bank.infrastructure.messaging;

import com.agricontract.bank.application.port.SuspiciousReportPublisher;
import com.agricontract.bank.domain.model.SuspiciousTransactionReport;
import com.agricontract.eventing.EventEnvelope;
import com.agricontract.eventing.outbox.OutboxWriter;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.UUID;

@Component
@RequiredArgsConstructor
public class OutboxSuspiciousReportPublisher implements SuspiciousReportPublisher {

    @Override
    public void created(SuspiciousTransactionReport report, String reportHash, String correlationId) {
        outbox.append(new EventEnvelope(UUID.randomUUID(), "bank.suspicious_report_created", 1, report.createdAt(),
                OutboxLedgerResultPublisher.PRODUCER, report.reportId(), correlationId, report.sourceEventId(), null,
                Map.of("buyerId", report.buyerId(), "sellerId", report.sellerId(),
                        "windowEnd", report.windowEnd().toString(), "reportHash", reportHash)));
    }

    private final OutboxWriter outbox;
}
