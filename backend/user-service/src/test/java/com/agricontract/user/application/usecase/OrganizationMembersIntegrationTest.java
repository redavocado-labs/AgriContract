package com.agricontract.user.application.usecase;

import com.agricontract.user.application.dto.ApproveOrganizationReviewCommand;
import com.agricontract.user.application.dto.ApplyLockChangeCommand;
import com.agricontract.user.domain.model.vo.LockAction;
import com.agricontract.user.application.dto.OrganizationAuthorityDecision;
import com.agricontract.user.application.dto.OrganizationAuthorizationResponse;
import com.agricontract.user.application.dto.OrganizationInvitationResponse;
import com.agricontract.user.application.dto.OrganizationMemberResponse;
import com.agricontract.user.application.dto.OrganizationReviewResponse;
import com.agricontract.user.application.dto.ProposeOrganizationReviewCommand;
import com.agricontract.user.application.dto.SubmitOrganizationApplicationCommand;
import com.agricontract.user.application.dto.SubmitOrganizationAuthorizationCommand;
import com.agricontract.user.application.port.BankAccountNames;
import com.agricontract.user.application.port.IdentityAccounts;
import com.agricontract.user.application.port.KycFileStore;
import com.agricontract.user.application.port.LockedStaffDenylist;
import com.agricontract.user.domain.exception.KycDocumentConflictException;
import com.agricontract.user.domain.exception.OrganizationMembershipConflictException;
import com.agricontract.user.domain.exception.OrganizationNotFoundException;
import com.agricontract.user.domain.exception.OrganizationPermissionDeniedException;
import com.agricontract.user.domain.exception.OrganizationReviewConflictException;
import com.agricontract.user.domain.exception.TradingRoleMismatchException;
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
import com.agricontract.user.domain.repository.UserProfileRepository;
import com.agricontract.user.infrastructure.contract.FrozenSchemas;
import com.agricontract.user.testsupport.KycDocumentFixtures;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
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

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static com.agricontract.user.domain.model.vo.OrganizationPermission.ADMINISTER;
import static com.agricontract.user.domain.model.vo.OrganizationPermission.SIGN;
import static com.agricontract.user.domain.model.vo.OrganizationPermission.TRADE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * #837 design §10.2-§10.6 on real MySQL: invitations, TRADE, authorization letters by two OPERATORs, revocation and
 * removal effective at once, the end of a letter with its reminders, and the internal authority check.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE,
        properties = {"user.unverified-account.purge.enabled=false", "user.organization-authorization-end.enabled=false"})
@Testcontainers(disabledWithoutDocker = true)
class OrganizationMembersIntegrationTest {

    private static final String ADMIN = "0e66c774-e2dd-42fb-9d4c-d8e4a2d20250";
    private static final Instant SEEDED = Instant.parse("2026-12-01T00:00:00Z");
    private static final ZoneId VN = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final ObjectMapper JSON = new ObjectMapper();

    @Container
    @ServiceConnection
    static MySQLContainer<?> mysql = new MySQLContainer<>("mysql:8.0");

    @MockBean private IdentityAccounts identityAccounts;
    @MockBean private LockedStaffDenylist denylist;
    @MockBean private BankAccountNames bankAccountNames;
    @MockBean private KycFileStore fileStore;

    @Autowired private SubmitOrganizationApplicationUseCase apply;
    @Autowired private ProposeOrganizationReviewDecisionUseCase propose;
    @Autowired private ApproveOrganizationReviewUseCase approve;
    @Autowired private GetOrganizationReviewUseCase getReview;
    @Autowired private GetMyOrganizationUseCase myOrganization;
    @Autowired private InviteOrganizationMemberUseCase invite;
    @Autowired private ListOrganizationInvitationsUseCase invitations;
    @Autowired private CancelOrganizationInvitationUseCase cancel;
    @Autowired private AnswerOrganizationInvitationUseCase answer;
    @Autowired private ListMyOrganizationMembersUseCase members;
    @Autowired private RemoveOrganizationMemberUseCase remove;
    @Autowired private SetMemberTradePermissionUseCase trade;
    @Autowired private RevokeMemberAuthorizationUseCase revoke;
    @Autowired private SubmitOrganizationAuthorizationUseCase submitLetter;
    @Autowired private ListMyOrganizationAuthorizationsUseCase letters;
    @Autowired private CheckOrganizationAuthorityUseCase authority;
    @Autowired private ProcessAuthorizationEndsUseCase ends;
    @Autowired private ApplyLockChangeUseCase applyLock;
    @Autowired private DeleteMyKycDocumentUseCase deleteDocument;
    @Autowired private UserProfileRepository profiles;
    @Autowired private JdbcTemplate jdbc;

