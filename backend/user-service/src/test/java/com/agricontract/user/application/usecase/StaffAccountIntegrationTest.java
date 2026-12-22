package com.agricontract.user.application.usecase;

import com.agricontract.user.application.dto.AccountRowResponse;
import com.agricontract.user.application.dto.CreateStaffAccountCommand;
import com.agricontract.user.application.dto.SearchAccountsQuery;
import com.agricontract.user.application.dto.StaffLockCommand;
import com.agricontract.user.application.exception.IdentityProviderUnavailableException;
import com.agricontract.user.application.port.IdentityAccounts;
import com.agricontract.user.application.port.LockedStaffDenylist;
import com.agricontract.user.domain.exception.LastAdminProtectedException;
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

import java.time.Instant;
import java.util.NoSuchElementException;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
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
    @Autowired private SearchAccountsUseCase searchUseCase;
    @Autowired private ListEligibleInspectorsUseCase eligibleUseCase;
    @Autowired private GetInternalUserInfoUseCase internalInfoUseCase;
    @Autowired private UserProfileRepository profiles;
    @Autowired private JdbcTemplate jdbc;

    @BeforeEach
    void setUp() {
        reset(identityAccounts, denylist);
        jdbc.update("DELETE FROM idempotency_record");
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
    void locked_leavesTheInspectorPool_andFailsInternalUserInfo_unlockBringsItBack() {
        String inspector = staff(Role.INSPECTOR);
        assertThat(eligibleUseCase.execute()).extracting(r -> r.userId()).contains(inspector);

        lockUseCase.lock(new StaffLockCommand(ADMIN_A, UUID.randomUUID(), inspector, "Licence revoked 18/12"));

        assertThat(eligibleUseCase.execute()).extracting(r -> r.userId()).doesNotContain(inspector);
        assertThatThrownBy(() -> internalInfoUseCase.execute(inspector)).isInstanceOf(NoSuchElementException.class);

        lockUseCase.unlock(new StaffLockCommand(ADMIN_A, UUID.randomUUID(), inspector, "Licence renewed 20/12"));

        assertThat(eligibleUseCase.execute()).extracting(r -> r.userId()).contains(inspector);
        assertThat(internalInfoUseCase.execute(inspector).userId()).isEqualTo(inspector);
    }

    @Test
    void theLastActiveAdmin_cannotBeLocked() {
        String adminC = staff(Role.ADMIN);
        lockUseCase.lock(new StaffLockCommand(ADMIN_A, UUID.randomUUID(), ADMIN_B, "Left the company on 19/12"));
        lockUseCase.lock(new StaffLockCommand(ADMIN_A, UUID.randomUUID(), adminC, "Left the company on 19/12"));

        // ADMIN_B's token still lives a few minutes after the lock; ADMIN_A is now the last active ADMIN.
        assertThatThrownBy(() -> lockUseCase.lock(new StaffLockCommand(ADMIN_B, UUID.randomUUID(), ADMIN_A,
                "Trying to lock the last one"))).isInstanceOf(LastAdminProtectedException.class);

        assertThat(lockedAt(ADMIN_A)).isNull();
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

    private java.util.List<String> outboxTypes(String userId) {
        return jdbc.queryForList("SELECT event_type FROM event_outbox WHERE aggregate_id = ? ORDER BY id",
                String.class, userId);
    }
}
