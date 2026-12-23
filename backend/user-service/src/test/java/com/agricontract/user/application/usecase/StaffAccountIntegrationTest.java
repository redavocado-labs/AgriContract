package com.agricontract.user.application.usecase;

import com.agricontract.user.application.dto.AccountRowResponse;
import com.agricontract.user.application.dto.CreateStaffAccountCommand;
import com.agricontract.user.application.dto.SearchAccountsQuery;
import com.agricontract.user.application.dto.SetInspectorLicenceCommand;
import com.agricontract.user.application.dto.StaffLockCommand;
import com.agricontract.user.application.exception.IdentityProviderUnavailableException;
import com.agricontract.user.application.port.IdentityAccounts;
import com.agricontract.user.application.port.LockedStaffDenylist;
import com.agricontract.user.domain.exception.ConcurrentProfileUpdateException;
import com.agricontract.user.domain.exception.StaffAccountLockedException;
import com.agricontract.user.domain.model.UserProfile;
import com.agricontract.user.domain.model.vo.ContactInfo;
import com.agricontract.user.domain.model.vo.Role;
import com.agricontract.user.domain.model.vo.UserId;
import com.agricontract.user.domain.repository.UserProfileRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.NoSuchElementException;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * D141 on real MySQL (V13), Keycloak mocked (StaffAccountKeycloakIntegrationTest covers it): a create commits the
 * profile, the key and both outbox rows together and replays without a second login; a Keycloak failure on lock rolls
 * the lock, the key and the outbox rows back; the last active ADMIN stays; a locked account leaves the inspector pool
 * and fails getInternalUserInfo; searchAccounts lists a role with an empty q and matches % literally.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE,
        properties = "user.unverified-account.purge.enabled=false")
@Testcontainers(disabledWithoutDocker = true)
class StaffAccountIntegrationTest {

    private static final String ADMIN_A = "0e66c774-e2dd-42fb-9d4c-d8e4a2d20250";
    private static final String ADMIN_B = "7a1f3c52-9b4e-4d0a-8e6f-2c5b7d9e1a34";
    private static final Instant SEEDED = Instant.parse("2026-12-01T00:00:00Z");

    @Container
    @ServiceConnection
    static MySQLContainer<?> mysql = new MySQLContainer<>("mysql:8.0");

    @MockBean private IdentityAccounts identityAccounts;
    @MockBean private LockedStaffDenylist denylist;

    @Autowired private CreateStaffAccountUseCase createUseCase;
    @Autowired private LockStaffAccountUseCase lockUseCase;
    @Autowired private SetInspectorLicenceUseCase licenceUseCase;
    @Autowired private SendInspectorLicenceRemindersUseCase remindersUseCase;
    @Autowired private SearchAccountsUseCase searchUseCase;
    @Autowired private ListEligibleInspectorsUseCase eligibleUseCase;
    @Autowired private GetInternalUserInfoUseCase internalInfoUseCase;
    @Autowired private UserProfileRepository profiles;
    @Autowired private JdbcTemplate jdbc;

    @BeforeEach
    void setUp() {
        reset(identityAccounts, denylist);
        jdbc.update("DELETE FROM idempotency_record");
        jdbc.update("DELETE FROM inspector_licence_reminder");
        jdbc.update("DELETE FROM event_outbox");
        jdbc.update("DELETE FROM user_profiles");
        profiles.save(UserProfile.createStaff(new UserId(ADMIN_A), "Quan tri A", Role.ADMIN, "admin-a@example.test",
                ADMIN_A, SEEDED));
        profiles.save(UserProfile.createStaff(new UserId(ADMIN_B), "Quan tri B", Role.ADMIN, "admin-b@example.test",
                ADMIN_A, SEEDED));
    }