    private String operatorA;
    private String operatorB;
    private String representative;
    private String organizationId;

    @BeforeEach
    void setUp() {
        org.mockito.Mockito.when(bankAccountNames.holderOf(org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any()))
                .thenReturn(java.util.Optional.of("CTY THU MUA"));
        for (String table : List.of("organization_authorization_reminder", "organization_authorization",
                "organization_invitation", "organization_notice_token", "organization_audit_event",
                "organization_membership", "organization_review", "organization_application_document",
                "organization_application", "organization", "idempotency_record", "kyc_read_audit", "kyc_document",
                "event_outbox", "user_profiles")) {
            jdbc.update("DELETE FROM " + table);
        }
        profiles.save(UserProfile.createStaff(new UserId(ADMIN), "Quan tri", Role.ADMIN, "admin@example.test", ADMIN,
                SEEDED));
        operatorA = staff();
        operatorB = staff();
        representative = trader("Hung", Role.BUYER);
        applyAs(representative, "0312345678", null);
        organizationId = myOrganization.execute(representative).organizationId();
        jdbc.update("DELETE FROM event_outbox");
    }

    @Test
    void anInvitedPerson_joinsWithTradeAtOnce_andTheInvitationWorksOnce() throws Exception {
        String lan = trader("Lan", Role.BUYER);
        UUID key = UUID.randomUUID();
        OrganizationInvitationResponse sent = invite.execute(representative, key, " " + lan.toUpperCase()
                + "@EXAMPLE.com ", Set.of(TRADE));
        assertThat(invite.execute(representative, key, lan + "@example.com", Set.of(TRADE)).invitationId())
                .isEqualTo(sent.invitationId());

        JsonNode command = commands("notification.organization_invitation_requested").get(0);
        FrozenSchemas.assertNotificationCommand("organizationInvitationRequested", command);
        assertThat(command.get("payload").get("recipientEmail").asText()).isEqualTo(lan + "@example.com");
        assertThat(Duration.between(Instant.now(), sent.expiresAt())).isBetween(Duration.ofDays(6), Duration.ofDays(7));
        assertThat(invitations.received(lan)).extracting(OrganizationInvitationResponse::status)
                .containsExactly("PENDING");
        assertThatThrownBy(() -> invite.execute(representative, UUID.randomUUID(), lan + "@example.com",
                Set.of(TRADE))).isInstanceOf(OrganizationMembershipConflictException.class);

        answer.accept(lan, UUID.randomUUID(), sent.invitationId());

        assertThat(authority.execute(lan, organizationId, TRADE).allowed()).isTrue();
        assertThat(authority.execute(lan, organizationId, SIGN).reason()).isEqualTo("PERMISSION_MISSING");
        assertThat(invitations.sent(representative)).extracting(OrganizationInvitationResponse::status)
                .containsExactly("ACCEPTED");
        assertThatThrownBy(() -> answer.accept(lan, UUID.randomUUID(), sent.invitationId()))
                .isInstanceOf(OrganizationMembershipConflictException.class);
        assertThatThrownBy(() -> invite.execute(representative, UUID.randomUUID(), lan + "@example.com",
                Set.of(TRADE))).isInstanceOf(OrganizationMembershipConflictException.class);
    }

    @Test
    void anInvitation_isBoundToTheVerifiedEmail_theRole_andSevenDays() {
        String lan = trader("Lan", Role.BUYER);
        String seller = trader("Ban", Role.SELLER);
        String unverified = UUID.randomUUID().toString();
        profiles.save(UserProfile.create(new UserId(unverified), "Tu", Role.BUYER,
                new ContactInfo(unverified + "@example.com", null, null)));
        String forLan = inviteFor(lan);

        assertThatThrownBy(() -> answer.accept(seller, UUID.randomUUID(), forLan))
                .isInstanceOf(OrganizationNotFoundException.class);
        String forUnverified = inviteFor(unverified);
        assertThatThrownBy(() -> answer.accept(unverified, UUID.randomUUID(), forUnverified))
                .isInstanceOf(OrganizationNotFoundException.class);
        assertThat(invitations.received(unverified)).isEmpty();
        String forSeller = inviteFor(seller);
        assertThatThrownBy(() -> answer.accept(seller, UUID.randomUUID(), forSeller))
                .isInstanceOf(TradingRoleMismatchException.class);
        answer.decline(seller, UUID.randomUUID(), forSeller);

        jdbc.update("UPDATE organization_invitation SET expires_at = ? WHERE invitation_id = ?",
                utc(Instant.now().minusSeconds(1)), forLan);
        assertThat(invitations.received(lan)).extracting(OrganizationInvitationResponse::status)
                .containsExactly("EXPIRED");
        assertThatThrownBy(() -> answer.accept(lan, UUID.randomUUID(), forLan))
                .isInstanceOf(OrganizationMembershipConflictException.class);
        // an ended invitation does not block a new one, and a cancelled one cannot be accepted
        String again = inviteFor(lan);
        cancel.execute(representative, UUID.randomUUID(), again);
        assertThatThrownBy(() -> answer.accept(lan, UUID.randomUUID(), again))
                .isInstanceOf(OrganizationMembershipConflictException.class);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM organization_membership", Integer.class)).isEqualTo(1);
    }

