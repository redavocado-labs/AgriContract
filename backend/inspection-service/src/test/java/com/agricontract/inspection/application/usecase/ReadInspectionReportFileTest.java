package com.agricontract.inspection.application.usecase;

import com.agricontract.inspection.application.dto.FileContent;
import com.agricontract.inspection.application.exception.Level2IntakeException;
import com.agricontract.inspection.application.port.*;
import com.agricontract.inspection.testsupport.DirectTransactionRunner;
import java.time.Clock;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class ReadInspectionReportFileTest {
    final Level2Identity identity=mock(Level2Identity.class);
    final ReportFileAccessStore reports=mock(ReportFileAccessStore.class);
    final ReportFileDownloads files=mock(ReportFileDownloads.class);
    final OrganizationMemberships members=mock(OrganizationMemberships.class);
    final ReadInspectionReportFile usecase=new ReadInspectionReportFile(identity,reports,files,members,new DirectTransactionRunner(),Clock.systemUTC());
    final String actor=id(), owner=id(), contract=id(), milestone=id(), file=id(), report=id(), buyer=id(), seller=id();
    static String id() { return UUID.randomUUID().toString(); }
    void role(String role) { when(identity.current()).thenReturn(new Level2Identity.Actor(actor,Set.of(role))); }
    ReportFileAccessStore.BoundReport bound(String status, String inspector, String b, String s) {
        return new ReportFileAccessStore.BoundReport(report,file,"LEVEL_1_5",status,inspector,b,s);
    }
    void row(ReportFileAccessStore.BoundReport row) { when(reports.find(contract,milestone,file)).thenReturn(Optional.of(row)); }
    void download() { when(files.read(file)).thenReturn(new FileContent("image/png",new byte[]{1,2})); }

    @Test void inspectorMustOwnBoundReportAndCrossContractIsNotFound() {
        role("INSPECTOR"); row(bound("CONFIRMED",owner,buyer,seller));
        assertThatThrownBy(() -> usecase.read(contract,milestone,file)).hasMessage("FORBIDDEN");
        verifyNoInteractions(files);
        row(bound("CONFIRMED",actor,buyer,seller)); download();
        assertThat(usecase.read(contract,milestone,file).fileId()).isEqualTo(file);
        assertThatThrownBy(() -> usecase.read(id(),milestone,file)).isInstanceOf(Level2IntakeException.class).hasMessage("REPORT_FILE_NOT_FOUND");
    }
    @Test void partiesNeedConfirmedReportAndCurrentMembershipOfEitherOrganization() {
        role("BUYER"); row(bound("PENDING_REVIEW",owner,buyer,seller));
        assertThatThrownBy(() -> usecase.read(contract,milestone,file)).hasMessage("FORBIDDEN");
        row(bound("CONFIRMED",owner,null,null));
        assertThatThrownBy(() -> usecase.read(contract,milestone,file)).hasMessage("FORBIDDEN");
        row(bound("CONFIRMED",owner,buyer,seller));
        when(members.find(actor)).thenReturn(Optional.empty(),Optional.of(new OrganizationMemberships.Membership(id(),false)),
                Optional.of(new OrganizationMemberships.Membership(seller,false)));
        for(int i=0;i<2;i++) assertThatThrownBy(() -> usecase.read(contract,milestone,file)).hasMessage("FORBIDDEN");
        download(); assertThat(usecase.read(contract,milestone,file).bytes()).containsExactly(1,2);
    }
    @Test void failureNeverRecordsReadAndOnlyOperatorCanDownloadLevel2() {
        role("ARBITRATOR");
        assertThatThrownBy(() -> usecase.downloadLevel2(report)).hasMessage("FORBIDDEN");
        role("OPERATOR"); var row=bound("CONFIRMED",owner,buyer,seller);
        when(reports.findLevel2(report)).thenReturn(Optional.of(row));
        when(files.read(file)).thenThrow(new Level2IntakeException(503,"DEPENDENCY_UNAVAILABLE"));
        assertThatThrownBy(() -> usecase.downloadLevel2(report)).hasMessage("DEPENDENCY_UNAVAILABLE");
        verify(reports,never()).recordRead(any(),any(),any(),any(),any(),any());
    }
}