    @Test
    void create_commitsProfileKeyAndBothOutboxRows_andAReplayReturnsTheSameAccount() {
        String newId = UUID.randomUUID().toString();
        when(identityAccounts.createStaffAccount("i@example.test", "Giam dinh", "INSPECTOR")).thenReturn(newId);
        CreateStaffAccountCommand command = new CreateStaffAccountCommand(ADMIN_A, UUID.randomUUID(),
                "i@example.test", "Giam dinh", Role.INSPECTOR);

        String first = createUseCase.execute(command).userId();
        String replayed = createUseCase.execute(command).userId();

        assertThat(first).isEqualTo(newId).isEqualTo(replayed);
        verify(identityAccounts, times(1)).createStaffAccount(anyString(), anyString(), anyString());
        assertThat(jdbc.queryForMap("SELECT role, verification_status, verified_email, staff_locked_at"
                + " FROM user_profiles WHERE user_id = ?", newId))
                .containsEntry("role", "INSPECTOR").containsEntry("verification_status", "VERIFIED")
                .containsEntry("verified_email", "i@example.test").containsEntry("staff_locked_at", null);
        assertThat(jdbc.queryForObject("SELECT result_ref FROM idempotency_record", String.class)).isEqualTo(newId);
        assertThat(outboxTypes(newId))
                .containsExactly("user.staff_account_changed", "notification.staff_account_changed_requested");
    }

    @Test
    void lock_keycloakFails_rollsBackLockKeyAndOutbox_andTheSameKeyWorksAfterwards() {
        String inspector = staff(Role.INSPECTOR);
        StaffLockCommand lock = new StaffLockCommand(ADMIN_A, UUID.randomUUID(), inspector, "Licence revoked 18/12");
        doThrow(new IdentityProviderUnavailableException("down", null))
                .when(identityAccounts).disableAndLogout(inspector);

        assertThatThrownBy(() -> lockUseCase.lock(lock)).isInstanceOf(IdentityProviderUnavailableException.class);

        assertThat(lockedAt(inspector)).isNull();
        assertThat(outboxTypes(inspector)).isEmpty();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM idempotency_record", Integer.class)).isZero();
        verify(denylist, never()).add(anyString());

        doNothing().when(identityAccounts).disableAndLogout(inspector);
        assertThat(lockUseCase.lock(lock).enabled()).isFalse();
        verify(denylist).add(inspector);
        assertThat(lockedAt(inspector)).isNotNull();
        assertThat(outboxTypes(inspector))
                .containsExactly("user.staff_account_changed", "notification.staff_account_changed_requested");
    }

    @Test
    void newInspector_joinsThePoolOnlyOnceOperatorEntersTheLicence() {
        String operator = staff(Role.OPERATOR);
        String inspector = staff(Role.INSPECTOR);
        assertThat(eligibleUseCase.execute()).extracting(r -> r.userId()).doesNotContain(inspector);

        licenceUseCase.execute(new SetInspectorLicenceCommand(operator, UUID.randomUUID(), inspector, null, null));

        assertThat(eligibleUseCase.execute()).extracting(r -> r.userId()).contains(inspector);
        assertThat(jdbc.queryForObject("SELECT inspector_licence_recorded_at FROM user_profiles WHERE user_id = ?",
                Object.class, inspector)).isNotNull();
        // the first entry is not a shortening: no event
        assertThat(outboxTypes(inspector)).isEmpty();
    }

    @Test
    void shorteningTheLicence_writesOnlyLicenceShortened() {
        String operator = staff(Role.OPERATOR);
        String inspector = staff(Role.INSPECTOR);
        Instant june = Instant.now().plus(Duration.ofDays(180)).truncatedTo(ChronoUnit.MILLIS);
        licenceUseCase.execute(new SetInspectorLicenceCommand(operator, UUID.randomUUID(), inspector, june, null));

        licenceUseCase.execute(new SetInspectorLicenceCommand(operator, UUID.randomUUID(), inspector,
                june.minus(Duration.ofDays(90)), "Licence suspended by the issuer"));

        assertThat(outboxTypes(inspector)).containsExactly("user.staff_account_changed");
        assertThat(payloadField(inspector, "action")).isEqualTo("LICENCE_SHORTENED");
        assertThat(payloadField(inspector, "reason")).isEqualTo("Licence suspended by the issuer");
    }

