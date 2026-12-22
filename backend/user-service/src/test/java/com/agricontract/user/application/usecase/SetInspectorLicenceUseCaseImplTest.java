package com.agricontract.user.application.usecase;

import com.agricontract.user.application.dto.SetInspectorLicenceCommand;
import com.agricontract.user.application.dto.StaffAccountResponse;
import com.agricontract.user.application.exception.IdempotencyKeyReusedException;
import com.agricontract.user.application.port.IdempotencyStore;
import com.agricontract.user.application.port.StaffAccountPublisher;
import com.agricontract.user.domain.exception.NotAnInspectorException;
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
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class SetInspectorLicenceUseCaseImplTest {

    private static final Instant NOW = Instant.parse("2026-12-22T03:00:00Z");
    private static final Instant JUNE = Instant.parse("2027-06-30T16:59:59.999Z");
    private static final Instant MARCH = Instant.parse("2027-03-31T16:59:59.999Z");
    private static final String OPERATOR = "33eeb16a-f9e0-43ad-97fb-b350b1dfa942";
    private static final String INSPECTOR = "64a24041-1596-4474-b972-3b016f1a194d";
    private static final UUID KEY = UUID.fromString("9b1e6a52-3f4c-4d8e-a1b2-c3d4e5f60718");
    private static final String OP = SetInspectorLicenceUseCaseImpl.OPERATION;

    private final UserProfileRepository users = mock(UserProfileRepository.class);
    private final IdempotencyStore idempotency = mock(IdempotencyStore.class);
    private final StaffAccountPublisher publisher = mock(StaffAccountPublisher.class);
    private SetInspectorLicenceUseCaseImpl useCase;

    @BeforeEach
    void setUp() {
        useCase = new SetInspectorLicenceUseCaseImpl(users, idempotency, publisher, new DirectTransactionRunner(),
                Clock.fixed(NOW, ZoneOffset.UTC));
        when(idempotency.claim(eq(OPERATOR), eq(OP), eq(KEY), anyString())).thenReturn(IdempotencyStore.Outcome.FIRST);
        when(users.update(any())).thenAnswer(call -> call.getArgument(0));
    }

    @Test
    void firstEntry_savesTheLicence_withoutAnEvent() {
        stubTarget(profile(INSPECTOR, Role.INSPECTOR, null, null));

        StaffAccountResponse response = useCase.execute(command(JUNE, null));

        assertThat(response.authorizationExpiresAt()).isEqualTo(JUNE);
        verify(users).update(any());
        verifyNoInteractions(publisher);
    }

    @Test
    void shortening_publishesLicenceShortened_withTheReason_andMailsNobody() {
        stubTarget(profile(INSPECTOR, Role.INSPECTOR, JUNE, NOW.minusSeconds(3600)));

        useCase.execute(command(MARCH, " Licence suspended by the issuer "));

        verify(publisher).staffAccountChanged(any(), eq(StaffAccountAction.LICENCE_SHORTENED), eq(OPERATOR),
                eq("Licence suspended by the issuer"), eq(NOW), eq(List.of()));
    }

    @Test
    void shorteningWithoutAReason_isABadRequest_andChangesNothing() {
        stubTarget(profile(INSPECTOR, Role.INSPECTOR, JUNE, NOW.minusSeconds(3600)));

        assertThatThrownBy(() -> useCase.execute(command(MARCH, null))).isInstanceOf(IllegalArgumentException.class);

        verify(users, never()).update(any());
        verifyNoInteractions(publisher);
    }

    @Test
    void otherStaffRole_isAConflict() {
        stubTarget(profile(INSPECTOR, Role.ARBITRATOR, null, null));

        assertThatThrownBy(() -> useCase.execute(command(JUNE, null))).isInstanceOf(NotAnInspectorException.class);
        verify(users, never()).update(any());
    }

    @Test
    void tradingOrUnknownAccount_isNotFound() {
        stubTarget(profile(INSPECTOR, Role.SELLER, null, null));
        assertThatThrownBy(() -> useCase.execute(command(JUNE, null))).isInstanceOf(NoSuchElementException.class);

        when(users.findByIdForUpdate(new UserId(INSPECTOR))).thenReturn(Optional.empty());
        assertThatThrownBy(() -> useCase.execute(command(JUNE, null))).isInstanceOf(NoSuchElementException.class);
    }

    @Test
    void replay_returnsTheCurrentStateWithoutAnotherEvent() {
        when(idempotency.claim(eq(OPERATOR), eq(OP), eq(KEY), anyString())).thenReturn(IdempotencyStore.Outcome.REPLAY);
        stubTarget(profile(INSPECTOR, Role.INSPECTOR, MARCH, NOW));

        assertThat(useCase.execute(command(MARCH, "Licence suspended by the issuer")).authorizationExpiresAt())
                .isEqualTo(MARCH);
        verify(users, never()).update(any());
        verifyNoInteractions(publisher);
    }

    @Test
    void keyReusedForAnotherRequest_isRefused() {
        when(idempotency.claim(eq(OPERATOR), eq(OP), eq(KEY), anyString()))
                .thenReturn(IdempotencyStore.Outcome.CONFLICT);

        assertThatThrownBy(() -> useCase.execute(command(JUNE, null)))
                .isInstanceOf(IdempotencyKeyReusedException.class);
        verifyNoInteractions(publisher);
    }

    @Test
    void lockedOperator_isForbidden_andChangesNothing() {
        when(users.findById(new UserId(OPERATOR)))
                .thenReturn(Optional.of(profile(OPERATOR, Role.OPERATOR, null, null, NOW.minusSeconds(60))));
        stubTarget(profile(INSPECTOR, Role.INSPECTOR, null, null));

        assertThatThrownBy(() -> useCase.execute(command(JUNE, null)))
                .isInstanceOf(StaffAccountLockedException.class);
        verifyNoInteractions(idempotency, publisher);
        verify(users, never()).update(any());
    }

    private void stubTarget(UserProfile profile) {
        when(users.findByIdForUpdate(profile.getUserId())).thenReturn(Optional.of(profile));
    }

    private static SetInspectorLicenceCommand command(Instant expiresAt, String reason) {
        return new SetInspectorLicenceCommand(OPERATOR, KEY, INSPECTOR, expiresAt, reason);
    }

    private static UserProfile profile(String id, Role role, Instant expiresAt, Instant recordedAt) {
        return profile(id, role, expiresAt, recordedAt, null);
    }

    private static UserProfile profile(String id, Role role, Instant expiresAt, Instant recordedAt, Instant lockedAt) {
        return UserProfile.reconstitute(new UserId(id), "Nhan vien", role,
                new ContactInfo(id + "@example.test", null, null), VerificationStatus.VERIFIED, expiresAt, OPERATOR,
                NOW, null, null, id + "@example.test", NOW, lockedAt, recordedAt, NOW.minusSeconds(86400));
    }
}
