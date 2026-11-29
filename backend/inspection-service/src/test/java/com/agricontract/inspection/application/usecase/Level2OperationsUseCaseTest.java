package com.agricontract.inspection.application.usecase;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
import com.agricontract.inspection.Level2Fixtures;
import com.agricontract.inspection.application.dto.Level2Operations.*;
import com.agricontract.inspection.application.exception.Level2OperationException;
import com.agricontract.inspection.application.port.*;
import com.agricontract.inspection.testsupport.DirectTransactionRunner;
import java.time.Clock;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class Level2OperationsUseCaseTest {
    private final Level2OrganisationRepository organisations = mock(Level2OrganisationRepository.class);
    private final Level2OrganisationIdempotency idempotency = mock(Level2OrganisationIdempotency.class);
    private final Level2CommissionQuery commissions = mock(Level2CommissionQuery.class);
    private final AtomicReference<Level2Identity.Actor> actor = new AtomicReference<>();
    private final ManageLevel2Organisations manage = new ManageLevel2Organisations(organisations,idempotency,actor::get,new DirectTransactionRunner(),Clock.systemUTC());
    private final ReadLevel2Commissions reads = new ReadLevel2Commissions(commissions,actor::get,new DirectTransactionRunner());
    private final Create create = new Create("Signed Org","org@example.org","cert","ILAC",null);
    private final Update update = new Update(Change.absent(),Change.absent(),Change.absent(),Change.of(null),Change.absent());
    @Test void directCallsRequireAuthenticatedPrincipalForEveryOperation() {
        fails(() -> manage.list(),"UNAUTHORIZED"); fails(() -> manage.active("org"),"UNAUTHORIZED");
        fails(() -> manage.create("key",create),"UNAUTHORIZED");fails(() -> manage.update(Level2Fixtures.uuid(),"key",update),"UNAUTHORIZED");
        fails(() -> reads.list(null),"UNAUTHORIZED");fails(() -> reads.status(Level2Fixtures.uuid(),Level2Fixtures.uuid()),"UNAUTHORIZED");
        verifyNoInteractions(organisations,idempotency,commissions);
    }
    @ParameterizedTest @ValueSource(strings={"BUYER","SELLER","OPERATOR","ARBITRATOR","INSPECTOR"})
    void mutationsCannotBypassAdminAuthorizationThroughDirectInvocation(String role) {
        actor.set(new Level2Identity.Actor(Level2Fixtures.uuid(),Set.of(role)));
        fails(() -> manage.create("key",create),"FORBIDDEN");fails(() -> manage.update(Level2Fixtures.uuid(),"key",update),"FORBIDDEN");
        verifyNoInteractions(organisations,idempotency);
    }
    @Test void activeLookupRequiresInternalIdentityEvenForAdmin() {
        actor.set(new Level2Identity.Actor(Level2Fixtures.uuid(),Set.of("ADMIN")));
        fails(() -> manage.active("Signed Org"),"FORBIDDEN"); verifyNoInteractions(organisations);
        actor.set(new Level2Identity.Actor("internal-service",Set.of("INTERNAL_LEVEL2_LOOKUP")));
        when(organisations.findActive("Signed Org")).thenReturn(Optional.empty());
        fails(() -> manage.active(" Signed Org "),"LEVEL2_ORG_NOT_ALLOWED");
    }
    @ParameterizedTest @ValueSource(strings={"ADMIN","ARBITRATOR","INSPECTOR","BUYER","SELLER"})
    void commissionListingIsOperatorOnlyForDirectCalls(String role) {
        actor.set(new Level2Identity.Actor(Level2Fixtures.uuid(),Set.of(role)));
        fails(() -> reads.list(null),"FORBIDDEN");verifyNoInteractions(commissions);
    }
    @Test void ownershipUsesCurrentPrincipalAndItsCorrespondingRole() {
        var c = Level2Fixtures.commission();var r = c.request();
        var row = new CommissionDetails(c.id(),r.contractId(),r.milestoneId(),r.buyerId(),r.sellerId(),r.org(),"REQUESTED",r.requestedAt(),c.reportDueAt(),null,null);
        when(commissions.latest(r.contractId(),r.milestoneId())).thenReturn(Optional.of(row));
        actor.set(new Level2Identity.Actor(r.buyerId(),Set.of("BUYER")));
        assertThat(reads.status(r.contractId(),r.milestoneId())).isEqualTo(row);
        actor.set(new Level2Identity.Actor(r.buyerId(),Set.of("SELLER")));
        fails(() -> reads.status(r.contractId(),r.milestoneId()),"FORBIDDEN");
        actor.set(new Level2Identity.Actor(Level2Fixtures.uuid(),Set.of("BUYER")));
        fails(() -> reads.status(r.contractId(),r.milestoneId()),"FORBIDDEN");
        actor.set(new Level2Identity.Actor(Level2Fixtures.uuid(),Set.of("ARBITRATOR")));
        assertThat(reads.status(r.contractId(),r.milestoneId())).isEqualTo(row);
    }
    @Test void validationAndIdempotencyDecisionsBelongToApplication() {
        actor.set(new Level2Identity.Actor(Level2Fixtures.uuid(),Set.of("ADMIN")));
        fails(() -> manage.create("key",new Create(" ","org@example.org","cert","ILAC",null)),"VALIDATION_ERROR");
        fails(() -> manage.update(Level2Fixtures.uuid(),"key",new Update(Change.absent(),Change.absent(),Change.absent(),Change.absent(),Change.absent())),"VALIDATION_ERROR");
        when(idempotency.fingerprint("create",create)).thenReturn("new");
        when(idempotency.claim(actor.get().id(),"key","new")).thenReturn(new Level2OrganisationIdempotency.Claim("old",null));
        fails(() -> manage.create("key",create),"IDEMPOTENCY_KEY_REUSED");
        verifyNoInteractions(organisations);
    }
    private static void fails(Runnable action,String code) {
        assertThatThrownBy(action::run).isInstanceOf(Level2OperationException.class).hasMessage(code);
    }
}