    @Test
    void anInvitation_stopsWorkingWhenItsSenderIsRemoved_butCanStillBeDeclined() {
        String nam = join("Nam", Set.of(ADMINISTER));
        String lan = trader("Lan", Role.BUYER);
        String binh = trader("Binh", Role.BUYER);
        String forLan = inviteFrom(nam, lan);
        String forBinh = inviteFrom(nam, binh);
        remove.execute(representative, UUID.randomUUID(), nam);

        assertAcceptRefused(lan, forLan);
        answer.decline(binh, UUID.randomUUID(), forBinh);
        assertThat(invitations.received(binh)).extracting(OrganizationInvitationResponse::status)
                .containsExactly("DECLINED");

        // the sender coming back as a member without ADMINISTER, or in another organization, does not revive it
        answer.accept(nam, UUID.randomUUID(), inviteFor(nam));
        assertAcceptRefused(lan, forLan);
        remove.execute(representative, UUID.randomUUID(), nam);
        applyAs(nam, "0399999999", null);
        assertAcceptRefused(lan, forLan);
    }

    @Test
    void anInvitationOfTheRepresentative_isRefusedWhileSuspended_andWorksOnceTheSuspensionEnds() {
        String lan = trader("Lan", Role.BUYER);
        String forLan = inviteWithAdminister(lan);
        suspend(representative);
        assertAcceptRefused(lan, forLan);

        jdbc.update("UPDATE organization_membership SET status = 'ACTIVE', suspended_at = NULL,"
                + " suspension_reason = NULL WHERE user_id = ?", representative);
        answer.accept(lan, UUID.randomUUID(), forLan);
        assertThat(authority.execute(lan, organizationId, ADMINISTER).allowed()).isTrue();
    }

    @Test
    void afterAChangeOfRepresentative_anOfferOfAdministerIsRefused_evenIfTheSenderStillAdministers() {
        String lan = trader("Lan", Role.BUYER);
        String binh = trader("Binh", Role.BUYER);
        String administer = inviteWithAdminister(lan);
        String tradeOnly = inviteFor(binh);
        // replaced, then given ADMINISTER again
        jdbc.update("UPDATE organization_membership SET legal_representative = FALSE WHERE user_id = ?",
                representative);
        assertThat(authority.execute(representative, organizationId, ADMINISTER).allowed()).isTrue();

        assertAcceptRefused(lan, administer);
        answer.accept(binh, UUID.randomUUID(), tradeOnly);
        assertThat(authority.execute(binh, organizationId, TRADE).allowed()).isTrue();
    }

