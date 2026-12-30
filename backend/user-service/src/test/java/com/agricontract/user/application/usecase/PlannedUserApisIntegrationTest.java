package com.agricontract.user.application.usecase;

import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.agricontract.user.infrastructure.web.dto.KycQueuePageResponse;
import com.agricontract.user.domain.model.vo.VerificationStatus;
import com.agricontract.user.domain.model.vo.BusinessType;
import com.agricontract.user.domain.model.vo.ProfileDetails;
import com.agricontract.user.application.exception.IdempotencyKeyReusedException;
import com.agricontract.user.application.dto.KycReadRow;
import com.agricontract.user.application.dto.RoleChangeRow;
import com.agricontract.user.application.dto.PageResult;
import com.agricontract.user.application.dto.ListUsersByVerificationStatusCommand;
import com.agricontract.user.application.dto.KycQueueItemResponse;
import com.agricontract.user.application.dto.KycQueueResult;
import com.agricontract.user.application.dto.GetKycProfileCommand;
import com.agricontract.user.application.dto.AdminUserResponse;
import com.agricontract.user.application.dto.VerifyUserCommand;
import com.agricontract.user.application.dto.RejectUserCommand;
import com.agricontract.user.application.dto.MyEligibilityResponse;
import com.agricontract.user.application.dto.PublicUserResponse;
import com.agricontract.user.application.dto.UserProfileResponse;
import com.agricontract.user.application.dto.UpdateMyProfileCommand;
import com.agricontract.user.application.dto.PartyDetailsResponse;
import com.agricontract.user.application.dto.ApproveOrganizationReviewCommand;
import com.agricontract.user.application.dto.OrganizationAuthorizationResponse;
import com.agricontract.user.application.dto.OrganizationMemberResponse;
import com.agricontract.user.application.dto.ProposeOrganizationReviewCommand;
import com.agricontract.user.application.dto.SubmitOrganizationApplicationCommand;
import com.agricontract.user.application.dto.SubmitOrganizationAuthorizationCommand;
import com.agricontract.user.application.port.BankAccountNames;
import com.agricontract.user.application.port.IdentityAccounts;
import com.agricontract.user.application.port.KycFileStore;
import com.agricontract.user.application.port.LockedStaffDenylist;
import com.agricontract.user.domain.exception.OrganizationMembershipConflictException;
import com.agricontract.user.domain.exception.OrganizationNotFoundException;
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
import static org.assertj.core.api.Assertions.tuple;

