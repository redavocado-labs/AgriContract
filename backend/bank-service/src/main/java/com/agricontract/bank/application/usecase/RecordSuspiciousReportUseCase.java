package com.agricontract.bank.application.usecase;

import com.agricontract.bank.application.dto.StructuringPatternDetected;
import com.agricontract.bank.application.port.SuspiciousReportPublisher;
import com.agricontract.bank.application.port.SuspiciousReportRepository;
import com.agricontract.bank.application.port.TransactionRunner;
import com.agricontract.bank.domain.model.SuspiciousTransactionReport;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class RecordSuspiciousReportUseCase {

    private final SuspiciousReportRepository reports;
    private final SuspiciousReportPublisher publisher;
    private final TransactionRunner transactions;
    private final Clock clock;

    public void execute(StructuringPatternDetected command) {
        var report = new SuspiciousTransactionReport(UUID.randomUUID().toString(), command.sourceEventId(),
                command.buyerId(), command.sellerId(), command.contractIds(), command.nearThresholdCount(),
                command.windowStart(), command.windowEnd(), command.detectedAt(), clock.instant());
        transactions.inTransaction(() -> reports.append(report)
                .ifPresent(hash -> publisher.created(report, hash, command.correlationId())));
    }
}
