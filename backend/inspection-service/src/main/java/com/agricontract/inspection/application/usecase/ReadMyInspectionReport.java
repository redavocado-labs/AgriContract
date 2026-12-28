package com.agricontract.inspection.application.usecase;

import com.agricontract.inspection.application.exception.Level2OperationException;
import com.agricontract.inspection.application.port.InspectorReportQuery;
import com.agricontract.inspection.application.port.Level2Identity;
import com.agricontract.inspection.application.port.TransactionRunner;
import com.agricontract.inspection.application.readmodel.MyInspectionReport;
import org.springframework.stereotype.Service;
import static com.agricontract.inspection.application.exception.Level2OperationException.Code.*;

@Service
public class ReadMyInspectionReport {
    private final Level2Identity identity;
    private final InspectorReportQuery reports;
    private final TransactionRunner transactions;

    public ReadMyInspectionReport(Level2Identity identity, InspectorReportQuery reports, TransactionRunner transactions) {
        this.identity = identity;
        this.reports = reports;
        this.transactions = transactions;
    }

    public MyInspectionReport read(String commissionId) {
        var actor = Level2Access.require(identity, "INSPECTOR");
        Level2Access.id(commissionId);
        return transactions.inReadOnlyTransaction(() -> {
            var row = reports.find(commissionId, actor.id()).orElseThrow(() -> new Level2OperationException(REPORT_NOT_FOUND));
            if (!actor.id().equals(row.inspectorId())) throw new Level2OperationException(FORBIDDEN);
            if (row.report() == null) throw new Level2OperationException(REPORT_NOT_FOUND);
            return row.report();
        });
    }
}