    @Test
    void onlyTheRepresentativeInvitesAnAdministrator_neverSign_andATradeMemberInvitesNobody() {
        String nam = join("Nam", Set.of(TRADE, ADMINISTER));
        String lan = join("Lan", Set.of(TRADE));

        assertThatThrownBy(() -> invite.execute(nam, UUID.randomUUID(), "x@example.com", Set.of(ADMINISTER)))
                .isInstanceOf(OrganizationPermissionDeniedException.class);
        assertThatThrownBy(() -> invite.execute(representative, UUID.randomUUID(), "x@example.com", Set.of(SIGN)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> invite.execute(lan, UUID.randomUUID(), "x@example.com", Set.of(TRADE)))
                .isInstanceOf(OrganizationPermissionDeniedException.class);
        assertThatThrownBy(() -> invitations.sent(lan)).isInstanceOf(OrganizationPermissionDeniedException.class);
        assertThat(invite.execute(nam, UUID.randomUUID(), "x@example.com", Set.of(TRADE)).status())
                .isEqualTo("PENDING");
        // an invited administrator has no end date
        assertThat(myOrganization.execute(nam).myAuthorizationExpiresAt()).isNull();
        assertThat(members.execute(lan)).extracting(OrganizationMemberResponse::email).containsOnlyNulls();
        assertThat(members.execute(nam)).extracting(OrganizationMemberResponse::email).doesNotContainNull();
        assertThat(members.execute(nam)).extracting(OrganizationMemberResponse::isLegalRepresentative)
                .containsExactly(true, false, false);
    }

    @Test
    void trade_isGrantedAndWithdrawnAtOnce_butNeverFromTheRepresentative() {
        String nam = join("Nam", Set.of(ADMINISTER));
        String lan = join("Lan", Set.of(TRADE));

        trade.execute(nam, UUID.randomUUID(), lan, false);
        assertThat(authority.execute(lan, organizationId, TRADE).reason()).isEqualTo("PERMISSION_MISSING");
        trade.execute(nam, UUID.randomUUID(), lan, true);
        assertThat(authority.execute(lan, organizationId, TRADE).allowed()).isTrue();

        assertThatThrownBy(() -> trade.execute(nam, UUID.randomUUID(), representative, false))
                .isInstanceOf(OrganizationPermissionDeniedException.class);
        assertThatThrownBy(() -> trade.execute(lan, UUID.randomUUID(), lan, true))
                .isInstanceOf(OrganizationPermissionDeniedException.class);
        assertThatThrownBy(() -> trade.execute(nam, UUID.randomUUID(), trader("Ngoai", Role.BUYER), true))
                .isInstanceOf(OrganizationNotFoundException.class);
    }

    @Test
    void aLetter_grantsSignOnlyAfterTwoOperators_andTheCheckReturnsItsBasis() throws Exception {
        String nam = join("Nam", Set.of(TRADE));
        OrganizationAuthorizationResponse letter = letter(representative, nam, Set.of(SIGN), 6);
        assertThat(letter.status()).isEqualTo("IN_REVIEW");
        assertThatThrownBy(() -> letter(representative, nam, Set.of(SIGN), 6))
                .isInstanceOf(OrganizationMembershipConflictException.class);
        String reviewId = reviewOf(letter);
        OrganizationReviewResponse review = getReview.execute(operatorA, "OPERATOR", reviewId);
        assertThat(review.kind()).isEqualTo("AUTHORIZATION");
        assertThat(review.documentIds()).hasSize(1);
        assertThat(review.submission().memberUserId()).isEqualTo(nam);
        assertThat(review.submission().requestedPermissions()).containsExactly("SIGN");
        assertThat(review.submission().authorizationExpiresOn()).isEqualTo(LocalDate.now(VN).plusMonths(6));

        proposeApprove(operatorA, reviewId);
        assertThat(authority.execute(nam, organizationId, SIGN).allowed()).isFalse();
        assertThatThrownBy(() -> approveAs(operatorA, reviewId))
                .isInstanceOf(OrganizationReviewConflictException.class);
        approveAs(operatorB, reviewId);

        OrganizationAuthorityDecision decision = authority.execute(nam, organizationId, SIGN);
        assertThat(decision.allowed()).isTrue();
        assertThat(decision.basis().kind()).isEqualTo("AUTHORIZATION_LETTER");
        assertThat(decision.basis().authorizationId()).isEqualTo(letter.authorizationId());
        assertThat(decision.basis().letterNumber()).isEqualTo("12/UQ");
        assertThat(decision.basis().authorizationExpiresAt()).isEqualTo(letter.expiresAt());
        assertThat(authority.execute(representative, organizationId, SIGN).basis().kind())
                .isEqualTo("LEGAL_REPRESENTATIVE");
        assertThat(authority.execute(nam, organizationId, TRADE).basis()).isNull();
        JsonNode notice = notices("AUTHORITY_GRANTED").get(0);
        FrozenSchemas.assertNotificationCommand("organizationAuthorityNoticeRequested", notice);
        assertThat(notice.get("payload").get("permissions")).extracting(JsonNode::asText).containsExactly("SIGN");
        assertThat(notice.get("payload").get("revokeLinkToken").isNull()).isFalse();
        // evidence of a granted authorization is kept (design §10.7)
        String document = jdbc.queryForObject("SELECT document_id FROM organization_authorization", String.class);
        assertThatThrownBy(() -> deleteDocument.execute(representative, document))
                .isInstanceOf(KycDocumentConflictException.class);
    }

    @Test
    void aLetter_needsAnEndWithinTwelveMonths_theRightDocument_andAnActiveMemberAtApproval() {
        String nam = join("Nam", Set.of(TRADE));
        String lan = join("Lan", Set.of(TRADE));
        assertThatThrownBy(() -> letter(representative, nam, Set.of(SIGN), 13))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> letter(representative, nam, Set.of(TRADE), 6))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> submitLetter.execute(new SubmitOrganizationAuthorizationCommand(representative,
                UUID.randomUUID(), nam, Set.of(SIGN), KycDocumentFixtures.insertReadyBusinessLicense(jdbc,
                representative), null, LocalDate.now(VN).plusMonths(1)))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> letter(lan, nam, Set.of(SIGN), 6))
                .isInstanceOf(OrganizationPermissionDeniedException.class);
        assertThatThrownBy(() -> letter(representative, representative, Set.of(SIGN), 6))
                .isInstanceOf(OrganizationMembershipConflictException.class);

