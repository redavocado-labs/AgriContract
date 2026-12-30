package com.agricontract.user.application.usecase;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.agricontract.user.application.dto.ApproveOrganizationReviewCommand;
import com.agricontract.user.application.dto.BankAccountNameLookupResult;
import com.agricontract.user.application.dto.OrganizationReviewResponse;
import com.agricontract.user.application.dto.ProfileChangeResponse;
import com.agricontract.user.application.dto.ProposeOrganizationReviewCommand;
import com.agricontract.user.application.dto.RequestProfileChangeCommand;
import com.agricontract.user.application.dto.SubmitOrganizationApplicationCommand;
import com.agricontract.user.application.exception.BankAccountNotFoundException;
import com.agricontract.user.application.exception.DependencyUnavailableException;
import com.agricontract.user.application.exception.IdempotencyKeyReusedException;
import com.agricontract.user.application.port.BankAccountNames;
import com.agricontract.user.application.port.IdentityAccounts;
import com.agricontract.user.application.port.LockedStaffDenylist;
import com.agricontract.user.domain.exception.InvalidVerificationTransitionException;
import com.agricontract.user.domain.exception.OrganizationApplicationConflictException;
import com.agricontract.user.domain.exception.OrganizationNotFoundException;
import com.agricontract.user.domain.exception.OrganizationPermissionDeniedException;
import com.agricontract.user.domain.exception.TradingRoleMismatchException;
import com.agricontract.user.domain.model.OrganizationMembership;
import com.agricontract.user.domain.model.ReviewCheck;
import com.agricontract.user.domain.model.ReviewProposal;
import com.agricontract.user.domain.model.UserProfile;
import com.agricontract.user.domain.model.vo.ApplicantCapacity;
import com.agricontract.user.domain.model.vo.ContactInfo;
import com.agricontract.user.domain.model.vo.OrganizationPermission;
import com.agricontract.user.domain.model.vo.OrganizationType;
import com.agricontract.user.domain.model.vo.ReviewCheckResult;
import com.agricontract.user.domain.model.vo.ReviewCheckSubject;
import com.agricontract.user.domain.model.vo.ReviewOutcome;
import com.agricontract.user.domain.model.vo.Role;
import com.agricontract.user.domain.model.vo.TradingRole;
import com.agricontract.user.domain.model.vo.UserId;
import com.agricontract.user.domain.repository.OrganizationMembershipRepository;
import com.agricontract.user.domain.repository.UserProfileRepository;
import com.agricontract.user.infrastructure.contract.FrozenSchemas;
import com.agricontract.user.testsupport.KycDocumentFixtures;
import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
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
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * #884 (design §10.6c) on real MySQL with the bank stubbed: the holder name of an application, what the OPERATOR sees
 * of it, the event when an organization is VERIFIED, and a change of account by two OPERATORs.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE,
        properties = {"user.unverified-account.purge.enabled=false", "agricontract.eventing.outbox.enabled=false"})
@Testcontainers(disabledWithoutDocker = true)
class OrganizationBankAccountIntegrationTest {

