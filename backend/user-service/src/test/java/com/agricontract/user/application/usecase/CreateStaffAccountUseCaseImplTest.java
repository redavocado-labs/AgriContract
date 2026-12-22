package com.agricontract.user.application.usecase;

import com.agricontract.user.application.dto.CreateStaffAccountCommand;
import com.agricontract.user.application.dto.StaffAccountResponse;
import com.agricontract.user.application.exception.IdempotencyKeyReusedException;
import com.agricontract.user.application.exception.IdentityAccountExistsException;
import com.agricontract.user.application.exception.IdentityProviderUnavailableException;
import com.agricontract.user.application.port.IdempotencyStore;
import com.agricontract.user.application.port.IdentityAccounts;
import com.agricontract.user.application.port.StaffAccountPublisher;
import com.agricontract.user.common.exception.UserAlreadyExistsException;
import com.agricontract.user.domain.exception.EmailAlreadyClaimedException;
import com.agricontract.user.domain.exception.StaffAccountLockedException;
import com.agricontract.user.domain.exception.StaffRoleNotAvailableException;
import com.agricontract.user.domain.model.UserProfile;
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

class CreateStaffAccountUseCaseImplTest {

    private static final Instant NOW = Instant.parse("2026-12-20T03:00:00Z");
    private static final String ACTOR = "0e66c774-e2dd-42fb-9d4c-d8e4a2d20250";
    private static final String OTHER_ADMIN = "7a1f3c52-9b4e-4d0a-8e6f-2c5b7d9e1a34";
    private static final String NEW_ID = "5c2d8e1f-4a3b-4c6d-9e8f-1a2b3c4d5e6f";
    private static final UUID KEY = UUID.fromString("9b1e6a52-3f4c-4d8e-a1b2-c3d4e5f60718");
    private static final String OP = CreateStaffAccountUseCaseImpl.OPERATION;

    private final UserProfileRepository users = mock(UserProfileRepository.class);
    private final IdentityAccounts identity = mock(IdentityAccounts.class);
    private final IdempotencyStore idempotency = mock(IdempotencyStore.class);
    private final StaffAccountPublisher publisher = mock(StaffAccountPublisher.class);
    private CreateStaffAccountUseCaseImpl useCase;

    @BeforeEach
    void setUp() {
        useCase = new CreateStaffAccountUseCaseImpl(users, identity, idempotency, publisher,
                new DirectTransactionRunner(), Clock.fixed(NOW, ZoneOffset.UTC));
        when(idempotency.lookup(eq(ACTOR), eq(OP), eq(KEY), anyString())).thenReturn(Optional.empty());
        when(idempotency.claim(eq(ACTOR), eq(OP), eq(KEY), anyString())).thenReturn(IdempotencyStore.Outcome.FIRST);
        when(identity.createStaffAccount("op@example.test", "Ban Van hanh", "OPERATOR")).thenReturn(NEW_ID);
        when(users.save(any())).thenAnswer(call -> call.getArgument(0));
        when(users.findUnlockedByRole(Role.ADMIN)).thenReturn(List.of(admin(ACTOR), admin(OTHER_ADMIN)));
    }

    @Test
    void create_loginThenMailThenProfileAndEvents_andMailsEveryOtherAdmin() {
        StaffAccountResponse response = useCase.execute(command(Role.OPERATOR));

        InOrder order = inOrder(identity, idempotency, users, publisher);
        order.verify(identity).createStaffAccount("op@example.test", "Ban Van hanh", "OPERATOR");
        order.verify(identity).sendSetPasswordEmail(NEW_ID);
        order.verify(idempotency).claim(eq(ACTOR), eq(OP), eq(KEY), anyString());
        ArgumentCaptor<UserProfile> saved = ArgumentCaptor.forClass(UserProfile.class);
        order.verify(users).save(saved.capture());
        order.verify(idempotency).recordResult(ACTOR, OP, KEY, NEW_ID);
        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<UserProfile>> recipients = ArgumentCaptor.forClass(List.class);
        order.verify(publisher).staffAccountChanged(any(), eq(StaffAccountAction.CREATED), eq(ACTOR), eq(null),
                eq(NOW), recipients.capture());

        assertThat(saved.getValue().getVerificationStatus()).isEqualTo(VerificationStatus.VERIFIED);
        assertThat(saved.getValue().getRole()).isEqualTo(Role.OPERATOR);
        assertThat(recipients.getValue()).extracting(p -> p.getUserId().value()).containsExactly(OTHER_ADMIN);
        assertThat(response.userId()).isEqualTo(NEW_ID);
        assertThat(response.email()).isEqualTo("op@example.test");
        assertThat(response.displayName()).isEqualTo("Ban Van hanh");
        assertThat(response.enabled()).isTrue();
        verify(identity, never()).delete(anyString());
    }

