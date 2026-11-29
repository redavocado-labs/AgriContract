package com.agricontract.bank.application.port;

import com.agricontract.bank.domain.model.SuspiciousTransactionReport;

import java.util.Optional;

public interface SuspiciousReportRepository {

    // Returns the stored hash for a new report, or empty for a previously reported event or pair/window.
    Optional<String> append(SuspiciousTransactionReport report);
}
