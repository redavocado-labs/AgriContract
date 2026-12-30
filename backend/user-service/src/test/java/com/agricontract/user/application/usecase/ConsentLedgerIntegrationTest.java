package com.agricontract.user.application.usecase;

import com.agricontract.user.application.dto.ConsentCheckQuery;
import com.agricontract.user.application.dto.ConsentRecordResponse;
import com.agricontract.user.application.dto.ConsentStateResponse;
import com.agricontract.user.application.dto.PageResult;
import com.agricontract.user.application.dto.SetConsentCommand;
import com.agricontract.user.application.exception.DependencyUnavailableException;
import com.agricontract.user.application.exception.IdempotencyKeyReusedException;
import com.agricontract.user.application.port.ConsentScopeOwners;
import com.agricontract.user.application.port.ConsentStatements;
import com.agricontract.user.application.port.IdentityAccounts;
import com.agricontract.user.application.port.KycFileStore;
import com.agricontract.user.application.port.LockedStaffDenylist;
import com.agricontract.user.domain.exception.ConsentConflictException;
import com.agricontract.user.domain.exception.ConsentScopeNotOwnedException;
import com.agricontract.user.domain.exception.OrganizationPermissionDeniedException;
import com.agricontract.user.domain.model.ConsentStatement;
import com.agricontract.user.domain.model.OrganizationMembership;
import com.agricontract.user.domain.model.UserProfile;
import com.agricontract.user.domain.model.vo.ConsentCode;
import com.agricontract.user.domain.model.vo.ConsentScopeType;
import com.agricontract.user.domain.model.vo.ContactInfo;
import com.agricontract.user.domain.model.vo.OrganizationPermission;
import com.agricontract.user.domain.model.vo.Role;
import com.agricontract.user.domain.model.vo.UserId;
import com.agricontract.user.domain.repository.OrganizationMembershipRepository;
import com.agricontract.user.domain.repository.UserProfileRepository;
import com.agricontract.user.infrastructure.contract.FrozenSchemas;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.json.JsonMapper;
import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.orm.jpa.EntityManagerHolder;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static com.agricontract.user.domain.model.vo.ConsentCode.LISTING_AUTO_INTRODUCTION;
import static com.agricontract.user.domain.model.vo.ConsentCode.RFQ_AUTO_INTRODUCTION;
import static com.agricontract.user.domain.model.vo.ConsentCode.TERMS_OF_USE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * The consent ledger on real MySQL (#851, D136, design §12): append-only records, the state now, who may change an
 * organization's consent, one consent.changed per record, and the internal check.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE,
        properties = {"user.unverified-account.purge.enabled=false", "user.organization-authorization-end.enabled=false"})
@Testcontainers(disabledWithoutDocker = true)
class ConsentLedgerIntegrationTest {