    @Test
    void create_tradingRole_isRefusedBeforeAnything() {
        assertThatThrownBy(() -> useCase.execute(command(Role.BUYER))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> useCase.execute(command(Role.SELLER))).isInstanceOf(IllegalArgumentException.class);

        verifyNoInteractions(identity, publisher);
    }

    // D141 (answer on #875, 22/12): ADMIN accounts come only from the seed or the Keycloak console.
    @Test
    void create_admin_isABadRequestBeforeAnything() {
        assertThatThrownBy(() -> useCase.execute(command(Role.ADMIN)))
                .isInstanceOf(StaffRoleNotAvailableException.class);

        verifyNoInteractions(identity, idempotency, publisher);
    }

    // A new INSPECTOR is created, but is not assignable until OPERATOR enters the licence (eligibility query, V14).
    @Test
    void create_inspector_hasNoRecordedLicence() {
        when(identity.createStaffAccount("op@example.test", "Ban Van hanh", "INSPECTOR")).thenReturn(NEW_ID);

        useCase.execute(command(Role.INSPECTOR));

        ArgumentCaptor<UserProfile> saved = ArgumentCaptor.forClass(UserProfile.class);
        verify(users).save(saved.capture());
        assertThat(saved.getValue().isInspectorLicenceRecorded()).isFalse();
        assertThat(saved.getValue().getAuthorizationExpiresAt()).isNull();
    }

    @Test
    void create_byALockedAdmin_isForbidden_andCreatesNoLogin() {
        UserProfile locked = admin(ACTOR);
        locked.lockStaff(OTHER_ADMIN, NOW.minusSeconds(60));
        when(users.findById(new UserId(ACTOR))).thenReturn(Optional.of(locked));

        assertThatThrownBy(() -> useCase.execute(command(Role.OPERATOR)))
                .isInstanceOf(StaffAccountLockedException.class);

        verifyNoInteractions(identity, publisher);
        verify(users, never()).save(any());
    }

    @Test
    void create_emailAProfileHas_isAConflictWithoutTouchingKeycloak() {
        when(users.existsByEmail("op@example.test")).thenReturn(true);

        assertThatThrownBy(() -> useCase.execute(command(Role.OPERATOR)))
                .isInstanceOf(EmailAlreadyClaimedException.class);

        verifyNoInteractions(identity, publisher);
    }

    @Test
    void create_emailKeycloakHas_isAConflictAndStoresNothing() {
        when(identity.createStaffAccount(anyString(), anyString(), anyString()))
                .thenThrow(new IdentityAccountExistsException());

        assertThatThrownBy(() -> useCase.execute(command(Role.OPERATOR)))
                .isInstanceOf(IdentityAccountExistsException.class);

        verify(users, never()).save(any());
        verify(identity, never()).delete(anyString());
        verifyNoInteractions(publisher);
    }

    @Test
    void create_setPasswordMailFails_deletesTheLogin() {
        doThrow(new IdentityProviderUnavailableException("down", null)).when(identity).sendSetPasswordEmail(NEW_ID);

        assertThatThrownBy(() -> useCase.execute(command(Role.OPERATOR)))
                .isInstanceOf(IdentityProviderUnavailableException.class);

        verify(identity).delete(NEW_ID);
        verify(users, never()).save(any());
        verifyNoInteractions(publisher);
    }

