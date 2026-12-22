package com.agricontract.user.application.usecase;

import com.agricontract.user.application.port.InspectorLicenceReminderLog;
import com.agricontract.user.application.port.InspectorLicenceReminderPublisher;
import com.agricontract.user.domain.model.UserProfile;
import com.agricontract.user.domain.model.vo.ContactInfo;
import com.agricontract.user.domain.model.vo.LicenceReminderStage;
import com.agricontract.user.domain.model.vo.Role;
import com.agricontract.user.domain.model.vo.UserId;
import com.agricontract.user.domain.model.vo.VerificationStatus;
import com.agricontract.user.domain.repository.UserProfileRepository;
import com.agricontract.user.testsupport.DirectTransactionRunner;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class SendInspectorLicenceRemindersUseCaseImplTest {

    private static final Instant NOW = Instant.parse("2026-12-22T03:00:00Z");
    private static final String INSPECTOR = "64a24041-1596-4474-b972-3b016f1a194d";
    private static final String OPERATOR_1 = "33eeb16a-f9e0-43ad-97fb-b350b1dfa942";
    private static final String OPERATOR_2 = "c3e8f1b2-7a4d-4c9e-8f25-6b1a9d3e7c48";
    private static final String UNPROVEN_OPERATOR = "1b2c3d4e-5f60-4718-9a0b-c1d2e3f40516";

    private final UserProfileRepository users = mock(UserProfileRepository.class);
    private final InspectorLicenceReminderLog log = mock(InspectorLicenceReminderLog.class);
    private final InspectorLicenceReminderPublisher publisher = mock(InspectorLicenceReminderPublisher.class);
    private SendInspectorLicenceRemindersUseCaseImpl useCase;

    @BeforeEach
    void setUp() {
        useCase = new SendInspectorLicenceRemindersUseCaseImpl(users, log, publisher, new DirectTransactionRunner(),
                Clock.fixed(NOW, ZoneOffset.UTC));
        when(users.findUnlockedByRole(Role.OPERATOR)).thenReturn(List.of(staff(OPERATOR_1, Role.OPERATOR, null, true),
                staff(OPERATOR_2, Role.OPERATOR, null, true), staff(UNPROVEN_OPERATOR, Role.OPERATOR, null, false)));
        when(log.record(any(), any(), any(), any())).thenReturn(true);
    }

    @Test
    void sevenDaysBefore_remindsTheInspectorAndEveryUnlockedOperatorWithAProvenEmail() {
        Instant expiresAt = NOW.plus(Duration.ofDays(6));
        listed(staff(INSPECTOR, Role.INSPECTOR, expiresAt, true));

        assertThat(useCase.execute()).isEqualTo(1);

        verify(log).record(INSPECTOR, expiresAt, LicenceReminderStage.DAYS_7, NOW);
        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<UserProfile>> recipients = ArgumentCaptor.forClass(List.class);
        verify(publisher).reminderDue(any(), eq(LicenceReminderStage.DAYS_7), recipients.capture(), eq(NOW));
        assertThat(recipients.getValue()).extracting(p -> p.getUserId().value())
                .containsExactly(INSPECTOR, OPERATOR_1, OPERATOR_2);
    }

    @Test
    void insideTwoDays_sendsTheTwoDayReminder() {
        Instant expiresAt = NOW.plus(Duration.ofHours(47));
        listed(staff(INSPECTOR, Role.INSPECTOR, expiresAt, true));

        useCase.execute();

        verify(log).record(INSPECTOR, expiresAt, LicenceReminderStage.DAYS_2, NOW);
        verify(publisher).reminderDue(any(), eq(LicenceReminderStage.DAYS_2), any(), eq(NOW));
    }

    @Test
    void alreadySent_isNotSentAgain() {
        listed(staff(INSPECTOR, Role.INSPECTOR, NOW.plus(Duration.ofDays(5)), true));
        when(log.record(any(), any(), any(), any())).thenReturn(false);

        assertThat(useCase.execute()).isZero();

        verifyNoInteractions(publisher);
    }

    @Test
    void inspectorLockedSinceTheListing_getsNoReminder() {
        UserProfile listed = staff(INSPECTOR, Role.INSPECTOR, NOW.plus(Duration.ofDays(5)), true);
        when(users.findInspectorLicencesExpiring(NOW, NOW.plus(Duration.ofDays(7)))).thenReturn(List.of(listed));
        UserProfile locked = staff(INSPECTOR, Role.INSPECTOR, NOW.plus(Duration.ofDays(5)), true);
        locked.lockStaff(OPERATOR_1, NOW.minusSeconds(10));
        when(users.findByIdForUpdate(new UserId(INSPECTOR))).thenReturn(Optional.of(locked));

        assertThat(useCase.execute()).isZero();

        verifyNoInteractions(log, publisher);
    }

    @Test
    void inspectorWithoutAProvenEmail_stillRemindsTheOperators() {
        listed(staff(INSPECTOR, Role.INSPECTOR, NOW.plus(Duration.ofDays(3)), false));

        useCase.execute();

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<UserProfile>> recipients = ArgumentCaptor.forClass(List.class);
        verify(publisher).reminderDue(any(), eq(LicenceReminderStage.DAYS_7), recipients.capture(), eq(NOW));
        assertThat(recipients.getValue()).extracting(p -> p.getUserId().value()).containsExactly(OPERATOR_1, OPERATOR_2);
    }

    @Test
    void nobodyToTell_recordsNothing_soTheNextRunTriesAgain() {
        when(users.findUnlockedByRole(Role.OPERATOR)).thenReturn(List.of());
        listed(staff(INSPECTOR, Role.INSPECTOR, NOW.plus(Duration.ofDays(3)), false));

        assertThat(useCase.execute()).isZero();

        verifyNoInteractions(log, publisher);
    }

    @Test
    void stage_dueFor() {
        assertThat(LicenceReminderStage.dueFor(Duration.ofDays(8))).isNull();
        assertThat(LicenceReminderStage.dueFor(Duration.ofDays(7))).isEqualTo(LicenceReminderStage.DAYS_7);
        assertThat(LicenceReminderStage.dueFor(Duration.ofDays(2).plusSeconds(1))).isEqualTo(LicenceReminderStage.DAYS_7);
        assertThat(LicenceReminderStage.dueFor(Duration.ofDays(2))).isEqualTo(LicenceReminderStage.DAYS_2);
        assertThat(LicenceReminderStage.dueFor(Duration.ofSeconds(1))).isEqualTo(LicenceReminderStage.DAYS_2);
        assertThat(LicenceReminderStage.dueFor(Duration.ZERO)).isNull();
        assertThat(LicenceReminderStage.dueFor(Duration.ofSeconds(-1))).isNull();
    }

    private void listed(UserProfile inspector) {
        when(users.findInspectorLicencesExpiring(NOW, NOW.plus(Duration.ofDays(7)))).thenReturn(List.of(inspector));
        when(users.findByIdForUpdate(inspector.getUserId())).thenReturn(Optional.of(inspector));
    }

    private static UserProfile staff(String id, Role role, Instant expiresAt, boolean provenEmail) {
        String email = id + "@example.test";
        return UserProfile.reconstitute(new UserId(id), "Nhan vien", role, new ContactInfo(email, null, null),
                VerificationStatus.VERIFIED, expiresAt, OPERATOR_1, NOW, null, null, provenEmail ? email : null,
                provenEmail ? NOW : null, null, role == Role.INSPECTOR ? NOW.minusSeconds(86400) : null,
                NOW.minusSeconds(86400 * 30L));
    }
}
