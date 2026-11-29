package com.agricontract.bank.application.port;

import com.agricontract.bank.domain.model.SuspiciousTransactionReport;

public interface SuspiciousReportPublisher {

    void created(SuspiciousTransactionReport report, String reportHash, String correlationId);
}
