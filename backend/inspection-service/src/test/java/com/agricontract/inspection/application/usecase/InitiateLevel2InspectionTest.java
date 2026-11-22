package com.agricontract.inspection.application.usecase;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
import com.agricontract.inspection.application.usecase.InitiateLevel2Inspection.*;
import com.agricontract.inspection.testsupport.DirectTransactionRunner;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class InitiateLevel2InspectionTest {
    private final String actor = UUID.randomUUID().toString(), contract = UUID.randomUUID().toString();
    private final String buyer = UUID.randomUUID().toString(), seller = UUID.randomUUID().toString();
    private final Contracts contracts = mock(Contracts.class);
    private final VerifiedEmails emails = mock(VerifiedEmails.class);
    private final OrganizationDirectory orgs = mock(OrganizationDirectory.class);
    private final Commissions commissions = mock(Commissions.class);
    private final Events events = mock(Events.class);
    private ActorContext actors = () -> new Actor(actor, true);
    @BeforeEach void setup() {
        when(contracts.get(contract)).thenReturn(new ContractSnapshot(true, "Signed Org", buyer, seller));
        when(emails.get(buyer)).thenReturn("buyer@example.org");
        when(emails.get(seller)).thenReturn("seller@example.org");
        when(orgs.contact("Signed Org")).thenReturn("contact@example.org");
    }
    private InitiateLevel2Inspection usecase() {
        return new InitiateLevel2Inspection(actors, contracts, emails, orgs, commissions, events,
                new DirectTransactionRunner(), Clock.fixed(Instant.parse("2026-01-01T00:00:00Z"), ZoneOffset.UTC), "intake@example.org");
    }
    @Test void createsCommissionWithSignedOrgAndBothMessages() {
        var result = usecase().execute(contract, VerificationType.ARBITRATOR_AD_HOC, "certificate");
        assertThat(result.org()).isEqualTo("Signed Org");
        assertThat(result.verification().verifiedBy()).isEqualTo(actor);
        verify(commissions).insert(result);
        verify(events).append(eq(result), argThat(r -> r.size() == 3 && r.get(2).userId() == null
                && r.get(2).role().equals("INSPECTOR")), eq("intake@example.org"), anyString());
    }
    @Test void rejectsUnauthorizedBeforeReadingContract() {
        actors = () -> new Actor(actor, false);
        assertThatThrownBy(() -> usecase().execute(contract, VerificationType.ARBITRATOR_AD_HOC, "ref")).isInstanceOf(SecurityException.class);
        verifyNoInteractions(contracts);
    }
    @Test void rejectsIneligibleOrMissingOrganization() {
        when(contracts.get(contract)).thenReturn(new ContractSnapshot(false, "Signed Org", buyer, seller), new ContractSnapshot(true, null, buyer, seller));
        assertThatThrownBy(() -> usecase().execute(contract, VerificationType.ARBITRATOR_AD_HOC, "ref")).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> usecase().execute(contract, VerificationType.ARBITRATOR_AD_HOC, "ref")).isInstanceOf(IllegalArgumentException.class);
        verifyNoInteractions(commissions, events);
    }
    @Test void majorRequiresTrustedMembership() {
        assertThatThrownBy(() -> usecase().execute(contract, VerificationType.HARDCODED_MAJOR, null)).isInstanceOf(IllegalArgumentException.class);
        when(orgs.isMajor("Signed Org")).thenReturn(true);
        assertThat(usecase().execute(contract, VerificationType.HARDCODED_MAJOR, null).verification().reference()).isNull();
    }
    @Test void evidenceRequiredForManualVerification() {
        for (var type : new VerificationType[] { VerificationType.BOA_VERIFIED, VerificationType.ARBITRATOR_AD_HOC }) {
            assertThatThrownBy(() -> usecase().execute(contract, type, " ")).isInstanceOf(IllegalArgumentException.class);
            assertThat(usecase().execute(contract, type, "certificate").verification().reference()).isEqualTo("certificate");
        }
    }
    @Test void missingRecipientsFailBeforePersistence() {
        when(emails.get(buyer)).thenReturn(null, "buyer@example.org");
        assertThatThrownBy(() -> usecase().execute(contract, VerificationType.ARBITRATOR_AD_HOC, "ref")).isInstanceOf(IllegalArgumentException.class);
        when(orgs.contact("Signed Org")).thenReturn(null);
        assertThatThrownBy(() -> usecase().execute(contract, VerificationType.ARBITRATOR_AD_HOC, "ref")).isInstanceOf(IllegalArgumentException.class);
        verifyNoInteractions(commissions, events);
    }
}
