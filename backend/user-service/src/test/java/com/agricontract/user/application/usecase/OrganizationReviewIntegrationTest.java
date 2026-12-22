package com.agricontract.user.application.usecase;

import com.agricontract.user.application.dto.AddApplicationDocumentsCommand;
import com.agricontract.user.application.dto.ApproveOrganizationReviewCommand;
import com.agricontract.user.application.dto.MyOrganizationResponse;
import com.agricontract.user.application.dto.OrganizationApplicationReceipt;
import com.agricontract.user.application.dto.OrganizationReviewResponse;
import com.agricontract.user.application.dto.ProposeOrganizationReviewCommand;
import com.agricontract.user.application.dto.StaffLockCommand;
import com.agricontract.user.application.dto.SubmitOrganizationApplicationCommand;
import com.agricontract.user.application.port.IdentityAccounts;
import com.agricontract.user.application.port.LockedStaffDenylist;
import com.agricontract.user.domain.exception.KycDocumentConflictException;
import com.agricontract.user.domain.exception.OrganizationApplicationConflictException;
import com.agricontract.user.domain.exception.OrganizationReviewConflictException;
import com.agricontract.user.domain.exception.StaffAccountLockedException;
import com.agricontract.user.domain.exception.TradingRoleMismatchException;
import com.agricontract.user.domain.model.ReviewCheck;
import com.agricontract.user.domain.model.ReviewProposal;
import com.agricontract.user.domain.model.UserProfile;
import com.agricontract.user.domain.model.vo.ApplicantCapacity;
import com.agricontract.user.domain.model.vo.ContactInfo;
import com.agricontract.user.domain.model.vo.OrganizationPermission;
import com.agricontract.user.domain.model.vo.OrganizationReviewStage;
import com.agricontract.user.domain.model.vo.OrganizationType;
import com.agricontract.user.domain.model.vo.ReviewCheckResult;
import com.agricontract.user.domain.model.vo.ReviewCheckSubject;
import com.agricontract.user.domain.model.vo.ReviewOutcome;
import com.agricontract.user.domain.model.vo.Role;
import com.agricontract.user.domain.model.vo.TradingRole;
import com.agricontract.user.domain.model.vo.UserId;
import com.agricontract.user.domain.repository.UserProfileRepository;
import com.agricontract.user.testsupport.KycDocumentFixtures;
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

import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * #836 on real MySQL (V16): the uniform 202 for new and existing tax codes, maker-checker by two OPERATORs, the
 * organization and its first member, a join, REQUEST_DOCUMENTS and the answer, and design §13.1: locking the maker
 * cancels the proposal waiting for a checker (PROPOSER_LOCKED), so the checker gets 409.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE,
        properties = "user.unverified-account.purge.enabled=false")
@Testcontainers(disabledWithoutDocker = true)
class OrganizationReviewIntegrationTest {

    private static final String ADMIN = "0e66c774-e2dd-42fb-9d4c-d8e4a2d20250";
    private static final String OTHER_ADMIN = "7a1f3c52-9b4e-4d0a-8e6f-2c5b7d9e1a34";
    private static final String TAX_CODE = "0312345678";
    private static final Instant SEEDED = Instant.parse("2026-12-01T00:00:00Z");

    @Container
    @ServiceConnection
    static MySQLContainer<?> mysql = new MySQLContainer<>("mysql:8.0");

    @MockBean private IdentityAccounts identityAccounts;
    @MockBean private LockedStaffDenylist denylist;

    @Autowired private SubmitOrganizationApplicationUseCase submit;
    @Autowired private ListMyOrganizationApplicationsUseCase listMine;
    @Autowired private AddOrganizationApplicationDocumentsUseCase addDocuments;
    @Autowired private ListOrganizationReviewsUseCase listReviews;
    @Autowired private GetOrganizationReviewUseCase getReview;
    @Autowired private ProposeOrganizationReviewDecisionUseCase propose;
    @Autowired private ApproveOrganizationReviewUseCase approve;
    @Autowired private GetMyOrganizationUseCase myOrganization;
    @Autowired private GetPublicOrganizationUseCase publicOrganization;
    @Autowired private LockStaffAccountUseCase lockStaff;
    @Autowired private UserProfileRepository profiles;
    @Autowired private JdbcTemplate jdbc;