    private static final Instant SEEDED = Instant.parse("2026-12-01T00:00:00Z");
    private static final String LISTING = "9b0c8f0e-2f43-4a51-9d8c-1d6f3f1e7a10";
    private static final String TAX_CODE = "0312345678";
    private static final ObjectMapper JSON = JsonMapper.builder().findAndAddModules()
            .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS).build();

    @Container
    @ServiceConnection
    static MySQLContainer<?> mysql = new MySQLContainer<>("mysql:8.0");

    @MockBean private IdentityAccounts identityAccounts;
    @MockBean private LockedStaffDenylist denylist;
    @MockBean private KycFileStore fileStore;
    @MockBean private ConsentScopeOwners owners;

    @Autowired private SetConsentUseCase set;
    @Autowired private ListMyConsentsUseCase mine;
    @Autowired private CheckConsentsUseCase check;
    @Autowired private GetConsentStatementUseCase statement;
    @Autowired private ConsentStatements statements;
    @Autowired private UserProfileRepository profiles;
    @Autowired private OrganizationMembershipRepository memberships;
    @Autowired private TransactionTemplate transactions;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private EntityManagerFactory entityManagers;

    private String organization;
    private String lan;
    private String nam;

    @BeforeEach
    void setUp() {
        for (String table : List.of("consent_record", "organization_membership", "organization", "idempotency_record",
                "event_outbox", "user_profiles")) {
            jdbc.update("DELETE FROM " + table);
        }
        organization = organization(TAX_CODE);
        lan = member(organization, Set.of(OrganizationPermission.TRADE));
        nam = member(organization, Set.of(OrganizationPermission.TRADE));
        when(owners.ownerOrganizationId(ConsentScopeType.LISTING, LISTING)).thenReturn(organization);
    }

    @Test
    void theStatement_andEachAnswer_followTheContract() throws Exception {
        for (ConsentCode code : ConsentCode.values()) {
            FrozenSchemas.assertApi("ConsentStatement", JSON.valueToTree(statement.execute(code.name())));
        }
        ConsentStateResponse state = set.execute(change(lan, LISTING_AUTO_INTRODUCTION, LISTING, true));
        FrozenSchemas.assertApi("ConsentState", JSON.valueToTree(state));
        FrozenSchemas.assertApi("ConsentState", JSON.valueToTree(checked(RFQ_AUTO_INTRODUCTION, LISTING)));
        FrozenSchemas.assertApi("ConsentRecordPage", JSON.valueToTree(mine.history(lan, null, null, 0, 20)));
    }

    @Test
    void theTerms_belongToOnePerson_andCannotBeWithdrawn() {
        String guest = trader();
        assertThat(mine.current(guest, TERMS_OF_USE, null)).isEmpty();

        set.execute(change(guest, TERMS_OF_USE, "platform", true));

        assertThat(mine.current(guest, TERMS_OF_USE, null)).singleElement().satisfies(state -> {
            assertThat(state.granted()).isTrue();
            assertThat(state.statementVersion()).isEqualTo("2026.12");
            assertThat(state.organizationId()).isNull();
            assertThat(state.changedByUserId()).isEqualTo(guest);
        });
        assertThat(mine.current(lan, TERMS_OF_USE, null)).isEmpty();
        conflict(change(guest, TERMS_OF_USE, "platform", false), "CONSENT_NOT_WITHDRAWABLE");
        verifyNoInteractions(owners);
    }

    @Test
    void anOrganizationsConsent_isSwitchedByAnyTradeMember_andEveryChangeIsKept() throws Exception {
        set.execute(change(lan, LISTING_AUTO_INTRODUCTION, LISTING, true));
        assertThat(checked(LISTING_AUTO_INTRODUCTION, LISTING).granted()).isTrue();

        set.execute(change(nam, LISTING_AUTO_INTRODUCTION, LISTING, false));

        assertThat(checked(LISTING_AUTO_INTRODUCTION, LISTING).granted()).isFalse();
        assertThat(mine.current(lan, null, null)).singleElement().satisfies(state -> {
            assertThat(state.granted()).isFalse();
            assertThat(state.changedByUserId()).isEqualTo(nam);
            assertThat(state.organizationId()).isEqualTo(organization);
        });
        PageResult<ConsentRecordResponse> history = mine.history(lan, LISTING_AUTO_INTRODUCTION, LISTING, 0, 1);
        assertThat(history.totalElements()).isEqualTo(2);
        assertThat(history.content()).extracting(r -> r.action().name()).containsExactly("WITHDRAWN");
        assertThat(mine.history(lan, null, null, 1, 1).content()).extracting(r -> r.action().name())
                .containsExactly("GRANTED");

        List<String> events = jdbc.queryForList(
                "SELECT CAST(envelope AS CHAR) FROM event_outbox WHERE event_type = 'consent.changed'"
                        + " ORDER BY id", String.class);
        assertThat(events).hasSize(2);
        for (String event : events) {
            FrozenSchemas.assertEvent("consentChanged", JSON.readTree(event));
        }
        JsonNode payload = JSON.readTree(events.get(0)).get("payload");
        assertThat(payload.get("statementHash").asText())
                .isEqualTo(statements.active(LISTING_AUTO_INTRODUCTION).statementHash());
    }

    @Test
    void anotherOrganization_seesNothing_andChangesNothing() {
        set.execute(change(lan, LISTING_AUTO_INTRODUCTION, LISTING, true));
        String stranger = member(organization("0312345679"), Set.of(OrganizationPermission.TRADE));

        assertThatThrownBy(() -> set.execute(change(stranger, LISTING_AUTO_INTRODUCTION, LISTING, false)))
                .isInstanceOf(ConsentScopeNotOwnedException.class);
        assertThat(mine.current(stranger, null, null)).isEmpty();
        assertThat(checked(LISTING_AUTO_INTRODUCTION, LISTING).granted()).isTrue();
        assertRecords(1);
    }

    @Test
    void withoutTrade_nothingIsAsked_andNothingIsRecorded() {
        String signer = member(organization, Set.of(OrganizationPermission.ADMINISTER));
        for (String userId : List.of(signer, trader())) {
            assertThatThrownBy(() -> set.execute(change(userId, LISTING_AUTO_INTRODUCTION, LISTING, true)))
                    .isInstanceOf(OrganizationPermissionDeniedException.class);
        }
        verifyNoInteractions(owners);
        assertRecords(0);
    }

    // open-in-view: the membership read before the owning service is asked must not answer the read under the lock.
    @Test
    void aMemberSuspendedWhileTheOwningServiceAnswers_changesNothing() {
        when(owners.ownerOrganizationId(ConsentScopeType.LISTING, LISTING)).thenAnswer(call -> {
            jdbc.update("UPDATE organization_membership SET status = 'SUSPENDED' WHERE user_id = ?", lan);
            return organization;
        });

        inOneSessionLikeAWebRequest(() ->
                assertThatThrownBy(() -> set.execute(change(lan, LISTING_AUTO_INTRODUCTION, LISTING, true)))
                        .isInstanceOf(OrganizationPermissionDeniedException.class));

        verify(owners).ownerOrganizationId(ConsentScopeType.LISTING, LISTING);
        assertRecords(0);
    }

    @Test
    void whenTheOwningServiceIsDown_nothingIsRecorded_andTheKeyIsStillFree() {
        when(owners.ownerOrganizationId(any(), anyString())).thenThrow(new DependencyUnavailableException("down"));
        SetConsentCommand command = change(lan, LISTING_AUTO_INTRODUCTION, LISTING, true);
        assertThatThrownBy(() -> set.execute(command)).isInstanceOf(DependencyUnavailableException.class);
        assertRecords(0);

        org.mockito.Mockito.reset(owners);
        when(owners.ownerOrganizationId(ConsentScopeType.LISTING, LISTING)).thenReturn(organization);
        assertThat(set.execute(command).granted()).isTrue();
    }

    @Test
    void aRepeatedKey_recordsOnce_evenAfterALaterChange_andAnotherBodyIsRefused() {
        SetConsentCommand first = change(lan, LISTING_AUTO_INTRODUCTION, LISTING, true);
        ConsentStateResponse recorded = set.execute(first);
        set.execute(change(nam, LISTING_AUTO_INTRODUCTION, LISTING, false));
        clearInvocations(owners);

        assertThat(set.execute(first)).isEqualTo(recorded);

        verifyNoInteractions(owners);
        assertRecords(2);
        assertThat(checked(LISTING_AUTO_INTRODUCTION, LISTING).granted()).isFalse();
        assertThatThrownBy(() -> set.execute(new SetConsentCommand(lan, first.idempotencyKey(), first.code(),
                first.scopeType(), first.scopeId(), false, first.statementVersion(),
                first.presentedStatementHash()))).isInstanceOf(IdempotencyKeyReusedException.class);
    }

    @Test
    void anotherWordingThanTheOneInForce_isRefused() {
        ConsentStatement active = statements.active(TERMS_OF_USE);
        conflict(new SetConsentCommand(lan, UUID.randomUUID(), TERMS_OF_USE, ConsentScopeType.PLATFORM, "platform",
                true, "2025.01", active.statementHash()), "CONSENT_STATEMENT_OUTDATED");
        conflict(new SetConsentCommand(lan, UUID.randomUUID(), TERMS_OF_USE, ConsentScopeType.PLATFORM, "platform",
                true, active.statementVersion(), "0".repeat(64)), "CONSENT_CONTENT_MISMATCH");
        assertRecords(0);
    }

    @Test
    void theInternalCheck_answersInOrder_andRefusesPlatform() {
        set.execute(change(lan, LISTING_AUTO_INTRODUCTION, LISTING, true));
        String other = UUID.randomUUID().toString();

        List<ConsentStateResponse> answers = check.execute(List.of(
                query(LISTING_AUTO_INTRODUCTION, other), query(LISTING_AUTO_INTRODUCTION, LISTING),
                query(RFQ_AUTO_INTRODUCTION, LISTING)));

        assertThat(answers).extracting(ConsentStateResponse::granted).containsExactly(false, true, false);
        assertThat(answers).extracting(ConsentStateResponse::scopeId)
                .containsExactly(other, LISTING, LISTING);
        assertThatThrownBy(() -> check.execute(List.of(query(TERMS_OF_USE, "platform"))))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void aMemberWhoLeft_noLongerSeesTheOrganizationsConsents() {
        set.execute(change(lan, LISTING_AUTO_INTRODUCTION, LISTING, true));
        set.execute(change(lan, TERMS_OF_USE, "platform", true));
        transactions.executeWithoutResult(status -> memberships.delete(lan));

        assertThat(mine.current(lan, null, null)).extracting(ConsentStateResponse::code).containsExactly(TERMS_OF_USE);
        assertThat(mine.current(nam, null, null)).extracting(ConsentStateResponse::code)
                .containsExactly(LISTING_AUTO_INTRODUCTION);
    }

    private SetConsentCommand change(String userId, ConsentCode code, String scopeId, boolean granted) {
        ConsentStatement active = statements.active(code);
        return new SetConsentCommand(userId, UUID.randomUUID(), code, code.scopeType(), scopeId, granted,
                active.statementVersion(), active.statementHash());
    }

    private static ConsentCheckQuery query(ConsentCode code, String scopeId) {
        return new ConsentCheckQuery(code, code.scopeType(), scopeId);
    }

    private ConsentStateResponse checked(ConsentCode code, String scopeId) {
        return check.execute(List.of(query(code, scopeId))).get(0);
    }

    private void conflict(SetConsentCommand command, String reason) {
        assertThatThrownBy(() -> set.execute(command)).isInstanceOfSatisfying(ConsentConflictException.class,
                e -> assertThat(e.getReason()).isEqualTo(reason));
    }

    private void inOneSessionLikeAWebRequest(Runnable request) {
        EntityManager session = entityManagers.createEntityManager();
        TransactionSynchronizationManager.bindResource(entityManagers, new EntityManagerHolder(session));
        try {
            request.run();
        } finally {
            TransactionSynchronizationManager.unbindResource(entityManagers);
            session.close();
        }
    }

    private void assertRecords(int expected) {
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM consent_record", Integer.class)).isEqualTo(expected);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM event_outbox", Integer.class)).isEqualTo(expected);
    }

    private String organization(String taxCode) {
        String id = UUID.randomUUID().toString();
        jdbc.update("INSERT INTO organization (organization_id, tax_code, type, trading_role, legal_name, status,"
                + " created_at) VALUES (?, ?, 'ENTERPRISE', 'SELLER', 'HTX', 'VERIFIED', NOW(6))", id, taxCode);
        return id;
    }

    private String member(String organizationId, Set<OrganizationPermission> permissions) {
        String id = trader();
        transactions.executeWithoutResult(status -> memberships.insert(
                OrganizationMembership.invited(organizationId, id, permissions, SEEDED)));
        return id;
    }

    private String trader() {
        String id = UUID.randomUUID().toString();
        UserProfile profile = UserProfile.create(new UserId(id), "Nguoi ban", Role.SELLER,
                new ContactInfo(id + "@example.com", null, null));
        profile.markEmailVerified(id + "@example.com", SEEDED);
        profiles.save(profile);
        return id;
    }
}