    @Test
    void create_profileWriteFails_deletesTheLogin() {
        when(users.save(any())).thenThrow(new UserAlreadyExistsException(NEW_ID));

        assertThatThrownBy(() -> useCase.execute(command(Role.OPERATOR)))
                .isInstanceOf(UserAlreadyExistsException.class);

        verify(identity).delete(NEW_ID);
    }

    @Test
    void create_cleanupFailure_doesNotHideTheOriginalError() {
        doThrow(new IdentityProviderUnavailableException("mail down", null)).when(identity).sendSetPasswordEmail(NEW_ID);
        doThrow(new IdentityProviderUnavailableException("delete down", null)).when(identity).delete(NEW_ID);

        assertThatThrownBy(() -> useCase.execute(command(Role.OPERATOR))).hasMessage("mail down");
    }

    @Test
    void create_replay_returnsTheFirstAccountWithoutAnotherLogin() {
        when(idempotency.lookup(eq(ACTOR), eq(OP), eq(KEY), anyString()))
                .thenReturn(Optional.of(IdempotencyStore.Outcome.REPLAY));
        when(idempotency.resultOf(ACTOR, OP, KEY)).thenReturn(Optional.of(NEW_ID));
        when(users.findById(new UserId(NEW_ID))).thenReturn(Optional.of(UserProfile.createStaff(new UserId(NEW_ID),
                "Ban Van hanh", Role.OPERATOR, "op@example.test", ACTOR, NOW)));

        StaffAccountResponse response = useCase.execute(command(Role.OPERATOR));

        assertThat(response.userId()).isEqualTo(NEW_ID);
        verifyNoInteractions(identity, publisher);
        verify(users, never()).save(any());
    }

    @Test
    void create_keyReusedForAnotherRequest_isRefused() {
        when(idempotency.lookup(eq(ACTOR), eq(OP), eq(KEY), anyString()))
                .thenReturn(Optional.of(IdempotencyStore.Outcome.CONFLICT));

        assertThatThrownBy(() -> useCase.execute(command(Role.OPERATOR)))
                .isInstanceOf(IdempotencyKeyReusedException.class);

        verifyNoInteractions(identity, publisher);
    }

    @Test
    void create_keyClaimedMeanwhile_deletesThisLogin() {
        when(idempotency.claim(eq(ACTOR), eq(OP), eq(KEY), anyString()))
                .thenReturn(IdempotencyStore.Outcome.CONFLICT);

        assertThatThrownBy(() -> useCase.execute(command(Role.OPERATOR)))
                .isInstanceOf(IdempotencyKeyReusedException.class);

        verify(identity).delete(NEW_ID);
        verify(users, never()).save(any());
    }

    @Test
    void create_anotherRoleIsAnotherRequest() {
        useCase.execute(command(Role.OPERATOR));
        when(identity.createStaffAccount("op@example.test", "Ban Van hanh", "ARBITRATOR")).thenReturn(NEW_ID);
        useCase.execute(new CreateStaffAccountCommand(ACTOR, KEY, "op@example.test", "Ban Van hanh",
                Role.ARBITRATOR));

        ArgumentCaptor<String> hashes = ArgumentCaptor.forClass(String.class);
        verify(idempotency, org.mockito.Mockito.times(2)).lookup(eq(ACTOR), eq(OP), eq(KEY), hashes.capture());
        assertThat(hashes.getAllValues().get(0)).matches("[0-9a-f]{64}")
                .isNotEqualTo(hashes.getAllValues().get(1));
    }

    private static CreateStaffAccountCommand command(Role role) {
        return new CreateStaffAccountCommand(ACTOR, KEY, "op@example.test", "Ban Van hanh", role);
    }

    private static UserProfile admin(String id) {
        return UserProfile.createStaff(new UserId(id), "Quan tri", Role.ADMIN, id + "@example.test", ACTOR, NOW);
    }
}