    private static final String ADMIN = "0e66c774-e2dd-42fb-9d4c-d8e4a2d20250";
    private static final String TAX_CODE = "0312345678";
    private static final String ACCOUNT = "0011234567";
    private static final Instant SEEDED = Instant.parse("2026-12-01T00:00:00Z");
    private static final ObjectMapper JSON = JsonMapper.builder().findAndAddModules()
            .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS).build();

    @Container
    @ServiceConnection
    static MySQLContainer<?> mysql = new MySQLContainer<>("mysql:8.0");

    @MockBean private IdentityAccounts identityAccounts;
    @MockBean private LockedStaffDenylist denylist;
    @MockBean private BankAccountNames bank;

    @Autowired private LookupBankAccountNameUseCase lookup;
    @Autowired private SubmitOrganizationApplicationUseCase submit;
    @Autowired private RequestProfileChangeUseCase requestChange;
    @Autowired private ProposeOrganizationReviewDecisionUseCase propose;
    @Autowired private ApproveOrganizationReviewUseCase approve;
    @Autowired private GetOrganizationReviewUseCase getReview;
    @Autowired private ListOrganizationReviewsUseCase listReviews;
    @Autowired private GetMyOrganizationUseCase myOrganization;
    @Autowired private UserProfileRepository profiles;
    @Autowired private RevokeMemberAuthorizationUseCase revoke;
    @Autowired private LeaveMyOrganizationUseCase leave;
    @Autowired private OrganizationMembershipRepository memberships;
    @Autowired private TransactionTemplate transactions;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private EntityManagerFactory entityManagers;

    private String operatorA;
    private String operatorB;

    @BeforeEach
    void setUp() {
        for (String table : List.of("organization_authorization", "organization_notice_token",
                "organization_profile_change", "organization_audit_event", "organization_membership",
                "organization_review", "organization_application_document", "organization_application",
                "organization", "idempotency_record", "kyc_read_audit", "kyc_document", "event_outbox",
                "user_profiles")) {
            jdbc.update("DELETE FROM " + table);
        }
        profiles.save(UserProfile.createStaff(new UserId(ADMIN), "Quan tri", Role.ADMIN, "admin@example.test", ADMIN,
                SEEDED));
        operatorA = staff();
        operatorB = staff();
        bankAnswers("HTX CA PHE DAK LAK");
    }

    // --- lookup ---

    @Test
    void lookup_comparesWithTheNameTheCallerAppliesUnder_andStoresNothing() throws Exception {
        String seller = trader("HTX Cà phê Đắk Lắk");

        BankAccountNameLookupResult result = lookup.execute(seller, TAX_CODE, "VCB", ACCOUNT);

        FrozenSchemas.assertApi("BankAccountNameLookupResult", JSON.valueToTree(result));
        assertThat(result).isEqualTo(new BankAccountNameLookupResult("VCB", "******4567", "HTX CA PHE DAK LAK", true));
        verify(bank).holderOf("VCB", ACCOUNT, "HTX Cà phê Đắk Lắk");
        assertThat(count("organization_application")).isZero();
        bankAnswers("NGUYEN VAN A");
        assertThat(lookup.execute(seller, TAX_CODE, "VCB", ACCOUNT).matchesLegalName()).isFalse();
    }

    @Test
    void lookup_neverUsesTheNameOfAnotherOrganization_whichWouldTellThatItIsOnThePlatform() {
        verifiedOrganization("HTX Cà phê Đắk Lắk");
        String stranger = trader("Nguoi la");

        assertThat(lookup.execute(stranger, TAX_CODE, "VCB", ACCOUNT).matchesLegalName()).isFalse();
        verify(bank).holderOf("VCB", ACCOUNT, "Nguoi la");
    }

    @Test
    void lookup_ofAnUnknownAccount_isNotFound() {
        String seller = trader("HTX A");
        when(bank.holderOf(any(), any(), any())).thenReturn(Optional.empty());
        assertThatThrownBy(() -> lookup.execute(seller, TAX_CODE, "VCB", ACCOUNT))
                .isInstanceOf(BankAccountNotFoundException.class);
    }

    // --- application ---

    @Test
    void application_holderIsTheOrganization_theOperatorSeesIt_andTheAccountIsPublishedWhenVerified()
            throws Exception {
        String seller = trader("HTX Cà phê Đắk Lắk");
        String reviewId = reviewOfApplication(submit.execute(application(seller)).applicationId());

        OrganizationReviewResponse.Submission submission = getReview.execute(operatorA, "OPERATOR", reviewId)
                .submission();
        assertThat(submission.maskedBankAccount()).isEqualTo("******4567");
        assertThat(submission.bankCode()).isEqualTo("VCB");
        assertThat(submission.accountHolderName()).isEqualTo("HTX CA PHE DAK LAK");
        assertThat(submission.accountHolderMatchesLegalName()).isTrue();
        assertThat(events()).isEmpty();

        approveFully(reviewId);

        JsonNode event = onlyEvent();
        FrozenSchemas.assertEvent("userOrganizationBankAccountSet", event);
        assertThat(event.at("/payload/organizationId").asText())
                .isEqualTo(myOrganization.execute(seller).organizationId());
        assertThat(event.at("/payload/accountNumber").asText()).isEqualTo(ACCOUNT);
        assertThat(event.at("/payload/accountHolderName").asText()).isEqualTo("HTX CA PHE DAK LAK");
        assertThat(myOrganization.execute(seller).maskedBankAccount()).isEqualTo("******4567");
    }

    @Test
    void application_withAnotherHolder_isAccepted_andTheOperatorSeesTheMismatch() throws Exception {
        bankAnswers("NGUYEN VAN A");
        String reviewId = reviewOfApplication(submit.execute(application(trader("HTX B"))).applicationId());

        OrganizationReviewResponse review = getReview.execute(operatorA, "OPERATOR", reviewId);

        FrozenSchemas.assertApi("OrganizationReview", JSON.valueToTree(review));
        assertThat(review.submission().accountHolderName()).isEqualTo("NGUYEN VAN A");
        assertThat(review.submission().accountHolderMatchesLegalName()).isFalse();
    }

    @Test
    void application_ofAHousehold_mayUseItsOwnersAccount() {
        bankAnswers("NGUYEN VAN HUNG");
        String reviewId = reviewOfApplication(submit.execute(application(trader("Hộ KD Hùng"),
                OrganizationType.HOUSEHOLD, "Nguyễn Văn Hùng", null)).applicationId());

        assertThat(getReview.execute(operatorA, "OPERATOR", reviewId).submission().accountHolderMatchesLegalName())
                .isTrue();
    }

    @Test
    void application_needsTheBanksAnswer_butARepeatOfAStoredOneDoesNot() {
        String seller = trader("HTX C");
        SubmitOrganizationApplicationCommand command = application(seller);
        when(bank.holderOf(any(), any(), any())).thenThrow(new DependencyUnavailableException("down"));
        assertThatThrownBy(() -> submit.execute(command)).isInstanceOf(DependencyUnavailableException.class);
        assertThat(count("organization_application")).isZero();
        assertThat(count("idempotency_record")).isZero();

        org.mockito.Mockito.reset(bank);
        when(bank.holderOf(any(), any(), any())).thenReturn(Optional.empty());
        assertThatThrownBy(() -> submit.execute(command)).isInstanceOf(IllegalArgumentException.class);
        assertThat(count("organization_application")).isZero();

        bankAnswers("HTX C");
        String applicationId = submit.execute(command).applicationId();
        when(bank.holderOf(any(), any(), any())).thenThrow(new DependencyUnavailableException("down"));
        assertThat(submit.execute(command).applicationId()).isEqualTo(applicationId);
    }

    @Test
    void application_ofACallerWhoMayNotApply_isRefusedWithoutAskingTheBank() {
        String representative = verifiedOrganization("HTX N");
        String waiting = trader("HTX O");
        SubmitOrganizationApplicationCommand open = application(waiting);
        String applicationId = submit.execute(open).applicationId();
        String buyer = trader("Cong ty P", Role.BUYER);
        String unverified = trader("HTX Q");
        jdbc.update("UPDATE user_profiles SET verified_email = NULL WHERE user_id = ?", unverified);
        bankIsDown();

        assertThatThrownBy(() -> submit.execute(application(buyer))).isInstanceOf(TradingRoleMismatchException.class);
        assertThatThrownBy(() -> submit.execute(application(representative)))
                .isInstanceOf(OrganizationApplicationConflictException.class);
        assertThatThrownBy(() -> submit.execute(application(waiting)))
                .isInstanceOf(OrganizationApplicationConflictException.class);
        assertThatThrownBy(() -> submit.execute(application(unverified)))
                .isInstanceOf(InvalidVerificationTransitionException.class);
        assertThat(submit.execute(open).applicationId()).isEqualTo(applicationId);
        verify(bank, never()).holderOf(any(), any(), any());
    }

    @Test
    void joiningAnOrganization_leavesItsAccountAlone_andPublishesNothing() {
        String representative = verifiedOrganization("HTX Cà phê Đắk Lắk");
        String employee = trader("Nam");
        SubmitOrganizationApplicationCommand join = application(employee, OrganizationType.ENTERPRISE,
                "Nguyễn Văn Hùng", Set.of(OrganizationPermission.TRADE));

        approveFully(reviewOfApplication(submit.execute(new SubmitOrganizationApplicationCommand(join.actorId(),
                join.idempotencyKey(), join.taxCode(), join.organizationType(), join.tradingRole(),
                join.applicantCapacity(), join.documentIds(), true, join.legalRepresentativeName(),
                join.legalRepresentativeContact(), join.requestedPermissions(), join.authorizationExpiresOn(), "ACB",
                "99998888", true)).applicationId()));

        assertThat(myOrganization.execute(representative).maskedBankAccount()).isEqualTo("******4567");
        assertThat(events()).isEmpty();
    }

    @Test
    void anApplicationFromBeforeTheLookup_isStillApproved_withoutAnEvent() {
        String seller = trader("HTX D");
        String reviewId = reviewOfApplication(submit.execute(application(seller)).applicationId());
        jdbc.update("UPDATE organization_application SET bank_account_holder_name = NULL");

        assertThat(getReview.execute(operatorA, "OPERATOR", reviewId).submission().accountHolderMatchesLegalName())
                .isNull();
        approveFully(reviewId);

        assertThat(myOrganization.execute(seller).status()).isEqualTo("VERIFIED");
        assertThat(events()).isEmpty();
    }

    // --- change of account ---

    @Test
    void change_keepsTheOldAccountUntilTwoOperatorsApprove_thenPublishesTheNewOne() throws Exception {
        String representative = verifiedOrganization("HTX Cà phê Đắk Lắk");
        bankAnswers("HTX CA PHE DAK LAK CN2");
        RequestProfileChangeCommand command = change(representative, "ACB", "99998888");

        ProfileChangeResponse pending = requestChange.execute(command);

        FrozenSchemas.assertApi("ProfileChangeRequest", JSON.valueToTree(pending));
        assertThat(pending.status()).isEqualTo("PENDING");
        assertThat(myOrganization.execute(representative).maskedBankAccount()).isEqualTo("******4567");
        String reviewId = openChange();
        assertThat(listReviews.execute(null, null, 0, 20).content())
                .extracting(OrganizationReviewResponse::reviewId).contains(reviewId);
        OrganizationReviewResponse review = getReview.execute(operatorA, "OPERATOR", reviewId);
        assertThat(review.kind()).isEqualTo("PROFILE_CHANGE");
        assertThat(review.organizationName()).isEqualTo("HTX Cà phê Đắk Lắk");
        assertThat(review.documentIds()).isEmpty();
        assertThat(review.submission().maskedBankAccount()).isEqualTo("****8888");
        assertThat(review.submission().accountHolderName()).isEqualTo("HTX CA PHE DAK LAK CN2");
        assertThat(review.submission().accountHolderMatchesLegalName()).isFalse();
        assertThatThrownBy(() -> requestChange.execute(change(representative, "ACB", "77776666")))
                .isInstanceOf(OrganizationApplicationConflictException.class);

        approveFully(reviewId);

        assertThat(myOrganization.execute(representative).maskedBankAccount()).isEqualTo("****8888");
        JsonNode event = onlyEvent();
        FrozenSchemas.assertEvent("userOrganizationBankAccountSet", event);
        assertThat(event.at("/payload/bankCode").asText()).isEqualTo("ACB");
        assertThat(event.at("/payload/accountNumber").asText()).isEqualTo("99998888");
        // the same request again answers where it stands; the key is bound to its account
        assertThat(requestChange.execute(command).status()).isEqualTo("APPROVED");
        assertThatThrownBy(() -> requestChange.execute(new RequestProfileChangeCommand(representative,
                command.idempotencyKey(), "ACB", "77776666"))).isInstanceOf(IdempotencyKeyReusedException.class);
        assertThat(jdbc.queryForList("SELECT details FROM organization_audit_event"
                + " WHERE action IN ('PROFILE_CHANGE_REQUESTED', 'BANK_ACCOUNT_CHANGED')", String.class))
                .hasSize(2).noneMatch(details -> details.contains("99998888") || details.contains(ACCOUNT));
    }

    @Test
    void change_rejected_changesNothing_andANewOneCanBeSent() {
        String representative = verifiedOrganization("HTX E");
        RequestProfileChangeCommand command = change(representative, "ACB", "99998888");
        requestChange.execute(command);
        propose.execute(new ProposeOrganizationReviewCommand(operatorA, UUID.randomUUID(), openChange(),
                new ReviewProposal(ReviewOutcome.REJECT, checks(), null, "Tài khoản không đứng tên tổ chức")));

        ProfileChangeResponse rejected = requestChange.execute(command);

        assertThat(rejected.status()).isEqualTo("REJECTED");
        assertThat(rejected.reason()).isEqualTo("Tài khoản không đứng tên tổ chức");
        assertThat(myOrganization.execute(representative).maskedBankAccount()).isEqualTo("******4567");
        assertThat(events()).isEmpty();
        assertThat(requestChange.execute(change(representative, "ACB", "77776666")).status()).isEqualTo("PENDING");
    }

    @Test
    void change_isRefusedToAMemberWithAdminister_whileTheRepresentativeHasAnAccount() {
        verifiedOrganization("HTX F");
        String administrator = member("Lan", Set.of(OrganizationPermission.TRADE, OrganizationPermission.ADMINISTER));

        assertRefused(administrator);
        assertThatThrownBy(() -> requestChange.execute(change(trader("Tu"), "ACB", "99998888")))
                .isInstanceOf(OrganizationNotFoundException.class);
        assertThat(count("organization_profile_change")).isZero();
    }

    @Test
    void change_whichMayNotBeAsked_isRefusedWithoutAskingTheBank() {
        String representative = verifiedOrganization("HTX R");
        String administrator = member("Lan", Set.of(OrganizationPermission.TRADE, OrganizationPermission.ADMINISTER));
        bankIsDown();
        assertRefused(administrator);
        verify(bank, never()).holderOf(any(), any(), any());

        bankAnswers("HTX R");
        RequestProfileChangeCommand open = change(representative, "ACB", "99998888");
        requestChange.execute(open);
        bankIsDown();
        assertThatThrownBy(() -> requestChange.execute(change(representative, "ACB", "77776666")))
                .isInstanceOf(OrganizationApplicationConflictException.class);
        // the open change is its own: a repeat still answers it
        assertThat(requestChange.execute(open).status()).isEqualTo("PENDING");
        verify(bank, never()).holderOf(any(), any(), any());
    }

    // The caller loses the right, or another change opens, while the bank is answering.
    @Test
    void change_isCheckedAgainUnderTheLock_afterTheBankAnswered() {
        String representative = verifiedOrganization("HTX S");
        org.mockito.Mockito.reset(bank);
        when(bank.holderOf(any(), any(), any())).thenAnswer(call -> {
            jdbc.update("UPDATE organization_membership SET status = 'SUSPENDED' WHERE user_id = ?", representative);
            return Optional.of("HTX S");
        });
        inOneSessionLikeAWebRequest(() -> assertRefused(representative));

        jdbc.update("UPDATE organization_membership SET status = 'ACTIVE' WHERE user_id = ?", representative);
        org.mockito.Mockito.reset(bank);
        when(bank.holderOf(any(), any(), any())).thenAnswer(call -> {
            bankAnswers("HTX S");
            requestChange.execute(change(representative, "ACB", "77776666"));
            return Optional.of("HTX S");
        });
        assertThatThrownBy(() -> requestChange.execute(change(representative, "ACB", "99998888")))
                .isInstanceOf(OrganizationApplicationConflictException.class);
        assertThat(count("organization_profile_change")).isOne();
    }

    @ParameterizedTest
    @CsvSource({"TRADE", "SIGN", "ADMINISTER"})
    void change_byTheRegistrant_whileTheRepresentativeHasNoAccount_andNotByAnotherMember(
            OrganizationPermission byLetter) {
        String registrant = member("HTX G", Set.of(byLetter));
        String administrator = member("Lan", Set.of(OrganizationPermission.TRADE, OrganizationPermission.ADMINISTER));

        assertRefused(administrator);
        assertThat(requestChange.execute(change(registrant, "ACB", "99998888")).status()).isEqualTo("PENDING");
    }

    @Test
    void change_byTheRegistrant_isRefusedOnceTheRepresentativeHasAnAccount() {
        String registrant = member("HTX H", Set.of(OrganizationPermission.ADMINISTER));
        String representative = verifiedOrganization("Giam doc");

        assertRefused(registrant);
        assertThat(requestChange.execute(change(representative, "ACB", "99998888")).status()).isEqualTo("PENDING");
    }

    @ParameterizedTest
    @CsvSource({"TRADE", "ADMINISTER"})
    void change_byTheRegistrant_isRefusedAfterTheirAuthorizationEnded(OrganizationPermission byLetter) {
        String registrant = member("HTX I", Set.of(byLetter));
        jdbc.update("UPDATE organization_authorization SET expires_at = '2026-01-01 00:00:00'");
        jdbc.update("UPDATE organization_membership SET authorization_expires_at = '2026-01-01 00:00:00'");

        assertRefused(registrant);
    }

    @Test
    void change_byTheRegistrant_isRefusedAfterTheirLetterWasRevoked() {
        String registrant = member("HTX K", Set.of(OrganizationPermission.TRADE, OrganizationPermission.ADMINISTER));
        String administrator = member("Lan", Set.of(OrganizationPermission.ADMINISTER));
        revoke.execute(administrator, UUID.randomUUID(), registrant, Set.of(OrganizationPermission.ADMINISTER),
                "Thu hoi");

        assertRefused(registrant);
    }

    @Test
    void change_byTheRegistrant_isRefusedAfterTheyLeft_alsoWhenInvitedBack() {
        String registrant = member("HTX L", Set.of(OrganizationPermission.TRADE));
        String administrator = member("Lan", Set.of(OrganizationPermission.ADMINISTER));
        String organizationId = myOrganization.execute(administrator).organizationId();
        leave.execute(registrant, UUID.randomUUID());

        assertThatThrownBy(() -> requestChange.execute(change(registrant, "ACB", "99998888")))
                .isInstanceOf(OrganizationNotFoundException.class);
        transactions.executeWithoutResult(tx -> memberships.insert(OrganizationMembership.invited(organizationId,
                registrant, Set.of(OrganizationPermission.TRADE), Instant.now())));
        assertRefused(registrant);
    }

    @Test
    void change_byASuspendedRepresentative_isRefused() {
        String representative = verifiedOrganization("HTX M");
        jdbc.update("UPDATE organization_membership SET status = 'SUSPENDED' WHERE user_id = ?", representative);

        assertRefused(representative);
    }

    // --- helpers ---

    private void bankAnswers(String holder) {
        org.mockito.Mockito.reset(bank);
        when(bank.holderOf(any(), any(), any())).thenReturn(Optional.of(holder));
    }

    // open-in-view: the entities read before the bank call must not answer the reads under the lock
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

    private void bankIsDown() {
        org.mockito.Mockito.reset(bank);
        when(bank.holderOf(any(), any(), any())).thenThrow(new DependencyUnavailableException("down"));
        org.mockito.Mockito.clearInvocations(bank);
    }

    private void assertRefused(String userId) {
        assertThatThrownBy(() -> requestChange.execute(change(userId, "ACB", "99998888")))
                .isInstanceOf(OrganizationPermissionDeniedException.class);
        assertThat(count("organization_profile_change")).isZero();
    }

    // Approved with an authorization letter; the first one opens the organization, whose representative has no account.
    private String member(String name, Set<OrganizationPermission> letterPermissions) {
        String userId = trader(name);
        approveFully(reviewOfApplication(submit.execute(application(userId, OrganizationType.ENTERPRISE,
                "Nguyễn Văn Hùng", letterPermissions)).applicationId()));
        return userId;
    }

    // Its own event is removed, so a test sees only what follows.
    private String verifiedOrganization(String name) {
        String representative = trader(name);
        approveFully(reviewOfApplication(submit.execute(application(representative)).applicationId()));
        jdbc.update("DELETE FROM event_outbox");
        return representative;
    }

    private SubmitOrganizationApplicationCommand application(String userId) {
        return application(userId, OrganizationType.ENTERPRISE, null, null);
    }

    // letterPermissions null: the applicant is the legal representative
    private SubmitOrganizationApplicationCommand application(String userId, OrganizationType type,
                                                             String representative,
                                                             Set<OrganizationPermission> letterPermissions) {
        boolean authorized = letterPermissions != null;
        List<String> documents = new ArrayList<>(List.of(KycDocumentFixtures.insertReadyBusinessLicense(jdbc, userId)));
        if (authorized) {
            documents.add(KycDocumentFixtures.insertReadyAuthorizationLetter(jdbc, userId));
        }
        return new SubmitOrganizationApplicationCommand(userId, UUID.randomUUID(), TAX_CODE, type,
                TradingRole.SELLER, authorized ? ApplicantCapacity.AUTHORIZED_PERSON
                : ApplicantCapacity.LEGAL_REPRESENTATIVE, documents, true, representative,
                authorized ? "giamdoc@example.test" : null, letterPermissions,
                authorized ? LocalDate.now(ZoneId.of("Asia/Ho_Chi_Minh")).plusMonths(6) : null, "VCB", ACCOUNT, true);
    }

    private static RequestProfileChangeCommand change(String userId, String bankCode, String accountNumber) {
        return new RequestProfileChangeCommand(userId, UUID.randomUUID(), bankCode, accountNumber);
    }

    private String reviewOfApplication(String applicationId) {
        return jdbc.queryForObject("SELECT review_id FROM organization_review WHERE application_id = ?",
                String.class, applicationId);
    }

    private String openChange() {
        return jdbc.queryForObject("SELECT review_id FROM organization_review WHERE kind = 'PROFILE_CHANGE'"
                + " AND stage = 'WAITING_MAKER'", String.class);
    }

    private void approveFully(String reviewId) {
        propose.execute(new ProposeOrganizationReviewCommand(operatorA, UUID.randomUUID(), reviewId,
                new ReviewProposal(ReviewOutcome.APPROVE, checks(), null, null)));
        approve.execute(new ApproveOrganizationReviewCommand(operatorB, UUID.randomUUID(), reviewId, true, null, null));
    }

    private static List<ReviewCheck> checks() {
        return List.of(new ReviewCheck(ReviewCheckSubject.LEGAL_ENTITY, "dangkykinhdoanh.gov.vn",
                ReviewCheckResult.MATCH, Instant.parse("2026-12-20T02:00:00Z")));
    }

    private List<String> events() {
        return jdbc.queryForList("SELECT envelope FROM event_outbox"
                + " WHERE event_type = 'user.organization_bank_account_set'", String.class);
    }

    private JsonNode onlyEvent() throws Exception {
        assertThat(events()).hasSize(1);
        return JSON.readTree(events().get(0));
    }

    private int count(String table) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM " + table, Integer.class);
    }

    private String trader(String name) {
        return trader(name, Role.SELLER);
    }

    private String trader(String name, Role role) {
        String id = UUID.randomUUID().toString();
        UserProfile profile = UserProfile.create(new UserId(id), name, role,
                new ContactInfo(id + "@example.test", null, null));
        profile.markEmailVerified(id + "@example.test", SEEDED);
        profiles.save(profile);
        return id;
    }

    private String staff() {
        String id = UUID.randomUUID().toString();
        profiles.save(UserProfile.createStaff(new UserId(id), "Nhan vien", Role.OPERATOR, id + "@example.test", ADMIN,
                SEEDED));
        return id;
    }
}
