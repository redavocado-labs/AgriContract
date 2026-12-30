package com.agricontract.user.application.usecase;

import com.agricontract.user.application.dto.AddApplicationDocumentsCommand;
import com.agricontract.user.application.dto.ApproveOrganizationReviewCommand;
import com.agricontract.user.application.dto.MyOrganizationResponse;
import com.agricontract.user.application.dto.OrganizationApplicationReceipt;
import com.agricontract.user.application.dto.OrganizationReviewResponse;
import com.agricontract.user.application.dto.ProposeOrganizationReviewCommand;
import com.agricontract.user.application.dto.StaffLockCommand;
import com.agricontract.user.application.dto.SubmitOrganizationApplicationCommand;
import com.agricontract.user.application.port.BankAccountNames;
import com.agricontract.user.application.port.IdentityAccounts;
import com.agricontract.user.application.port.LockedStaffDenylist;
import com.agricontract.user.domain.exception.InvalidVerificationTransitionException;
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

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import javax.sql.DataSource;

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
    @MockBean private BankAccountNames bankAccountNames;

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
    @Autowired private DataSource dataSource;

    private String operatorA;
    private String operatorB;

    @BeforeEach
    void setUp() {
        org.mockito.Mockito.when(bankAccountNames.holderOf(org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any()))
                .thenReturn(java.util.Optional.of("CTY THU MUA"));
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
                .isEqualTo(end.plusDays(1).atStartOfDay(ZoneId.of("Asia/Ho_Chi_Minh")).toInstant().minusMillis(1));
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
        String unverified = UUID.randomUUID().toString();
        profiles.save(UserProfile.create(new UserId(unverified), "HTX chua xac minh email", Role.SELLER,
                new ContactInfo(unverified + "@example.test", null, null)));
        assertThatThrownBy(() -> submit.execute(asRepresentative(unverified, TAX_CODE)))
                .isInstanceOf(InvalidVerificationTransitionException.class);
        // an AUTHORIZED_PERSON attaches the letter
        assertThatThrownBy(() -> submit.execute(command(seller, TAX_CODE, TradingRole.SELLER,
                ApplicantCapacity.AUTHORIZED_PERSON, List.of(KycDocumentFixtures.insertReadyBusinessLicense(jdbc,
                        seller)), "Nguyễn Văn Hùng", Set.of(OrganizationPermission.SIGN),
                LocalDate.now(ZoneId.of("Asia/Ho_Chi_Minh")).plusMonths(1))))
                .isInstanceOf(IllegalArgumentException.class);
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

    // design §13.1 race (Task 1): A's propose has passed its actor check when ADMIN locks A. The lock waits for A's
    // profile row, so it sees the proposal A commits and cancels it.
    @Test
    void lockingTheMaker_whileTheirProposalIsInFlight_stillCancelsIt() throws Exception {
        String reviewId = reviewOf(submit.execute(asRepresentative(trader(Role.SELLER, "HTX R"), TAX_CODE))
                .applicationId());
        ExecutorService threads = Executors.newFixedThreadPool(2);
        try (Connection holder = dataSource.getConnection()) {
            holder.setAutoCommit(false);
            lockRow(holder, "organization_review", "review_id", reviewId);
            Future<?> proposing = threads.submit(() -> propose.execute(new ProposeOrganizationReviewCommand(
                    operatorA, UUID.randomUUID(), reviewId, proposal(ReviewOutcome.APPROVE))));
            awaitLockWaits(1);
            Future<?> locking = threads.submit(() -> lockStaff.lock(new StaffLockCommand(ADMIN, UUID.randomUUID(),
                    operatorA, "Tài khoản bị lộ mật khẩu")));
            awaitLockWaits(2);
            holder.commit();

            proposing.get(20, TimeUnit.SECONDS);
            locking.get(20, TimeUnit.SECONDS);
        } finally {
            threads.shutdownNow();
        }

        assertThat(jdbc.queryForMap("SELECT stage, cancellation_reason FROM organization_review WHERE review_id = ?",
                reviewId)).containsEntry("stage", "WAITING_MAKER").containsEntry("cancellation_reason",
                "PROPOSER_LOCKED");
    }

    // Task 2 (b): two LEGAL_REPRESENTATIVE joins approved at once: one becomes the root member, the other gets 409.
    @Test
    void twoRepresentativeJoinsApprovedAtOnce_leaveOneRootMember() throws Exception {
        String employee = trader(Role.SELLER, "Nhan vien");
        approveFully(submit.execute(asAuthorized(employee, TAX_CODE, TradingRole.SELLER,
                Set.of(OrganizationPermission.TRADE), LocalDate.now(ZoneId.of("Asia/Ho_Chi_Minh")).plusMonths(3))));
        String first = reviewOf(submit.execute(asRepresentative(trader(Role.SELLER, "Giam doc 1"), TAX_CODE))
                .applicationId());
        String second = reviewOf(submit.execute(asRepresentative(trader(Role.SELLER, "Giam doc 2"), TAX_CODE))
                .applicationId());
        String operatorC = staff(Role.OPERATOR);
        propose.execute(new ProposeOrganizationReviewCommand(operatorA, UUID.randomUUID(), first,
                proposal(ReviewOutcome.APPROVE)));
        propose.execute(new ProposeOrganizationReviewCommand(operatorA, UUID.randomUUID(), second,
                proposal(ReviewOutcome.APPROVE)));

        ExecutorService threads = Executors.newFixedThreadPool(2);
        List<Future<OrganizationReviewResponse>> approvals;
        try (Connection holder = dataSource.getConnection()) {
            holder.setAutoCommit(false);
            lockRow(holder, "organization", "tax_code", TAX_CODE);
            approvals = List.of(
                    threads.submit(() -> approve.execute(new ApproveOrganizationReviewCommand(operatorB,
                            UUID.randomUUID(), first, true, null, null))),
                    threads.submit(() -> approve.execute(new ApproveOrganizationReviewCommand(operatorC,
                            UUID.randomUUID(), second, true, null, null))));
            awaitLockWaits(2);
            holder.commit();
        }
        int conflicts = 0;
        try {
            for (Future<OrganizationReviewResponse> approval : approvals) {
                try {
                    approval.get(20, TimeUnit.SECONDS);
                } catch (ExecutionException e) {
                    assertThat(e.getCause()).isInstanceOf(OrganizationReviewConflictException.class);
                    conflicts++;
                }
            }
        } finally {
            threads.shutdownNow();
        }

        assertThat(conflicts).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM organization_membership WHERE legal_representative",
                Integer.class)).isEqualTo(1);
    }

    // Task 7: the queue carries no submission and no documents; only the audited detail read does.
    @Test
    void theQueue_hasNoSubmissionAndNoDocuments_theDetailHasThem() {
        String reviewId = reviewOf(submit.execute(asAuthorized(trader(Role.SELLER, "HTX Q"), TAX_CODE,
                TradingRole.SELLER, Set.of(OrganizationPermission.SIGN),
                LocalDate.now(ZoneId.of("Asia/Ho_Chi_Minh")).plusMonths(1))).applicationId());

        assertThat(listReviews.execute(null, null, 0, 20).content()).singleElement().satisfies(r -> {
            assertThat(r.reviewId()).isEqualTo(reviewId);
            assertThat(r.submission()).isNull();
            assertThat(r.documentIds()).isEmpty();
        });
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM kyc_read_audit", Integer.class)).isZero();
        OrganizationReviewResponse detail = getReview.execute(operatorA, "OPERATOR", reviewId);
        assertThat(detail.submission().legalRepresentativeContact()).isEqualTo("giamdoc@example.test");
        assertThat(detail.submission().requestType()).isNull();
        assertThat(detail.submission().memberName()).isNull();
        assertThat(detail.documentIds()).hasSize(2);
    }

    // Task 10: an open application shows the organization another approval created after it was submitted.
    @Test
    void anOpenApplication_showsTheOrganizationCreatedMeanwhile() {
        String late = reviewOf(submit.execute(asRepresentative(trader(Role.SELLER, "HTX Den Sau"), TAX_CODE))
                .applicationId());
        assertThat(getReview.execute(operatorA, "OPERATOR", late).existingOrganizationId()).isNull();

        approveFully(submit.execute(asAuthorized(trader(Role.SELLER, "Nhan vien"), TAX_CODE, TradingRole.SELLER,
                Set.of(OrganizationPermission.TRADE), LocalDate.now(ZoneId.of("Asia/Ho_Chi_Minh")).plusMonths(3))));

        String organizationId = jdbc.queryForObject("SELECT organization_id FROM organization", String.class);
        OrganizationReviewResponse view = getReview.execute(operatorA, "OPERATOR", late);
        assertThat(view.existingOrganizationId()).isEqualTo(organizationId);
        assertThat(view.organizationName()).isEqualTo("Nhan vien");
        assertThat(listReviews.execute(null, OrganizationReviewStage.WAITING_MAKER, 0, 20).content())
                .singleElement().satisfies(r -> assertThat(r.existingOrganizationId()).isEqualTo(organizationId));
    }

    // Task 6: the representative's own name, never the company's; null when none was given.
    @Test
    void theRepresentativesName_isTheOneTheyDeclared_orNull() {
        String withName = trader(Role.SELLER, "HTX Ca Phe Tay Nguyen");
        approveFully(submit.execute(command(withName, TAX_CODE, TradingRole.SELLER,
                ApplicantCapacity.LEGAL_REPRESENTATIVE, List.of(KycDocumentFixtures.insertReadyBusinessLicense(jdbc,
                        withName)), "Trần Văn Bình", null, null)));
        String withoutName = trader(Role.SELLER, "HTX Khac");
        approveFully(submit.execute(asRepresentative(withoutName, "0312345679")));

        assertThat(myOrganization.execute(withName).legalRepresentativeName()).isEqualTo("Trần Văn Bình");
        assertThat(myOrganization.execute(withoutName).legalRepresentativeName()).isNull();
        assertThat(jdbc.queryForObject("SELECT legal_representative_contact FROM organization WHERE tax_code = ?",
                String.class, TAX_CODE)).isNull();
    }

    // Task 8: a letter that ended before the approval cannot be approved.
    @Test
    void approvingALetterThatHasEnded_is409() {
        String reviewId = reviewOf(submit.execute(asAuthorized(trader(Role.SELLER, "Nhan vien"), TAX_CODE,
                TradingRole.SELLER, Set.of(OrganizationPermission.SIGN),
                LocalDate.now(ZoneId.of("Asia/Ho_Chi_Minh")).plusMonths(1))).applicationId());
        propose.execute(new ProposeOrganizationReviewCommand(operatorA, UUID.randomUUID(), reviewId,
                proposal(ReviewOutcome.APPROVE)));
        jdbc.update("UPDATE organization_application SET authorization_expires_on = ?",
                LocalDate.now(ZoneId.of("Asia/Ho_Chi_Minh")).minusDays(1));

        assertThatThrownBy(() -> approve.execute(new ApproveOrganizationReviewCommand(operatorB, UUID.randomUUID(),
                reviewId, true, null, null)))
                .isInstanceOfSatisfying(OrganizationReviewConflictException.class,
                        e -> assertThat(e.getReason()).isEqualTo("ORGANIZATION_REVIEW_STATE_CONFLICT"));
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM organization", Integer.class)).isZero();
    }

    // Task 12: the declared representative email under another tax code, and a join naming another representative.
    @Test
    void anomalySignals_sharedContact_andRepresentativeMismatch() {
        String founder = trader(Role.SELLER, "HTX Goc");
        approveFully(submit.execute(command(founder, TAX_CODE, TradingRole.SELLER,
                ApplicantCapacity.LEGAL_REPRESENTATIVE, List.of(KycDocumentFixtures.insertReadyBusinessLicense(jdbc,
                        founder)), "Nguyễn  Văn HÙNG", null, null)));
        LocalDate end = LocalDate.now(ZoneId.of("Asia/Ho_Chi_Minh")).plusMonths(1);
        String sameName = reviewOf(submit.execute(asAuthorized(trader(Role.SELLER, "Nhan vien 1"), TAX_CODE,
                TradingRole.SELLER, Set.of(OrganizationPermission.SIGN), end)).applicationId());
        String secondEmployee = trader(Role.SELLER, "Nhan vien 2");
        String otherName = reviewOf(submit.execute(command(secondEmployee, TAX_CODE, TradingRole.SELLER,
                ApplicantCapacity.AUTHORIZED_PERSON, List.of(KycDocumentFixtures.insertReadyAuthorizationLetter(jdbc,
                        secondEmployee)), "Lê Thị Mai", Set.of(OrganizationPermission.SIGN), end))
                .applicationId());
        String otherTaxCode = reviewOf(submit.execute(asAuthorized(trader(Role.SELLER, "Nhan vien 3"),
                "0312345679", TradingRole.SELLER, Set.of(OrganizationPermission.SIGN), end)).applicationId());

        assertThat(getReview.execute(operatorA, "OPERATOR", sameName).anomalySignals())
                .doesNotContain("REPRESENTATIVE_MISMATCH").contains("SHARED_CONTACT");
        assertThat(getReview.execute(operatorA, "OPERATOR", otherName).anomalySignals())
                .contains("REPRESENTATIVE_MISMATCH");
        assertThat(getReview.execute(operatorA, "OPERATOR", otherTaxCode).anomalySignals())
                .containsExactly("SHARED_CONTACT");
    }

    private void lockRow(Connection holder, String table, String column, String value) throws SQLException {
        try (PreparedStatement select = holder.prepareStatement("SELECT 1 FROM " + table + " WHERE " + column
                + " = ? FOR UPDATE")) {
            select.setString(1, value);
            select.executeQuery().close();
        }
    }

    // The transaction list needs the PROCESS privilege, which the container gives root only.
    private static void awaitLockWaits(int expected) throws SQLException, InterruptedException {
        try (Connection root = DriverManager.getConnection(mysql.getJdbcUrl(), "root", mysql.getPassword());
             Statement query = root.createStatement()) {
            for (int i = 0; i < 200; i++) {
                try (ResultSet waiting = query.executeQuery(
                        "SELECT COUNT(*) FROM information_schema.innodb_trx WHERE trx_state = 'LOCK WAIT'")) {
                    waiting.next();
                    if (waiting.getInt(1) >= expected) {
                        return;
                    }
                }
                Thread.sleep(100);
            }
        }
        throw new AssertionError("fewer than " + expected + " transactions waited for a row lock");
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
                List.of(KycDocumentFixtures.insertReadyBusinessLicense(jdbc, userId),
                        KycDocumentFixtures.insertReadyAuthorizationLetter(jdbc, userId)), "Nguyễn Văn Hùng",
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
        UserProfile profile = UserProfile.create(new UserId(id), organizationName, role,
                new ContactInfo(id + "@example.test", null, null));
        profile.markEmailVerified(id + "@example.test", SEEDED);
        profiles.save(profile);
        return id;
    }

    private String staff(Role role) {
        String id = UUID.randomUUID().toString();
        profiles.save(UserProfile.createStaff(new UserId(id), "Nhan vien " + role, role, id + "@example.test", ADMIN,
                SEEDED));
        return id;
    }
}
