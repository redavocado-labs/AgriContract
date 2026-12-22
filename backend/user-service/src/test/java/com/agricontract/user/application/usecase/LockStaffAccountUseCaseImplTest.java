package com.agricontract.user.application.usecase;

import com.agricontract.user.application.dto.StaffAccountResponse;
import com.agricontract.user.application.dto.StaffLockCommand;
import com.agricontract.user.application.exception.IdempotencyKeyReusedException;
import com.agricontract.user.application.exception.IdentityProviderUnavailableException;
import com.agricontract.user.application.port.IdempotencyStore;
import com.agricontract.user.application.port.IdentityAccounts;
import com.agricontract.user.application.port.LockedStaffDenylist;
import com.agricontract.user.application.port.StaffAccountPublisher;
import com.agricontract.user.application.service.OrganizationReviewsOfLockedStaff;
import com.agricontract.user.domain.exception.LastAdminProtectedException;
import com.agricontract.user.domain.exception.SelfStaffLockException;
import com.agricontract.user.domain.exception.StaffAccountLockedException;
import com.agricontract.user.domain.model.UserProfile;
import com.agricontract.user.domain.model.vo.ContactInfo;
import com.agricontract.user.domain.model.vo.Role;
import com.agricontract.user.domain.model.vo.StaffAccountAction;
import com.agricontract.user.domain.model.vo.UserId;
import com.agricontract.user.domain.model.vo.VerificationStatus;
import com.agricontract.user.domain.repository.UserProfileRepository;
import com.agricontract.user.testsupport.DirectTransactionRunner;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class LockStaffAccountUseCaseImplTest {

    private static final Instant NOW = Instant.parse("2026-12-20T03:00:00Z");
    private static final String ACTOR = "0e66c774-e2dd-42fb-9d4c-d8e4a2d20250";
    private static final String OTHER_ADMIN = "7a1f3c52-9b4e-4d0a-8e6f-2c5b7d9e1a34";
    private static final String TARGET = "33eeb16a-f9e0-43ad-97fb-b350b1dfa942";
    private static final UUID KEY = UUID.fromString("9b1e6a52-3f4c-4d8e-a1b2-c3d4e5f60718");
    private static final String REASON = "Left the company on 19/12";

    private final UserProfileRepository users = mock(UserProfileRepository.class);
    private final IdentityAccounts identity = mock(IdentityAccounts.class);
    private final IdempotencyStore idempotency = mock(IdempotencyStore.class);
    private final StaffAccountPublisher publisher = mock(StaffAccountPublisher.class);
    private final LockedStaffDenylist denylist = mock(LockedStaffDenylist.class);
    private final OrganizationReviewsOfLockedStaff organizationReviews = mock(OrganizationReviewsOfLockedStaff.class);
    private LockStaffAccountUseCaseImpl useCase;

    @BeforeEach
    void setUp() {
        useCase = new LockStaffAccountUseCaseImpl(users, identity, idempotency, publisher,
                new DirectTransactionRunner(), Clock.fixed(NOW, ZoneOffset.UTC), denylist,
                organizationReviews);
        when(idempotency.claim(eq(ACTOR), anyString(), eq(KEY), anyString()))
                .thenReturn(IdempotencyStore.Outcome.FIRST);
        when(users.update(any())).thenAnswer(call -> call.getArgument(0));
        when(users.findUnlockedByRole(Role.ADMIN)).thenReturn(List.of(staff(ACTOR, Role.ADMIN, null),
                staff(OTHER_ADMIN, Role.ADMIN, null)));
    }

    @Test
    void lock_marksTheProfile_publishes_thenDisablesTheLoginLast() {
        stubTarget(staff(TARGET, Role.OPERATOR, null));

        StaffAccountResponse response = useCase.lock(command(TARGET));

        assertThat(response.enabled()).isFalse();
        assertThat(response.lockedAt()).isEqualTo(NOW);
        InOrder order = inOrder(users, organizationReviews, publisher, identity, denylist);
        order.verify(users).update(any());
        // design §13.1 (#836): the account's review proposals are cancelled in the lock's transaction
        order.verify(organizationReviews).cancelProposals(TARGET, ACTOR, NOW);
        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<UserProfile>> recipients = ArgumentCaptor.forClass(List.class);
        order.verify(publisher).staffAccountChanged(any(), eq(StaffAccountAction.LOCKED), eq(ACTOR), eq(REASON),
                eq(NOW), recipients.capture());
        order.verify(identity).disableAndLogout(TARGET);
        // D162: only after Keycloak, so a Keycloak failure leaves no denylist entry
        order.verify(denylist).add(TARGET);
        assertThat(recipients.getValue()).extracting(p -> p.getUserId().value()).containsExactly(OTHER_ADMIN);
        // Only an ADMIN target needs the ADMIN rows locked.
        verify(users, never()).findAdminsForUpdate();
    }

    @Test
    void lock_ownAccount_isForbiddenAndChangesNothing() {
        UserProfile self = staff(ACTOR, Role.ADMIN, null);
        stubTarget(self);
        when(users.findAdminsForUpdate()).thenReturn(List.of(self, staff(OTHER_ADMIN, Role.ADMIN, null)));

        assertThatThrownBy(() -> useCase.lock(command(ACTOR))).isInstanceOf(SelfStaffLockException.class);

        verify(users, never()).update(any());
        verifyNoInteractions(publisher, identity, denylist);
    }

    @Test
    void lock_lastActiveAdmin_isAConflict() {
        UserProfile target = staff(OTHER_ADMIN, Role.ADMIN, null);
        stubTarget(target);
        // The actor's own account is already locked (a token still alive): the target is the last active ADMIN.
        when(users.findAdminsForUpdate()).thenReturn(List.of(staff(ACTOR, Role.ADMIN, NOW.minusSeconds(60)),
                target));

        assertThatThrownBy(() -> useCase.lock(command(OTHER_ADMIN)))
                .isInstanceOf(LastAdminProtectedException.class);

        verify(users, never()).update(any());
        verifyNoInteractions(publisher, identity, denylist);
    }

    @Test
    void lock_anAdminWhileAnotherStaysActive_isAllowed() {
        UserProfile target = staff(OTHER_ADMIN, Role.ADMIN, null);
        stubTarget(target);
        when(users.findAdminsForUpdate()).thenReturn(List.of(staff(ACTOR, Role.ADMIN, null), target));

        assertThat(useCase.lock(command(OTHER_ADMIN)).enabled()).isFalse();

        verify(identity).disableAndLogout(OTHER_ADMIN);
    }

    @Test
    void lock_alreadyLocked_isANoOp() {
        Instant earlier = NOW.minusSeconds(3600);
        stubTarget(staff(TARGET, Role.INSPECTOR, earlier));

        StaffAccountResponse response = useCase.lock(command(TARGET));

        assertThat(response.lockedAt()).isEqualTo(earlier);
        verify(users, never()).update(any());
        verifyNoInteractions(publisher, identity, denylist, organizationReviews);
    }

    @Test
    void lock_tradingAccount_isNotFound() {
        stubTarget(staff(TARGET, Role.SELLER, null));

        assertThatThrownBy(() -> useCase.lock(command(TARGET))).isInstanceOf(NoSuchElementException.class);

        verifyNoInteractions(publisher, identity, denylist);
    }

    @Test
    void lock_unknownAccount_isNotFound() {
        when(users.findById(new UserId(TARGET))).thenReturn(Optional.empty());
        when(users.findByIdForUpdate(new UserId(TARGET))).thenReturn(Optional.empty());

        assertThatThrownBy(() -> useCase.lock(command(TARGET))).isInstanceOf(NoSuchElementException.class);
    }

    @Test
    void lock_replay_returnsTheCurrentStateWithoutAnotherEvent() {
        when(idempotency.claim(eq(ACTOR), eq(LockStaffAccountUseCaseImpl.LOCK), eq(KEY), anyString()))
                .thenReturn(IdempotencyStore.Outcome.REPLAY);
        stubTarget(staff(TARGET, Role.OPERATOR, NOW));

        assertThat(useCase.lock(command(TARGET)).enabled()).isFalse();

        verify(users, never()).update(any());
        verifyNoInteractions(publisher, identity, denylist);
    }

    @Test
    void lock_keyReusedForAnotherRequest_isRefused() {
        when(idempotency.claim(eq(ACTOR), eq(LockStaffAccountUseCaseImpl.LOCK), eq(KEY), anyString()))
                .thenReturn(IdempotencyStore.Outcome.CONFLICT);

        assertThatThrownBy(() -> useCase.lock(command(TARGET))).isInstanceOf(IdempotencyKeyReusedException.class);

        verifyNoInteractions(publisher, identity, denylist);
    }

    @Test
    void lock_keycloakDown_failsTheRequest() {
        stubTarget(staff(TARGET, Role.ARBITRATOR, null));
        doThrow(new IdentityProviderUnavailableException("down", null)).when(identity).disableAndLogout(TARGET);

        // In the real transaction this rolls back the profile, the key and the outbox rows (integration test).
        assertThatThrownBy(() -> useCase.lock(command(TARGET)))
                .isInstanceOf(IdentityProviderUnavailableException.class);
        verifyNoInteractions(denylist);
    }

    @Test
    void unlock_clearsTheLock_publishes_thenEnablesTheLogin() {
        stubTarget(staff(TARGET, Role.INSPECTOR, NOW.minusSeconds(3600)));

        StaffAccountResponse response = useCase.unlock(command(TARGET));

        assertThat(response.enabled()).isTrue();
        assertThat(response.lockedAt()).isNull();
        InOrder order = inOrder(users, publisher, identity, denylist);
        order.verify(users).update(any());
        order.verify(publisher).staffAccountChanged(any(), eq(StaffAccountAction.UNLOCKED), eq(ACTOR), eq(REASON),
                eq(NOW), any());
        order.verify(identity).enable(TARGET);
        order.verify(denylist).remove(TARGET);
        // design §13.1: unlocking restores no cancelled organization review proposal (#836)
        verifyNoInteractions(organizationReviews);
    }

    // Review of #965: a locked ADMIN whose token is still valid changes nothing.
    @Test
    void lockAndUnlock_byALockedAdmin_areForbidden_andChangeNothing() {
        when(users.findById(new UserId(ACTOR))).thenReturn(Optional.of(staff(ACTOR, Role.ADMIN, NOW.minusSeconds(60))));
        stubTarget(staff(TARGET, Role.OPERATOR, null));

        assertThatThrownBy(() -> useCase.lock(command(TARGET))).isInstanceOf(StaffAccountLockedException.class);
        assertThatThrownBy(() -> useCase.unlock(command(TARGET))).isInstanceOf(StaffAccountLockedException.class);

        verify(users, never()).update(any());
        verifyNoInteractions(idempotency, publisher, identity, denylist);
    }

    @Test
    void unlock_notLocked_isANoOp() {
        stubTarget(staff(TARGET, Role.INSPECTOR, null));

        assertThat(useCase.unlock(command(TARGET)).enabled()).isTrue();

        verify(users, never()).update(any());
        verifyNoInteractions(publisher, identity, denylist);
    }

    private void stubTarget(UserProfile profile) {
        when(users.findById(profile.getUserId())).thenReturn(Optional.of(profile));
        when(users.findByIdForUpdate(profile.getUserId())).thenReturn(Optional.of(profile));
    }

    private static StaffLockCommand command(String target) {
        return new StaffLockCommand(ACTOR, KEY, target, " " + REASON + " ");
    }

    private static UserProfile staff(String id, Role role, Instant lockedAt) {
        return UserProfile.reconstitute(new UserId(id), "Nhan vien", role,
                new ContactInfo(id + "@example.test", null, null), VerificationStatus.VERIFIED, null, ACTOR, NOW,
                null, null, id + "@example.test", NOW, lockedAt, NOW.minusSeconds(86400));
    }
}