    private String operatorA;
    private String operatorB;

    @BeforeEach
    void setUp() {
        for (String table : List.of("organization_audit_event", "organization_membership", "organization_review",
                "organization_application_document", "organization_application", "organization",
                "idempotency_record", "kyc_read_audit", "kyc_document", "event_outbox", "user_profiles")) {
            jdbc.update("DELETE FROM " + table);
        }
        profiles.save(UserProfile.createStaff(new UserId(ADMIN), "Quan tri", Role.ADMIN, "admin@example.test",
                ADMIN, SEEDED));
        profiles.save(UserProfile.createStaff(new UserId(OTHER_ADMIN), "Quan tri 2", Role.ADMIN,
                "admin2@example.test", ADMIN, SEEDED));
        operatorA = staff(Role.OPERATOR);
        operatorB = staff(Role.OPERATOR);
    }

    @Test
    void newTaxCode_twoOperatorsApprove_organizationIsVerified_andTheRepresentativeHoldsEveryPermission() {
        String seller = trader(Role.SELLER, "HTX Ca Phe Tay Nguyen");
        OrganizationApplicationReceipt receipt = submit.execute(asRepresentative(seller, TAX_CODE));
        assertThat(receipt.message()).isEqualTo(OrganizationApplicationReceipt.MESSAGE);
        String reviewId = reviewOf(receipt.applicationId());

        propose.execute(new ProposeOrganizationReviewCommand(operatorA, UUID.randomUUID(), reviewId,
                proposal(ReviewOutcome.APPROVE)));
        assertThat(listMine.execute(seller)).singleElement()
                .satisfies(a -> assertThat(a.status()).isEqualTo("SUBMITTED"));
        OrganizationReviewResponse decided = approve.execute(new ApproveOrganizationReviewCommand(operatorB,
                UUID.randomUUID(), reviewId, true, "Đã đối chiếu ĐKKD", null));

        assertThat(decided.stage()).isEqualTo("APPROVED");
        assertThat(decided.makerOperatorId()).isEqualTo(operatorA);
        assertThat(decided.checkerOperatorId()).isEqualTo(operatorB);
        MyOrganizationResponse mine = myOrganization.execute(seller);
        assertThat(mine.taxCode()).isEqualTo(TAX_CODE);
        assertThat(mine.legalName()).isEqualTo("HTX Ca Phe Tay Nguyen");
        assertThat(mine.status()).isEqualTo("VERIFIED");
        assertThat(mine.tradingRole()).isEqualTo("SELLER");
        assertThat(mine.isLegalRepresentative()).isTrue();
        assertThat(mine.legalRepresentativeHasAccount()).isTrue();
        assertThat(mine.myPermissions()).containsExactly("TRADE", "SIGN", "ADMINISTER");
        assertThat(mine.signersInEffect()).isEqualTo(1);
        assertThat(mine.maskedBankAccount()).isEqualTo("*********7890");
        assertThat(publicOrganization.execute(mine.organizationId()).verified()).isTrue();
        assertThat(listMine.execute(seller)).singleElement()
                .satisfies(a -> assertThat(a.status()).isEqualTo("APPROVED"));
        assertThat(jdbc.queryForList("SELECT action FROM organization_audit_event ORDER BY id", String.class))
                .containsExactly("APPLICATION_SUBMITTED", "REVIEW_PROPOSED", "ORGANIZATION_VERIFIED",
                        "REVIEW_APPROVED");
    }

