package com.agricontract.inspection.application.usecase;

import com.agricontract.inspection.application.exception.Level2IntakeException;
import com.agricontract.inspection.application.port.*;
import com.agricontract.inspection.application.port.ReportFileAccessStore.BoundReport;
import com.agricontract.inspection.application.readmodel.ReportFileDownload;
import java.time.Clock;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class ReadInspectionReportFile {
    private final Level2Identity identity;
    private final ReportFileAccessStore reports;
    private final ReportFileDownloads files;
    private final OrganizationMemberships memberships;
    private final TransactionRunner transactions;
    private final Clock clock;

    public ReportFileDownload read(String contractId, String milestoneId, String fileId) {
        var actor = Level2Access.authenticated(identity);
        String role = role(actor);
        String contract = id(contractId), milestone = id(milestoneId), file = id(fileId);
        var report = transactions.inReadOnlyTransaction(() -> reports.find(contract, milestone, file).orElseThrow(ReadInspectionReportFile::missing));
        if (role.equals("INSPECTOR")) {
            if (!actor.id().equals(report.inspectorId())) forbidden();
        } else if (role.equals("BUYER") || role.equals("SELLER")) {
            if (!report.status().equals("CONFIRMED")
                    || (report.buyerOrganizationId() == null && report.sellerOrganizationId() == null)) forbidden();
            var member = memberships.find(actor.id()).orElseThrow(() -> new Level2IntakeException(403, "FORBIDDEN"));
            if (!member.organizationId().equals(report.buyerOrganizationId())
                    && !member.organizationId().equals(report.sellerOrganizationId())) forbidden();
        }
        return download(report, contract, milestone, actor.id(), role);
    }

    public ReportFileDownload downloadLevel2(String reportId) {
        var actor = Level2Access.require(identity, "OPERATOR");
        String reportKey = id(reportId);
        var report = transactions.inReadOnlyTransaction(() -> reports.findLevel2(reportKey).orElseThrow(ReadInspectionReportFile::missing));
        return download(report, null, null, actor.id(), "OPERATOR");
    }

    private ReportFileDownload download(BoundReport report, String contract, String milestone, String actor, String role) {
        // Download outside database locks. Failures never produce an opening or a successful-read audit.
        var content = files.read(report.fileId());
        transactions.inTransaction(() -> reports.recordRead(report, contract, milestone, actor, role, clock.instant()));
        return new ReportFileDownload(report.fileId(), content.contentType(), content.bytes());
    }
    private static String role(Level2Identity.Actor actor) {
        for (String role : new String[]{"OPERATOR", "ARBITRATOR", "INSPECTOR", "BUYER", "SELLER"})
            if (actor.hasRole(role)) return role;
        throw new Level2IntakeException(403, "FORBIDDEN");
    }
    private static String id(String value) { Level2Access.id(value); return UUID.fromString(value).toString(); }
    private static Level2IntakeException missing() { return new Level2IntakeException(404, "REPORT_FILE_NOT_FOUND"); }
    private static void forbidden() { throw new Level2IntakeException(403, "FORBIDDEN"); }
}