        String reviewId = reviewOf(letter(representative, nam, Set.of(SIGN), 6));
        proposeApprove(operatorA, reviewId);
        remove.execute(representative, UUID.randomUUID(), nam);
        assertThatThrownBy(() -> approveAs(operatorB, reviewId))
                .isInstanceOf(OrganizationReviewConflictException.class);

        String rejected = reviewOf(letter(lan, lan, Set.of(SIGN), 6));
        propose.execute(new ProposeOrganizationReviewCommand(operatorA, UUID.randomUUID(), rejected,
                new ReviewProposal(ReviewOutcome.REJECT, checks(), null, "Giấy ủy quyền không có chữ ký")));
        assertThat(letters.execute(lan)).extracting(OrganizationAuthorizationResponse::status)
                .containsExactlyInAnyOrder("REJECTED", "IN_REVIEW");
    }

    @Test
    void revocation_isEffectiveAtOnce_andTakesOnlyWhatWasNamed() {
        String nam = withLetter("Nam", Set.of(SIGN, ADMINISTER), 6);
        revoke.execute(representative, UUID.randomUUID(), nam, Set.of(SIGN), "Đổi phân công");

        assertThat(authority.execute(nam, organizationId, SIGN).reason()).isEqualTo("PERMISSION_MISSING");
        assertThat(authority.execute(nam, organizationId, ADMINISTER).allowed()).isTrue();
        assertThat(letters.execute(nam)).singleElement().satisfies(l -> {
            assertThat(l.status()).isEqualTo("ACTIVE");
            assertThat(l.permissions()).containsExactly("ADMINISTER");
        });
        assertThatThrownBy(() -> revoke.execute(representative, UUID.randomUUID(), nam, Set.of(SIGN), null))
                .isInstanceOf(OrganizationMembershipConflictException.class);
        assertThatThrownBy(() -> revoke.execute(nam, UUID.randomUUID(), representative, Set.of(SIGN), null))
                .isInstanceOf(OrganizationMembershipConflictException.class);

        revoke.execute(representative, UUID.randomUUID(), nam, Set.of(ADMINISTER), null);
        assertThat(letters.execute(nam)).singleElement().satisfies(l -> {
            assertThat(l.status()).isEqualTo("REVOKED");
            assertThat(l.revokedBy()).isEqualTo("LEGAL_REPRESENTATIVE");
        });
        assertThat(authority.execute(nam, organizationId, TRADE).allowed()).isTrue();
    }

    @Test
    void removal_endsEverythingAtOnce_exceptForTheRepresentative_andTheCaller() throws Exception {
        String nam = withLetter("Nam", Set.of(SIGN, ADMINISTER), 6);
        String lan = join("Lan", Set.of(TRADE));
        assertThatThrownBy(() -> remove.execute(nam, UUID.randomUUID(), representative))
                .isInstanceOf(OrganizationMembershipConflictException.class);
        assertThatThrownBy(() -> remove.execute(nam, UUID.randomUUID(), nam))
                .isInstanceOf(OrganizationMembershipConflictException.class);
        suspend(lan);
        assertThat(authority.execute(lan, organizationId, TRADE).reason()).isEqualTo("MEMBER_SUSPENDED");
        assertThatThrownBy(() -> remove.execute(nam, UUID.randomUUID(), lan))
                .isInstanceOf(OrganizationMembershipConflictException.class);

        remove.execute(representative, UUID.randomUUID(), nam);

        assertThat(authority.execute(nam, organizationId, TRADE).reason()).isEqualTo("NOT_A_MEMBER");
        assertThatThrownBy(() -> members.execute(nam)).isInstanceOf(OrganizationNotFoundException.class);
        assertThat(letters.execute(representative)).extracting(OrganizationAuthorizationResponse::status)
                .containsExactly("REVOKED");
        JsonNode notice = notices("MEMBER_REMOVED").get(0);
        FrozenSchemas.assertNotificationCommand("organizationAuthorityNoticeRequested", notice);
        assertThat(notice.get("payload").get("recipientContact").asText()).isEqualTo(nam + "@example.com");
        // free to join again
        answer.accept(nam, UUID.randomUUID(), inviteFor(nam));
        assertThat(authority.execute(nam, organizationId, SIGN).reason()).isEqualTo("PERMISSION_MISSING");
    }

    @Test
    void aSuspendedMember_isRemovedOnlyByTheRepresentative() {
        String nam = join("Nam", Set.of(ADMINISTER));
        String lan = withLetter("Lan", Set.of(SIGN, ADMINISTER), 6);
        suspend(lan);
        assertThatThrownBy(() -> remove.execute(nam, UUID.randomUUID(), lan))
                .isInstanceOf(OrganizationMembershipConflictException.class);

        remove.execute(representative, UUID.randomUUID(), lan);

        assertThat(authority.execute(lan, organizationId, TRADE).reason()).isEqualTo("NOT_A_MEMBER");
        assertThat(letters.execute(representative)).extracting(OrganizationAuthorizationResponse::status)
                .containsExactly("REVOKED");
    }

    @Test
    void anEndedLetter_stopsSignWithoutTheJob_andTheJobRemindsOncePerStageThenCloses() throws Exception {
        String nam = withLetter("Nam", Set.of(SIGN), 6);
        assertThat(ends.execute()).isZero();

        moveEnd(nam, Instant.now().plus(Duration.ofDays(6)));
        assertThat(ends.execute()).isEqualTo(1);
        assertThat(ends.execute()).isZero();
        assertThat(notices("AUTHORIZATION_EXPIRING_7_DAYS")).hasSize(2).allSatisfy(n ->
                FrozenSchemas.assertNotificationCommand("organizationAuthorityNoticeRequested", n));
        moveEnd(nam, Instant.now().plus(Duration.ofDays(1)));
        assertThat(ends.execute()).isEqualTo(1);
        assertThat(notices("AUTHORIZATION_EXPIRING_2_DAYS")).extracting(n -> n.get("payload").get("recipientKind")
                .asText()).containsExactlyInAnyOrder("MEMBER", "LEGAL_REPRESENTATIVE");

        moveEnd(nam, Instant.now().minusSeconds(5));
        assertThat(authority.execute(nam, organizationId, SIGN).reason()).isEqualTo("AUTHORIZATION_EXPIRED");
        assertThat(authority.execute(nam, organizationId, TRADE).allowed()).isTrue();
        assertThat(letters.execute(nam)).extracting(OrganizationAuthorizationResponse::status)
                .containsExactly("EXPIRED");
        assertThat(ends.execute()).isEqualTo(1);
        assertThat(ends.execute()).isZero();
        assertThat(notices("AUTHORIZATION_EXPIRED")).hasSize(2);
        // the representative still signs
        assertThat(notices("NO_SIGNER_LEFT")).isEmpty();
    }

    @Test
    void aLongerLetter_makesTheEndOfTheShorterOneSilent() throws Exception {
        String nam = withLetter("Nam", Set.of(SIGN), 1);
        String longer = reviewOf(letter(representative, nam, Set.of(SIGN), 8));
        proposeApprove(operatorA, longer);
        approveAs(operatorB, longer);
        Instant end = authority.execute(nam, organizationId, SIGN).basis().authorizationExpiresAt();
        assertThat(end).isAfter(Instant.now().plus(Duration.ofDays(200)));

        jdbc.update("UPDATE organization_authorization SET expires_at = ? WHERE review_id <> ?",
                utc(Instant.now().minusSeconds(5)), longer);
        assertThat(ends.execute()).isEqualTo(1);
        assertThat(notices("AUTHORIZATION_EXPIRED")).isEmpty();
        assertThat(authority.execute(nam, organizationId, SIGN).allowed()).isTrue();
    }

    @Test
    void theLastSignerLosingSign_tellsTheAdministrators() throws Exception {
        String nam = trader("Nam", Role.BUYER);
        applyAs(nam, "0399999999", Set.of(SIGN, ADMINISTER));
        String other = myOrganization.execute(nam).organizationId();
        String lan = trader("Lan", Role.BUYER);
        answer.accept(lan, UUID.randomUUID(), inviteFrom(nam, lan));

        // Nam is the only administrator: the organization cannot be left without one
        assertThatThrownBy(() -> revoke.execute(nam, UUID.randomUUID(), nam, Set.of(ADMINISTER), null))
                .isInstanceOf(OrganizationMembershipConflictException.class);
        assertThat(authority.execute(nam, other, ADMINISTER).allowed()).isTrue();
        revoke.execute(nam, UUID.randomUUID(), nam, Set.of(SIGN), null);

        JsonNode notice = notices("NO_SIGNER_LEFT").get(0);
        FrozenSchemas.assertNotificationCommand("organizationAuthorityNoticeRequested", notice);
        assertThat(notice.get("payload").get("recipientContact").asText()).isEqualTo(nam + "@example.com");
        assertThat(authority.execute(nam, organizationId, TRADE).reason()).isEqualTo("NOT_A_MEMBER");
    }

    @Test
    void aLockOfTheOrganization_refusesEveryMember_andOlderRevisionsAreIgnored() {
        String lan = join("Lan", Set.of(TRADE));
        Instant until = Instant.now().plus(Duration.ofDays(30)).truncatedTo(ChronoUnit.MICROS);
        lock(LockAction.LOCKED, until, 2);
        assertThat(authority.execute(lan, organizationId, TRADE).reason()).isEqualTo("ORGANIZATION_LOCKED");
        assertThat(myOrganization.execute(lan).lockedUntil()).isEqualTo(until);

        lock(LockAction.UNLOCKED, null, 1);
        assertThat(authority.execute(lan, organizationId, TRADE).allowed()).isFalse();
        lock(LockAction.UNLOCKED, null, 3);
        assertThat(authority.execute(lan, organizationId, TRADE).allowed()).isTrue();

        jdbc.update("UPDATE organization SET status = 'SUSPENDED'");
        assertThat(authority.execute(lan, organizationId, TRADE).reason()).isEqualTo("ORGANIZATION_NOT_VERIFIED");
    }

    @Test
    void twoAdministratorsRemovingEachOther_leaveOneOfThem() throws Exception {
        String nam = join("Nam", Set.of(ADMINISTER));
        String lan = join("Lan", Set.of(ADMINISTER));
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            List<Future<?>> both = new ArrayList<>();
            both.add(pool.submit(() -> removeAfter(start, nam, lan)));
            both.add(pool.submit(() -> removeAfter(start, lan, nam)));
            start.countDown();
            int refused = 0;
            for (Future<?> one : both) {
                try {
                    one.get();
                } catch (ExecutionException e) {
                    assertThat(e.getCause()).isInstanceOf(OrganizationNotFoundException.class);
                    refused++;
                }
            }
            assertThat(refused).isEqualTo(1);
        } finally {
            pool.shutdownNow();
        }
        assertThat(members.execute(representative)).hasSize(2);
    }

    @Test
    void aLockOfTheOrganization_isAppliedWhenTheUserIsStaleOrUnknown() {
        String lan = join("Lan", Set.of(TRADE));
        Instant until = Instant.now().plus(Duration.ofDays(30)).truncatedTo(ChronoUnit.MICROS);
        String event = UUID.randomUUID().toString();
        applyLock.execute(new ApplyLockChangeCommand(event, event, representative, LockAction.UNLOCKED, null,
                "SIDE_SELLING", 9));
        lock(LockAction.LOCKED, until, 2);
        assertThat(authority.execute(lan, organizationId, TRADE).reason()).isEqualTo("ORGANIZATION_LOCKED");
        lock(LockAction.UNLOCKED, null, 3);

        applyLock.execute(new ApplyLockChangeCommand(event, event, UUID.randomUUID().toString(), LockAction.LOCKED,
                until, "SIDE_SELLING", 4, organizationId));
        assertThat(authority.execute(lan, organizationId, TRADE).reason()).isEqualTo("ORGANIZATION_LOCKED");
    }

    private void assertAcceptRefused(String userId, String invitationId) {
        assertThatThrownBy(() -> answer.accept(userId, UUID.randomUUID(), invitationId))
                .isInstanceOfSatisfying(OrganizationMembershipConflictException.class, e ->
                        assertThat(e.getReason()).isEqualTo(OrganizationMembershipConflictException.INVITATION));
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM organization_membership WHERE user_id = ?",
                Integer.class, userId)).isZero();
        assertThat(invitations.received(userId)).extracting(OrganizationInvitationResponse::status)
                .containsExactly("PENDING");
    }

    private void suspend(String userId) {
        jdbc.update("UPDATE organization_membership SET status = 'SUSPENDED', suspended_at = ?,"
                + " suspension_reason = 'test' WHERE user_id = ?", utc(SEEDED), userId);
    }

    private String inviteWithAdminister(String userId) {
        return invite.execute(representative, UUID.randomUUID(), userId + "@example.com", Set.of(ADMINISTER))
                .invitationId();
    }

    private Void removeAfter(CountDownLatch start, String actor, String target) throws InterruptedException {
        start.await();
        remove.execute(actor, UUID.randomUUID(), target);
        return null;
    }

    private void lock(LockAction action, Instant until, long revision) {
        String event = UUID.randomUUID().toString();
        applyLock.execute(new ApplyLockChangeCommand(event, event, representative, action, until, "SIDE_SELLING",
                revision, organizationId));
    }

    // DATETIME columns hold UTC; a java.sql.Timestamp would be written in the machine's zone.
    private static LocalDateTime utc(Instant at) {
        return LocalDateTime.ofInstant(at, ZoneOffset.UTC);
    }

    private void moveEnd(String member, Instant end) {
        LocalDateTime at = utc(end.truncatedTo(ChronoUnit.MILLIS));
        jdbc.update("UPDATE organization_authorization SET expires_at = ? WHERE member_user_id = ?", at, member);
        jdbc.update("UPDATE organization_membership SET authorization_expires_at = ? WHERE user_id = ?", at, member);
    }

    private String join(String name, Set<OrganizationPermission> permissions) {
        String id = trader(name, Role.BUYER);
        answer.accept(id, UUID.randomUUID(), invite.execute(representative, UUID.randomUUID(), id + "@example.com",
                permissions).invitationId());
        return id;
    }

    private String withLetter(String name, Set<OrganizationPermission> permissions, int months) {
        String member = join(name, Set.of(TRADE));
        String reviewId = reviewOf(letter(representative, member, permissions, months));
        proposeApprove(operatorA, reviewId);
        approveAs(operatorB, reviewId);
        return member;
    }

    private String inviteFor(String userId) {
        return inviteFrom(representative, userId);
    }

    private String inviteFrom(String actor, String userId) {
        return invite.execute(actor, UUID.randomUUID(), userId + "@example.com", Set.of(TRADE)).invitationId();
    }

    private OrganizationAuthorizationResponse letter(String actor, String member,
                                                     Set<OrganizationPermission> permissions, int months) {
        return submitLetter.execute(new SubmitOrganizationAuthorizationCommand(actor, UUID.randomUUID(), member,
                permissions, KycDocumentFixtures.insertReadyAuthorizationLetter(jdbc, actor), "12/UQ",
                LocalDate.now(VN).plusMonths(months)));
    }

    private String reviewOf(OrganizationAuthorizationResponse letter) {
        return jdbc.queryForObject("SELECT review_id FROM organization_authorization WHERE authorization_id = ?",
                String.class, letter.authorizationId());
    }

    private void proposeApprove(String operator, String reviewId) {
        propose.execute(new ProposeOrganizationReviewCommand(operator, UUID.randomUUID(), reviewId,
                new ReviewProposal(ReviewOutcome.APPROVE, checks(), null, null)));
    }

    private void approveAs(String operator, String reviewId) {
        approve.execute(new ApproveOrganizationReviewCommand(operator, UUID.randomUUID(), reviewId, true, null, null));
    }

    private static List<ReviewCheck> checks() {
        return List.of(new ReviewCheck(ReviewCheckSubject.LEGAL_REPRESENTATIVE, "ĐKKD bản gốc",
                ReviewCheckResult.MATCH, Instant.parse("2026-12-20T02:00:00Z")));
    }

    // letterPermissions null: the applicant is the legal representative
    private void applyAs(String userId, String taxCode, Set<OrganizationPermission> letterPermissions) {
        boolean authorized = letterPermissions != null;
        List<String> documents = new ArrayList<>(List.of(KycDocumentFixtures.insertReadyBusinessLicense(jdbc, userId)));
        if (authorized) {
            documents.add(KycDocumentFixtures.insertReadyAuthorizationLetter(jdbc, userId));
        }
        String applicationId = apply.execute(new SubmitOrganizationApplicationCommand(userId, UUID.randomUUID(),
                taxCode, OrganizationType.ENTERPRISE, TradingRole.BUYER, authorized
                ? ApplicantCapacity.AUTHORIZED_PERSON : ApplicantCapacity.LEGAL_REPRESENTATIVE, documents, true,
                authorized ? "Nguyễn Văn Hùng" : null, authorized ? "giamdoc@example.test" : null, letterPermissions,
                authorized ? LocalDate.now(VN).plusMonths(6) : null, "VCB", "0011234567", true)).applicationId();
        String reviewId = jdbc.queryForObject("SELECT review_id FROM organization_review WHERE application_id = ?",
                String.class, applicationId);
        proposeApprove(operatorA, reviewId);
        approveAs(operatorB, reviewId);
    }

    private List<JsonNode> notices(String type) throws Exception {
        return commands("notification.organization_authority_notice_requested").stream()
                .filter(c -> c.get("payload").get("noticeType").asText().equals(type)).toList();
    }

    private List<JsonNode> commands(String type) throws Exception {
        List<JsonNode> found = new ArrayList<>();
        for (String envelope : jdbc.queryForList("SELECT envelope FROM event_outbox WHERE event_type = ?",
                String.class, type)) {
            found.add(JSON.readTree(envelope));
        }
        return found;
    }

    private String trader(String name, Role role) {
        String id = UUID.randomUUID().toString();
        UserProfile profile = UserProfile.create(new UserId(id), name, role,
                new ContactInfo(id + "@example.com", null, null));
        profile.markEmailVerified(id + "@example.com", SEEDED);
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