    @Test
    void licenceReminder_goesOutOnce_toTheInspectorAndTheOperators() {
        String operator = staff(Role.OPERATOR);
        String inspector = staff(Role.INSPECTOR);
        licenceUseCase.execute(new SetInspectorLicenceCommand(operator, UUID.randomUUID(), inspector,
                Instant.now().plus(Duration.ofDays(5)), null));

        assertThat(remindersUseCase.execute()).isEqualTo(1);
        assertThat(remindersUseCase.execute()).isZero();

        assertThat(outboxTypes(inspector)).containsExactly("notification.inspector_licence_reminder_requested");
        assertThat(payloadField(inspector, "stage")).isEqualTo("DAYS_7");
        assertThat(jdbc.queryForList("SELECT JSON_UNQUOTE(r.email) FROM event_outbox o, JSON_TABLE(o.envelope,"
                        + " '$.payload.recipients[*]' COLUMNS (email JSON PATH '$.email')) r WHERE o.aggregate_id = ?",
                String.class, inspector)).contains(inspector + "@example.test", operator + "@example.test");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM inspector_licence_reminder WHERE inspector_user_id = ?",
                Integer.class, inspector)).isEqualTo(1);
    }

    @Test
    void locked_leavesTheInspectorPool_andFailsInternalUserInfo_unlockBringsItBack() {
        String inspector = staff(Role.INSPECTOR);
        licenceUseCase.execute(new SetInspectorLicenceCommand(staff(Role.OPERATOR), UUID.randomUUID(), inspector,
                null, null));
        assertThat(eligibleUseCase.execute()).extracting(r -> r.userId()).contains(inspector);

        lockUseCase.lock(new StaffLockCommand(ADMIN_A, UUID.randomUUID(), inspector, "Licence revoked 18/12"));

        assertThat(eligibleUseCase.execute()).extracting(r -> r.userId()).doesNotContain(inspector);
        assertThatThrownBy(() -> internalInfoUseCase.execute(inspector)).isInstanceOf(NoSuchElementException.class);

        lockUseCase.unlock(new StaffLockCommand(ADMIN_A, UUID.randomUUID(), inspector, "Licence renewed 20/12"));

        assertThat(eligibleUseCase.execute()).extracting(r -> r.userId()).contains(inspector);
        assertThat(internalInfoUseCase.execute(inspector).userId()).isEqualTo(inspector);
    }

    // Review of #965: ADMIN B locks ADMIN A; A's token still lives a few minutes, but A changes nothing with it. This
    // also keeps the last active ADMIN: a locked ADMIN cannot lock the others.
    @Test
    void aLockedAdmin_cannotCreateStaffOrLockAnyone() {
        lockUseCase.lock(new StaffLockCommand(ADMIN_B, UUID.randomUUID(), ADMIN_A, "Left the company on 19/12"));
        jdbc.update("DELETE FROM event_outbox");
        reset(identityAccounts, denylist);

        assertThatThrownBy(() -> createUseCase.execute(new CreateStaffAccountCommand(ADMIN_A, UUID.randomUUID(),
                "x@example.test", "Nhan vien moi", Role.OPERATOR))).isInstanceOf(StaffAccountLockedException.class);
        assertThatThrownBy(() -> lockUseCase.lock(new StaffLockCommand(ADMIN_A, UUID.randomUUID(), ADMIN_B,
                "Locking the one who locked me"))).isInstanceOf(StaffAccountLockedException.class);
        assertThatThrownBy(() -> lockUseCase.unlock(new StaffLockCommand(ADMIN_A, UUID.randomUUID(), ADMIN_A,
                "Unlocking my own account"))).isInstanceOf(StaffAccountLockedException.class);

        assertThat(lockedAt(ADMIN_B)).isNull();
        assertThat(lockedAt(ADMIN_A)).isNotNull();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM event_outbox", Integer.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM user_profiles WHERE email = 'x@example.test'",
                Integer.class)).isZero();
        verifyNoInteractions(identityAccounts, denylist);
    }

    // A holds every ADMIN row while Keycloak answers; B read both profiles before that commit, so its locking read finds
    // them changed: 409, not 500, and one ADMIN stays active.
    @Test
    void twoAdminsLockingEachOther_oneSucceeds_theOtherGetsAConflict() throws Exception {
        CountDownLatch keycloakCalled = new CountDownLatch(1);
        CountDownLatch keycloakAnswers = new CountDownLatch(1);
        doAnswer(call -> {
            keycloakCalled.countDown();
            assertThat(keycloakAnswers.await(30, TimeUnit.SECONDS)).isTrue();
            return null;
        }).when(identityAccounts).disableAndLogout(ADMIN_B);

        ExecutorService threads = Executors.newFixedThreadPool(2);
        try {
            Future<?> aLocksB = threads.submit(() -> lockUseCase.lock(
                    new StaffLockCommand(ADMIN_A, UUID.randomUUID(), ADMIN_B, "Left the company on 19/12")));
            assertThat(keycloakCalled.await(20, TimeUnit.SECONDS)).isTrue();
            Future<?> bLocksA = threads.submit(() -> lockUseCase.lock(
                    new StaffLockCommand(ADMIN_B, UUID.randomUUID(), ADMIN_A, "Left the company on 19/12")));
            awaitARowLockWait();
            keycloakAnswers.countDown();

            aLocksB.get(20, TimeUnit.SECONDS);
            assertThatThrownBy(() -> bLocksA.get(20, TimeUnit.SECONDS))
                    .hasCauseInstanceOf(ConcurrentProfileUpdateException.class);
        } finally {
            keycloakAnswers.countDown();
            threads.shutdownNow();
        }

        assertThat(jdbc.queryForList("SELECT user_id FROM user_profiles WHERE role = 'ADMIN'"
                + " AND staff_locked_at IS NULL", String.class)).containsExactly(ADMIN_A);
        verify(identityAccounts, never()).disableAndLogout(ADMIN_A);
        verify(denylist, never()).add(ADMIN_A);
    }

    // The transaction list needs the PROCESS privilege, which the container gives root only.
    private static void awaitARowLockWait() throws SQLException, InterruptedException {
        try (Connection root = DriverManager.getConnection(mysql.getJdbcUrl(), "root", mysql.getPassword());
             Statement query = root.createStatement()) {
            for (int i = 0; i < 200; i++) {
                try (ResultSet waiting = query.executeQuery(
                        "SELECT COUNT(*) FROM information_schema.innodb_trx WHERE trx_state = 'LOCK WAIT'")) {
                    waiting.next();
                    if (waiting.getInt(1) > 0) {
                        return;
                    }
                }
                Thread.sleep(100);
            }
        }
        throw new AssertionError("no transaction waited for a row lock");
    }

    @Test
    void search_emptyQueryWithRole_andLiteralWildcards() {
        String inspector = staff(Role.INSPECTOR);
        profiles.save(UserProfile.create(new UserId(UUID.randomUUID().toString()), "HTX 100% Ca phe", Role.SELLER,
                new ContactInfo("s1@example.test", null, null)));
        profiles.save(UserProfile.create(new UserId(UUID.randomUUID().toString()), "HTX 100 Ca phe", Role.SELLER,
                new ContactInfo("s2@example.test", null, null)));

        assertThat(searchUseCase.execute(new SearchAccountsQuery(null, Role.INSPECTOR, 0, 20)).content())
                .extracting(AccountRowResponse::userId).containsExactly(inspector);
        assertThat(searchUseCase.execute(new SearchAccountsQuery("", Role.ADMIN, 0, 20)).content())
                .extracting(AccountRowResponse::organizationName).containsExactly("Quan tri A", "Quan tri B");
        assertThat(searchUseCase.execute(new SearchAccountsQuery("0%", null, 0, 20)).content())
                .extracting(AccountRowResponse::organizationName).containsExactly("HTX 100% Ca phe");
        assertThat(searchUseCase.execute(new SearchAccountsQuery("ca PHE", Role.SELLER, 0, 1)))
                .satisfies(page -> {
                    assertThat(page.totalElements()).isEqualTo(2);
                    assertThat(page.content()).hasSize(1);
                });
    }

    private String staff(Role role) {
        String id = UUID.randomUUID().toString();
        profiles.save(UserProfile.createStaff(new UserId(id), "Nhan vien " + role, role, id + "@example.test",
                ADMIN_A, SEEDED));
        return id;
    }

    private Object lockedAt(String userId) {
        return jdbc.queryForObject("SELECT staff_locked_at FROM user_profiles WHERE user_id = ?", Object.class,
                userId);
    }

    private String payloadField(String aggregateId, String field) {
        return jdbc.queryForObject("SELECT JSON_UNQUOTE(JSON_EXTRACT(envelope, ?)) FROM event_outbox"
                + " WHERE aggregate_id = ?", String.class, "$.payload." + field, aggregateId);
    }

    private java.util.List<String> outboxTypes(String userId) {
        return jdbc.queryForList("SELECT event_type FROM event_outbox WHERE aggregate_id = ? ORDER BY id",
                String.class, userId);
    }
}