    @Test
    void existingTaxCode_getsTheSameReceipt_andIsReviewedAsAJoin_withTheLettersPermissionsUntilItsEnd() {
        String representative = trader(Role.BUYER, "Cty Thu Mua A");
        approveFully(submit.execute(asRepresentative(representative, TAX_CODE, TradingRole.BUYER)));
        String employee = trader(Role.BUYER, "Nhan vien A");
        LocalDate end = LocalDate.now(ZoneId.of("Asia/Ho_Chi_Minh")).plusMonths(6);

        OrganizationApplicationReceipt receipt = submit.execute(asAuthorized(employee, TAX_CODE, TradingRole.BUYER,
                Set.of(OrganizationPermission.TRADE, OrganizationPermission.SIGN), end));

        assertThat(receipt.message()).isEqualTo(OrganizationApplicationReceipt.MESSAGE);
        OrganizationReviewResponse review = getReview.execute(operatorA, "OPERATOR", reviewOf(receipt.applicationId()));
        assertThat(review.existingOrganizationId()).isNotNull();
        assertThat(review.organizationName()).isEqualTo("Cty Thu Mua A");
        assertThat(review.anomalySignals()).containsExactly("SHARED_TAX_CODE_ACCOUNTS");
        assertThat(review.submission().legalRepresentativeContact()).isEqualTo("giamdoc@example.test");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM kyc_read_audit WHERE resource_type = 'ORGANIZATION_REVIEW'"
                + " AND resource_id = ?", Integer.class, review.reviewId())).isEqualTo(1);

        approveFully(receipt);

        MyOrganizationResponse mine = myOrganization.execute(employee);
        assertThat(mine.organizationId()).isEqualTo(review.existingOrganizationId());
        assertThat(mine.isLegalRepresentative()).isFalse();
        assertThat(mine.myPermissions()).containsExactly("TRADE", "SIGN");
        assertThat(mine.myAuthorizationExpiresAt())
                .isEqualTo(end.plusDays(1).atStartOfDay(ZoneId.of("Asia/Ho_Chi_Minh")).toInstant());
        assertThat(mine.signersInEffect()).isEqualTo(2);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM organization", Integer.class)).isEqualTo(1);
    }

    @Test
    void sameOperatorCannotBeMakerAndChecker() {
        String reviewId = reviewOf(submit.execute(asRepresentative(trader(Role.SELLER, "HTX B"), TAX_CODE))
                .applicationId());
        propose.execute(new ProposeOrganizationReviewCommand(operatorA, UUID.randomUUID(), reviewId,
                proposal(ReviewOutcome.APPROVE)));

        assertThatThrownBy(() -> approve.execute(new ApproveOrganizationReviewCommand(operatorA, UUID.randomUUID(),
                reviewId, true, null, null)))
                .isInstanceOfSatisfying(OrganizationReviewConflictException.class,
                        e -> assertThat(e.getReason()).isEqualTo("SAME_OPERATOR"));
        assertThat(stage(reviewId)).isEqualTo("WAITING_CHECKER");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM organization", Integer.class)).isZero();
    }

    @Test
    void lockingTheMaker_cancelsTheProposalWaitingForAChecker_andTheCheckerGets409() {
        String reviewId = reviewOf(submit.execute(asRepresentative(trader(Role.SELLER, "HTX C"), TAX_CODE))
                .applicationId());
        propose.execute(new ProposeOrganizationReviewCommand(operatorA, UUID.randomUUID(), reviewId,
                proposal(ReviewOutcome.APPROVE)));

        lockStaff.lock(new StaffLockCommand(ADMIN, UUID.randomUUID(), operatorA, "Tài khoản bị lộ mật khẩu"));

        Map<String, Object> row = jdbc.queryForMap("SELECT stage, maker_operator_id, proposal, cancellation_reason"
                + " FROM organization_review WHERE review_id = ?", reviewId);
        assertThat(row).containsEntry("stage", "WAITING_MAKER").containsEntry("maker_operator_id", null)
                .containsEntry("proposal", null).containsEntry("cancellation_reason", "PROPOSER_LOCKED");
        assertThat(jdbc.queryForObject("SELECT reason FROM organization_audit_event"
                + " WHERE action = 'REVIEW_PROPOSAL_CANCELLED' AND review_id = ?", String.class, reviewId))
                .isEqualTo("PROPOSER_LOCKED");
        assertThatThrownBy(() -> approve.execute(new ApproveOrganizationReviewCommand(operatorB, UUID.randomUUID(),
                reviewId, true, null, null)))
                .isInstanceOfSatisfying(OrganizationReviewConflictException.class,
                        e -> assertThat(e.getReason()).isEqualTo("ORGANIZATION_REVIEW_STATE_CONFLICT"));
        // the locked OPERATOR cannot propose again either
        assertThatThrownBy(() -> propose.execute(new ProposeOrganizationReviewCommand(operatorA, UUID.randomUUID(),
                reviewId, proposal(ReviewOutcome.APPROVE)))).isInstanceOf(StaffAccountLockedException.class);

        // unlocking restores nothing: another OPERATOR proposes again, then a third one checks
        lockStaff.unlock(new StaffLockCommand(ADMIN, UUID.randomUUID(), operatorA, "Đã đổi mật khẩu, mở lại"));
        assertThat(stage(reviewId)).isEqualTo("WAITING_MAKER");
        propose.execute(new ProposeOrganizationReviewCommand(operatorB, UUID.randomUUID(), reviewId,
                proposal(ReviewOutcome.APPROVE)));
        assertThat(approve.execute(new ApproveOrganizationReviewCommand(operatorA, UUID.randomUUID(), reviewId, true,
                null, null)).stage()).isEqualTo("APPROVED");
    }

    @Test
    void lockingAnOperator_leavesOtherMakersProposalsAndDecidedReviewsAlone() {
        String waitingB = reviewOf(submit.execute(asRepresentative(trader(Role.SELLER, "HTX D"), "0312345679"))
                .applicationId());
        propose.execute(new ProposeOrganizationReviewCommand(operatorB, UUID.randomUUID(), waitingB,
                proposal(ReviewOutcome.APPROVE)));
        String enhancedByA = reviewOf(submit.execute(asRepresentative(trader(Role.SELLER, "HTX E"), "0312345680"))
                .applicationId());
        propose.execute(new ProposeOrganizationReviewCommand(operatorA, UUID.randomUUID(), enhancedByA,
                proposal(ReviewOutcome.SEND_TO_ENHANCED_REVIEW)));

        lockStaff.lock(new StaffLockCommand(ADMIN, UUID.randomUUID(), operatorA, "Nghỉ việc từ ngày 22/12"));

        assertThat(stage(waitingB)).isEqualTo("WAITING_CHECKER");
        assertThat(stage(enhancedByA)).isEqualTo("ENHANCED_REVIEW");
    }

    @Test
    void requestDocuments_thenTheApplicantAnswers_andTheReviewGoesBackToTheMakers() {
        String seller = trader(Role.SELLER, "HTX F");
        OrganizationApplicationReceipt receipt = submit.execute(asRepresentative(seller, TAX_CODE));
        String reviewId = reviewOf(receipt.applicationId());
        propose.execute(new ProposeOrganizationReviewCommand(operatorA, UUID.randomUUID(), reviewId,
                new ReviewProposal(ReviewOutcome.REQUEST_DOCUMENTS, List.of(check(ReviewCheckResult.UNAVAILABLE)),
                        List.of("Bản ĐKKD rõ nét, đủ trang"), null)));
        assertThat(listMine.execute(seller)).singleElement().satisfies(a -> {
            assertThat(a.status()).isEqualTo("NEEDS_MORE_DOCUMENTS");
            assertThat(a.requestedDocuments()).containsExactly("Bản ĐKKD rõ nét, đủ trang");
        });
        assertThat(listReviews.execute(null, OrganizationReviewStage.NEEDS_MORE_DOCUMENTS, 0, 20).content())
                .extracting(OrganizationReviewResponse::reviewId).containsExactly(reviewId);

        String more = KycDocumentFixtures.insertReadyBusinessLicense(jdbc, seller);
        addDocuments.execute(new AddApplicationDocumentsCommand(seller, UUID.randomUUID(), receipt.applicationId(),
                List.of(more)));

        assertThat(stage(reviewId)).isEqualTo("WAITING_MAKER");
        assertThat(listMine.execute(seller)).singleElement()
                .satisfies(a -> assertThat(a.status()).isEqualTo("SUBMITTED"));
        assertThat(getReview.execute(operatorA, "OPERATOR", reviewId).documentIds()).hasSize(2).contains(more);
    }

    @Test
    void reject_isFinalAtOnce_andTheApplicantSeesTheReason() {
        String seller = trader(Role.SELLER, "HTX G");
        String reviewId = reviewOf(submit.execute(asRepresentative(seller, TAX_CODE)).applicationId());

        propose.execute(new ProposeOrganizationReviewCommand(operatorA, UUID.randomUUID(), reviewId,
                new ReviewProposal(ReviewOutcome.REJECT, List.of(check(ReviewCheckResult.MISMATCH)), null,
                        "Tên trên ĐKKD không khớp sổ thuế")));

        assertThat(listMine.execute(seller)).singleElement().satisfies(a -> {
            assertThat(a.status()).isEqualTo("REJECTED");
            assertThat(a.rejectionReason()).isEqualTo("Tên trên ĐKKD không khớp sổ thuế");
            assertThat(a.decidedAt()).isNotNull();
        });
        assertThatThrownBy(() -> approve.execute(new ApproveOrganizationReviewCommand(operatorB, UUID.randomUUID(),
                reviewId, true, null, null))).isInstanceOf(OrganizationReviewConflictException.class);
    }

    @Test
    void approvingAMismatch_needsAnOverrideReason() {
        String reviewId = reviewOf(submit.execute(asRepresentative(trader(Role.SELLER, "HTX H"), TAX_CODE))
                .applicationId());
        propose.execute(new ProposeOrganizationReviewCommand(operatorA, UUID.randomUUID(), reviewId,
                new ReviewProposal(ReviewOutcome.APPROVE, List.of(check(ReviewCheckResult.MISMATCH)), null, null)));

        assertThatThrownBy(() -> approve.execute(new ApproveOrganizationReviewCommand(operatorB, UUID.randomUUID(),
                reviewId, true, null, " "))).isInstanceOf(IllegalArgumentException.class);
        assertThat(approve.execute(new ApproveOrganizationReviewCommand(operatorB, UUID.randomUUID(), reviewId, true,
                null, "Sổ thuế chưa cập nhật tên mới; đã xem quyết định đổi tên")).stage()).isEqualTo("APPROVED");
    }

    @Test
    void checkerSendsBack_theReviewWaitsForAMakerAgain() {
        String reviewId = reviewOf(submit.execute(asRepresentative(trader(Role.SELLER, "HTX I"), TAX_CODE))
                .applicationId());
        propose.execute(new ProposeOrganizationReviewCommand(operatorA, UUID.randomUUID(), reviewId,
                proposal(ReviewOutcome.APPROVE)));

        OrganizationReviewResponse back = approve.execute(new ApproveOrganizationReviewCommand(operatorB,
                UUID.randomUUID(), reviewId, false, "Thiếu kiểm tra người đại diện", null));

        assertThat(back.stage()).isEqualTo("WAITING_MAKER");
        assertThat(back.proposal()).isNull();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM organization", Integer.class)).isZero();
    }

    @Test
    void submit_refusesAnotherRole_anOpenApplication_aDocumentNotReady_andReplaysTheSameKey() {
        String seller = trader(Role.SELLER, "HTX K");
        SubmitOrganizationApplicationCommand first = asRepresentative(seller, TAX_CODE);

        assertThatThrownBy(() -> submit.execute(asRepresentative(seller, TAX_CODE, TradingRole.BUYER)))
                .isInstanceOf(TradingRoleMismatchException.class);
        String applicationId = submit.execute(first).applicationId();
        assertThat(submit.execute(first).applicationId()).isEqualTo(applicationId);
        assertThatThrownBy(() -> submit.execute(asRepresentative(seller, "0312345679")))
                .isInstanceOf(OrganizationApplicationConflictException.class);

        String other = trader(Role.SELLER, "HTX L");
        String scanning = UUID.randomUUID().toString();
        jdbc.update("INSERT INTO kyc_document (document_id, user_id, type, status, content_type, size_bytes,"
                        + " idempotency_key, uploaded_at) VALUES (?, ?, 'BUSINESS_LICENSE', 'PROCESSING',"
                        + " 'application/pdf', 10, ?, ?)", scanning, other, UUID.randomUUID().toString(),
                Timestamp.from(SEEDED));
        assertThatThrownBy(() -> submit.execute(command(other, TAX_CODE, TradingRole.SELLER,
                ApplicantCapacity.LEGAL_REPRESENTATIVE, List.of(scanning), null, null, null)))
                .isInstanceOfSatisfying(KycDocumentConflictException.class,
                        e -> assertThat(e.getReason()).isEqualTo("FILE_NOT_READY"));
        // another user's document is not the applicant's
        assertThatThrownBy(() -> submit.execute(command(other, TAX_CODE, TradingRole.SELLER,
                ApplicantCapacity.LEGAL_REPRESENTATIVE, List.of(KycDocumentFixtures.insertReadyBusinessLicense(jdbc,
                        seller)), null, null, null)))
                .isInstanceOf(com.agricontract.user.domain.exception.KycDocumentNotFoundException.class);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM organization_application", Integer.class)).isEqualTo(1);
    }

    // --- helpers ---

    private void approveFully(OrganizationApplicationReceipt receipt) {
        String reviewId = reviewOf(receipt.applicationId());
        propose.execute(new ProposeOrganizationReviewCommand(operatorA, UUID.randomUUID(), reviewId,
                proposal(ReviewOutcome.APPROVE)));
        approve.execute(new ApproveOrganizationReviewCommand(operatorB, UUID.randomUUID(), reviewId, true, null,
                null));
    }

    private String reviewOf(String applicationId) {
        return jdbc.queryForObject("SELECT review_id FROM organization_review WHERE application_id = ?",
                String.class, applicationId);
    }

    private String stage(String reviewId) {
        return jdbc.queryForObject("SELECT stage FROM organization_review WHERE review_id = ?", String.class,
                reviewId);
    }

    private SubmitOrganizationApplicationCommand asRepresentative(String userId, String taxCode) {
        return asRepresentative(userId, taxCode, TradingRole.SELLER);
    }

    private SubmitOrganizationApplicationCommand asRepresentative(String userId, String taxCode, TradingRole role) {
        return command(userId, taxCode, role, ApplicantCapacity.LEGAL_REPRESENTATIVE,
                List.of(KycDocumentFixtures.insertReadyBusinessLicense(jdbc, userId)), null, null, null);
    }

    private SubmitOrganizationApplicationCommand asAuthorized(String userId, String taxCode, TradingRole role,
                                                              Set<OrganizationPermission> permissions,
                                                              LocalDate end) {
        return command(userId, taxCode, role, ApplicantCapacity.AUTHORIZED_PERSON,
                List.of(KycDocumentFixtures.insertReadyBusinessLicense(jdbc, userId)), "Nguyễn Văn Hùng",
                permissions, end);
    }

    private SubmitOrganizationApplicationCommand command(String userId, String taxCode, TradingRole role,
                                                         ApplicantCapacity capacity, List<String> documents,
                                                         String representative,
                                                         Set<OrganizationPermission> permissions, LocalDate end) {
        return new SubmitOrganizationApplicationCommand(userId, UUID.randomUUID(), taxCode, OrganizationType.ENTERPRISE,
                role, capacity, documents, true, representative,
                representative == null ? null : "giamdoc@example.test", permissions, end, "VCB", "0011234567890",
                true);
    }

    private static ReviewProposal proposal(ReviewOutcome outcome) {
        return new ReviewProposal(outcome, List.of(check(ReviewCheckResult.MATCH)), null, null);
    }

    private static ReviewCheck check(ReviewCheckResult result) {
        return new ReviewCheck(ReviewCheckSubject.LEGAL_ENTITY, "dangkykinhdoanh.gov.vn", result,
                Instant.parse("2026-12-20T02:00:00Z"));
    }

    private String trader(Role role, String organizationName) {
        String id = UUID.randomUUID().toString();
        profiles.save(UserProfile.create(new UserId(id), organizationName, role,
                new ContactInfo(id + "@example.test", null, null)));
        return id;
    }

    private String staff(Role role) {
        String id = UUID.randomUUID().toString();
        profiles.save(UserProfile.createStaff(new UserId(id), "Nhan vien " + role, role, id + "@example.test", ADMIN,
                SEEDED));
        return id;
    }
}