/**
 * #911 on real MySQL: party details, leaving an organization, the audit reads, eligibility, profile edits and the
 * extended KYC profile, each answer checked against its schema in golden-flow-api.yaml.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE,
        properties = {"user.unverified-account.purge.enabled=false", "user.organization-authorization-end.enabled=false"})
@Testcontainers(disabledWithoutDocker = true)
class PlannedUserApisIntegrationTest {

    private static final String ADMIN = "0e66c774-e2dd-42fb-9d4c-d8e4a2d20250";
    private static final Instant SEEDED = Instant.parse("2026-12-01T00:00:00Z");
    private static final ZoneId VN = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final ObjectMapper JSON = JsonMapper.builder().findAndAddModules()
            .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS).build();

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
    @Autowired private GetMyOrganizationUseCase myOrganization;
    @Autowired private InviteOrganizationMemberUseCase invite;
    @Autowired private AnswerOrganizationInvitationUseCase answer;
    @Autowired private SubmitOrganizationAuthorizationUseCase submitLetter;
    @Autowired private ListMyOrganizationAuthorizationsUseCase letters;
    @Autowired private ListMyOrganizationMembersUseCase members;
    @Autowired private CheckOrganizationAuthorityUseCase authority;
    @Autowired private LeaveMyOrganizationUseCase leave;
    @Autowired private GetOrganizationPartyDetailsUseCase partyDetails;
    @Autowired private GetUserProfileUseCase myProfile;
    @Autowired private GetUserInfoUseCase publicProfile;
    @Autowired private UpdateMyProfileUseCase updateProfile;
    @Autowired private GetMyEligibilityUseCase eligibility;
    @Autowired private GetKycProfileUseCase kycProfile;
    @Autowired private VerifyUserUseCase verify;
    @Autowired private RejectUserUseCase reject;
    @Autowired private ResubmitKycUseCase resubmit;
    @Autowired private ListUsersByVerificationStatusUseCase queue;
    @Autowired private ListRoleChangesUseCase roleChanges;
    @Autowired private ListKycReadsUseCase kycReads;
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
                "kyc_resubmission", "kyc_decision", "role_change_audit", "event_outbox", "user_profiles")) {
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

    // --- party details ---

    @Test
    void partyDetails_carryTheAddressAsApproved_notLaterEditsOfTheProfile() throws Exception {
        updateProfile.execute(edit(representative, null, "Dia chi moi", null, null));

        PartyDetailsResponse party = partyDetails.execute(organizationId);

        FrozenSchemas.assertApi("PartySnapshot", JSON.valueToTree(party));
        assertThat(party.legalName()).isEqualTo("Hung");
        assertThat(party.address()).isEqualTo("Quan 7, TP. HCM");
    }

    @Test
    void partyDetails_ofAnUnknownOrganization_orOneWithoutAnAddress_are404() {
        assertThatThrownBy(() -> partyDetails.execute(UUID.randomUUID().toString()))
                .isInstanceOfSatisfying(OrganizationNotFoundException.class,
                        e -> assertThat(e.getCode()).isEqualTo("ORGANIZATION_NOT_FOUND"));
        jdbc.update("UPDATE organization SET address = NULL");
        assertThatThrownBy(() -> partyDetails.execute(organizationId))
                .isInstanceOfSatisfying(OrganizationNotFoundException.class,
                        e -> assertThat(e.getCode()).isEqualTo("ORGANIZATION_ADDRESS_NOT_FOUND"));
    }

    // --- leave ---

    @Test
    void aMemberLeaves_everyRightEndsAtOnce_theAccountStays_andARepeatIsHarmless() {
        String nam = withLetter("Nam", Set.of(SIGN), 6);
        UUID key = UUID.randomUUID();

        leave.execute(nam, key);
        leave.execute(nam, key);

        assertThat(authority.execute(nam, organizationId, SIGN).reason()).isEqualTo("NOT_A_MEMBER");
        assertThat(letters.execute(representative)).singleElement().satisfies(letter -> {
            assertThat(letter.status()).isEqualTo("REVOKED");
            assertThat(letter.revokedAt()).isNotNull();
            assertThat(letter.revokedBy()).isNull();
        });
        assertThat(myProfile.execute(nam).organizationId()).isNull();
        assertThat(myProfile.execute(nam).organizationPermissions()).isEmpty();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM organization_audit_event WHERE action = 'MEMBER_LEFT'",
                Integer.class)).isEqualTo(1);
        assertRefused(nam);
    }

    @Test
    void theRepresentative_theLastAdministrator_andASuspendedMember_cannotLeave() {
        assertRefused(representative);
        String nam = join("Nam", Set.of(TRADE, ADMINISTER));
        String lan = join("Lan", Set.of(TRADE, ADMINISTER));
        // the representative has no account any more, so only Nam and Lan administer
        jdbc.update("DELETE FROM organization_membership WHERE user_id = ?", representative);

        leave.execute(lan, UUID.randomUUID());
        assertRefused(nam);

        String binh = trader("Binh", Role.BUYER);
        answer.accept(binh, UUID.randomUUID(), invite.execute(nam, UUID.randomUUID(), binh + "@example.com",
                Set.of(TRADE)).invitationId());
        jdbc.update("UPDATE organization_membership SET status = 'SUSPENDED', suspended_at = ?,"
                + " suspension_reason = 'test' WHERE user_id = ?", utc(SEEDED), binh);
        assertRefused(binh);
    }

    @Test
    void twoLastAdministrators_leavingAtOnce_neverLeaveTheOrganizationWithoutOne() throws Exception {
        String nam = join("Nam", Set.of(ADMINISTER));
        String lan = join("Lan", Set.of(ADMINISTER));
        jdbc.update("DELETE FROM organization_membership WHERE user_id = ?", representative);
        CountDownLatch start = new CountDownLatch(1);
        int left = 0;
        try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
            List<Future<?>> both = new ArrayList<>();
            for (String member : List.of(nam, lan)) {
                both.add(pool.submit(() -> {
                    start.await();
                    leave.execute(member, UUID.randomUUID());
                    return null;
                }));
            }
            start.countDown();
            for (Future<?> one : both) {
                try {
                    one.get();
                    left++;
                } catch (ExecutionException e) {
                    assertThat(e.getCause()).isInstanceOf(OrganizationMembershipConflictException.class);
                }
            }
        }
        assertThat(left).isEqualTo(1);
    }

    // --- profile ---

    @Test
    void aProfileEdit_changesOnlyWhatWasSent_keepsKyc_andRunsOncePerKey() throws Exception {
        verified(representative);
        UpdateMyProfileCommand first = edit(representative, "0909 111 222", null, "Dak Lak", " Ca phe Robusta ");

        UserProfileResponse updated = updateProfile.execute(first);

        FrozenSchemas.assertApi("MyProfile", JSON.valueToTree(updated));
        assertThat(updated.phone()).isEqualTo("0909 111 222");
        assertThat(updated.address().trim()).isEqualTo("Quan 7, TP. HCM");
        assertThat(updated.about()).isEqualTo("Ca phe Robusta");
        assertThat(updated.verificationStatus()).isEqualTo(VerificationStatus.VERIFIED);
        assertThat(updated.emailVerified()).isTrue();
        assertThat(updated.organizationId()).isEqualTo(organizationId);
        assertThat(updated.organizationPermissions()).containsExactly("TRADE", "SIGN", "ADMINISTER");

        updateProfile.execute(edit(representative, null, null, "", null));
        assertThat(updateProfile.execute(first).province()).isNull();
        assertThatThrownBy(() -> updateProfile.execute(new UpdateMyProfileCommand(representative,
                first.idempotencyKey(), "0909", null, null, null))).isInstanceOf(IdempotencyKeyReusedException.class);

        PublicUserResponse seen = publicProfile.execute(representative);
        JsonNode json = JSON.valueToTree(seen);
        FrozenSchemas.assertApi("PublicUserResponse", json);
        assertThat(seen.about()).isEqualTo("Ca phe Robusta");
        assertThat(seen.memberSince()).isNotNull();
        assertThat(json.has("taxCode") || json.has("phone")).isFalse();
    }

    @Test
    void thePersonsName_isShownToTheOrganization() {
        String id = UUID.randomUUID().toString();
        UserProfile profile = UserProfile.create(new UserId(id), "Cty Con", Role.BUYER,
                        new ContactInfo(id + "@example.com", null, null))
                .withDetails(ProfileDetails.declared("Tran Thi Lan", "0312345678", BusinessType.COMPANY));
        profile.markEmailVerified(id + "@example.com", SEEDED);
        profiles.save(profile);
        answer.accept(id, UUID.randomUUID(), invite.execute(representative, UUID.randomUUID(), id + "@example.com",
                Set.of(TRADE)).invitationId());

        assertThat(members.execute(representative)).extracting(OrganizationMemberResponse::displayName)
                .containsExactly("Hung", "Tran Thi Lan");
        assertThat(myProfile.execute(id).businessType()).isEqualTo(BusinessType.COMPANY);
    }

    // --- eligibility ---

    @Test
    void eligibility_followsKyc_theLock_andTheAuthorization() throws Exception {
        String seller = trader("Ban", Role.SELLER);
        assertBlocked(seller, "KYC_DOCUMENTS_MISSING");
        KycDocumentFixtures.insertReadyBusinessLicense(jdbc, seller);
        assertBlocked(seller, "KYC_PENDING");
        reject.execute(new RejectUserCommand(seller, operatorA, "Anh mo"));
        assertBlocked(seller, "KYC_REJECTED");
        assertThat(myProfile.execute(seller).rejectionReason()).isEqualTo("Anh mo");
        resubmit.execute(seller, UUID.randomUUID().toString());
        verify.execute(new VerifyUserCommand(seller, operatorA, null));

        MyEligibilityResponse free = eligibility.execute(seller);
        FrozenSchemas.assertApi("MyEligibility", JSON.valueToTree(free));
        assertThat(free).isEqualTo(new MyEligibilityResponse(true, false, true, List.of()));

        Instant until = Instant.now().plusSeconds(3600).truncatedTo(ChronoUnit.SECONDS);
        jdbc.update("UPDATE user_profiles SET locked_until = ? WHERE user_id = ?", utc(until), seller);
        assertBlocked(seller, "REPUTATION_LOCKED");
        assertThat(eligibility.execute(seller).blockers().get(0).until()).isEqualTo(until);
        jdbc.update("UPDATE user_profiles SET locked_until = NULL, authorization_expires_at = ? WHERE user_id = ?",
                utc(SEEDED), seller);
        assertBlocked(seller, "AUTHORIZATION_EXPIRED");
        jdbc.update("UPDATE user_profiles SET verified_email = NULL, authorization_expires_at = NULL"
                + " WHERE user_id = ?", seller);
        assertBlocked(seller, "EMAIL_NOT_VERIFIED");
    }

    @Test
    void eligibilityOfAMember_alsoNeedsTheirPermissions() {
        String nam = withLetter("Nam", Set.of(SIGN), 6);
        String lan = join("Lan", Set.of(ADMINISTER));
        verified(nam);
        verified(lan);
        assertThat(eligibility.execute(nam)).isEqualTo(new MyEligibilityResponse(false, true, true, List.of()));
        assertThat(eligibility.execute(lan)).isEqualTo(new MyEligibilityResponse(false, false, false, List.of()));

        // an ended letter stops signing, not making offers
        jdbc.update("UPDATE organization_membership SET authorization_expires_at = ? WHERE user_id = ?", utc(SEEDED),
                nam);
        MyEligibilityResponse ended = eligibility.execute(nam);
        assertThat(ended.canOffer()).isTrue();
        assertThat(ended.canSign()).isFalse();
        assertThat(ended.blockers()).extracting(MyEligibilityResponse.Blocker::code)
                .containsExactly(MyEligibilityResponse.Code.AUTHORIZATION_EXPIRED);

        // the organization's own lock stops every member
        jdbc.update("UPDATE organization SET locked_until = ?", utc(Instant.now().plusSeconds(3600)));
        assertThat(eligibility.execute(nam).canOffer()).isFalse();
    }

    // --- OPERATOR and ADMIN reads ---

    @Test
    void theKycProfile_showsEveryDecision_andProfilesSharingThePhoneOrTaxCode() throws Exception {
        String first = declared("HTX Mot", "0901 234 567", "0100000001");
        String samePhone = declared("HTX Hai", "+84 901.234.567", "0100000002");
        String sameTaxCode = declared("HTX Ba", null, "0100000001");
        declared("HTX Bon", "0901 234 568", "0100000003");
        KycDocumentFixtures.insertReadyBusinessLicense(jdbc, first);
        reject.execute(new RejectUserCommand(first, operatorA, "Anh mo"));
        resubmit.execute(first, UUID.randomUUID().toString());
        verify.execute(new VerifyUserCommand(first, operatorB, null));

        AdminUserResponse opened = kycProfile.execute(new GetKycProfileCommand(first, operatorA, "OPERATOR"));

        FrozenSchemas.assertApi("KycProfile", JSON.valueToTree(opened));
        assertThat(opened.decisionHistory()).extracting(AdminUserResponse.Decision::decision)
                .containsExactly(VerificationStatus.VERIFIED, VerificationStatus.REJECTED);
        assertThat(opened.decisionHistory().get(1).reason()).isEqualTo("Anh mo");
        assertThat(opened.duplicateOf()).extracting(AdminUserResponse.Duplicate::userId, d -> d.match().name())
                .containsExactlyInAnyOrder(tuple(samePhone, "PHONE"), tuple(sameTaxCode, "TAX_CODE"));
        assertThat(opened.submittedAt()).isAfter(SEEDED);
    }

    @Test
    void aResubmittedProfile_goesBehindTheOnesWaiting() throws Exception {
        String early = declared("HTX Som", null, null);
        String late = declared("HTX Muon", null, null);
        KycDocumentFixtures.insertReadyBusinessLicense(jdbc, early);
        reject.execute(new RejectUserCommand(early, operatorA, "Anh mo"));
        resubmit.execute(early, UUID.randomUUID().toString());

        KycQueueResult result = queue.execute(new ListUsersByVerificationStatusCommand(null, "htx", Role.SELLER,
                false, 0, 20));

        FrozenSchemas.assertApi("KycQueuePage", JSON.valueToTree(KycQueuePageResponse.from(result)));
        assertThat(result.rows().content()).extracting(KycQueueItemResponse::userId).containsExactly(late, early);
        assertThat(result.rows().content()).extracting(KycQueueItemResponse::documentCount).containsExactly(0L, 1L);
    }

    @Test
    void theAuditReads_areNewestFirst_andFiltered() throws Exception {
        String target = trader("HTX", Role.SELLER);
        String gone = UUID.randomUUID().toString();
        roleChange(target, "BUYER", "OPERATOR", "APPLIED", SEEDED);
        roleChange(gone, "OPERATOR", "ARBITRATOR", "REJECTED_STAFF_SWITCH", SEEDED.plusSeconds(60));

        PageResult<RoleChangeRow> all = roleChanges.execute(null, 0, 20);
        assertThat(all.content()).extracting(RoleChangeRow::targetUserId).containsExactly(gone, target);
        assertThat(all.content()).extracting(RoleChangeRow::targetOrganizationName).containsExactly(null, "HTX");
        FrozenSchemas.assertApi("RoleChangeRow", JSON.valueToTree(all.content().get(0)));
        assertThat(roleChanges.execute(target, 0, 20).totalElements()).isEqualTo(1);
        assertThat(roleChanges.execute(null, 1, 1).content()).extracting(RoleChangeRow::targetUserId)
                .containsExactly(target);

        jdbc.update("DELETE FROM kyc_read_audit");
        kycProfile.execute(new GetKycProfileCommand(target, operatorA, "OPERATOR"));
        kycProfile.execute(new GetKycProfileCommand(representative, operatorB, "OPERATOR"));
        List<KycReadRow> reads = kycReads.execute(null, null, null, 0, 20).content();
        assertThat(reads).extracting(KycReadRow::resourceId).containsExactly(representative, target);
        FrozenSchemas.assertApi("KycReadRow", JSON.valueToTree(reads.get(0)));
        assertThat(kycReads.execute(operatorA, null, null, 0, 20).content()).extracting(KycReadRow::resourceId)
                .containsExactly(target);
        Instant second = reads.get(0).accessedAt();
        assertThat(kycReads.execute(null, second, null, 0, 20).totalElements()).isEqualTo(1);
        assertThat(kycReads.execute(null, null, second, 0, 20).content()).extracting(KycReadRow::resourceId)
                .containsExactly(target);
        assertThatThrownBy(() -> kycReads.execute(null, second, second, 0, 20))
                .isInstanceOf(IllegalArgumentException.class);
    }

    private void roleChange(String target, String from, String to, String outcome, Instant at) {
        jdbc.update("INSERT INTO role_change_audit (actor_id, target_user_id, old_role, new_role, changed_at, outcome)"
                + " VALUES (?, ?, ?, ?, ?, ?)", ADMIN, target, from, to, utc(at), outcome);
    }

    private void assertRefused(String userId) {
        assertThatThrownBy(() -> leave.execute(userId, UUID.randomUUID()))
                .isInstanceOf(OrganizationMembershipConflictException.class);
    }

    private void assertBlocked(String userId, String code) {
        MyEligibilityResponse answered = eligibility.execute(userId);
        assertThat(answered.canList() || answered.canOffer() || answered.canSign()).isFalse();
        assertThat(answered.blockers()).extracting(b -> b.code().name()).containsExactly(code);
    }

    private static UpdateMyProfileCommand edit(String userId, String phone, String address, String province,
                                               String about) {
        return new UpdateMyProfileCommand(userId, UUID.randomUUID(), phone, address, province, about);
    }

    private void verified(String userId) {
        jdbc.update("UPDATE user_profiles SET verification_status = 'VERIFIED' WHERE user_id = ?", userId);
    }

    private String declared(String name, String phone, String taxCode) {
        String id = UUID.randomUUID().toString();
        UserProfile profile = UserProfile.create(new UserId(id), name, Role.SELLER,
                        new ContactInfo(id + "@example.com", phone, null))
                .withDetails(ProfileDetails.declared(null, taxCode, null));
        profile.markEmailVerified(id + "@example.com", SEEDED);
        profiles.save(profile);
        return id;
    }

    private String trader(String name, Role role) {
        String id = UUID.randomUUID().toString();
        UserProfile profile = UserProfile.create(new UserId(id), name, role,
                new ContactInfo(id + "@example.com", null, " Quan 7, TP. HCM "));
        profile.markEmailVerified(id + "@example.com", SEEDED);
        profiles.save(profile);
        return id;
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

    private static LocalDateTime utc(Instant at) {
        return LocalDateTime.ofInstant(at, ZoneOffset.UTC);
    }

    private String staff() {
        String id = UUID.randomUUID().toString();
        profiles.save(UserProfile.createStaff(new UserId(id), "Nhan vien", Role.OPERATOR, id + "@example.test", ADMIN,
                SEEDED));
        return id;
    }
}
