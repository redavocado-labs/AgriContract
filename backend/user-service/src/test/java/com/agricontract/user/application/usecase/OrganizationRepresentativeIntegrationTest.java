package com.agricontract.user.application.usecase;

import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.params.ParameterizedTest;
import com.agricontract.user.application.dto.ApproveOrganizationReviewCommand;
import com.agricontract.user.application.dto.EmergencySuspensionCommand;
import com.agricontract.user.application.dto.KycDocumentFile;
import com.agricontract.user.application.dto.KycDocumentUpload;
import com.agricontract.user.application.dto.OrganizationApplicationReceipt;
import com.agricontract.user.application.dto.OrganizationReviewResponse;
import com.agricontract.user.application.dto.ProposeOrganizationReviewCommand;
import com.agricontract.user.application.dto.RepresentativeChangeCommand;
import com.agricontract.user.application.dto.RepresentativeRequestCommand;
import com.agricontract.user.application.dto.SubmitOrganizationApplicationCommand;
import com.agricontract.user.application.port.BankAccountNames;
import com.agricontract.user.application.port.IdentityAccounts;
import com.agricontract.user.application.port.KycFileStore;
import com.agricontract.user.application.port.LockedStaffDenylist;
import com.agricontract.user.application.service.NoticeTokens;
import com.agricontract.user.domain.exception.KycDocumentConflictException;
import com.agricontract.user.domain.exception.OrganizationApplicationConflictException;
import com.agricontract.user.domain.exception.OrganizationNotFoundException;
import com.agricontract.user.domain.exception.OrganizationPermissionDeniedException;
import com.agricontract.user.domain.exception.OrganizationReviewConflictException;
import com.agricontract.user.domain.model.ReviewCheck;
import com.agricontract.user.domain.model.ReviewProposal;
import com.agricontract.user.domain.model.UserProfile;
import com.agricontract.user.domain.model.vo.ApplicantCapacity;
import com.agricontract.user.domain.model.vo.ContactInfo;
import com.agricontract.user.domain.model.vo.KycDocumentType;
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
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.io.ByteArrayInputStream;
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
import java.util.ArrayList;
import java.util.List;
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
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * #836 design §10.5 on real MySQL with file-service mocked: the AUTHORITY_GRANTED notice with its single-use revoke
 * token, the public representative request (one OPERATOR verifies it), the emergency suspension it allows, the change
 * of representative by two OPERATORs, and the audited download of a review's documents.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE,
        properties = "user.unverified-account.purge.enabled=false")
@Testcontainers(disabledWithoutDocker = true)
class OrganizationRepresentativeIntegrationTest {

    private static final String ADMIN = "0e66c774-e2dd-42fb-9d4c-d8e4a2d20250";
    private static final String TAX_CODE = "0312345678";
    private static final Instant SEEDED = Instant.parse("2026-12-01T00:00:00Z");
    private static final ObjectMapper JSON = new ObjectMapper();

    @Container
    @ServiceConnection
    static MySQLContainer<?> mysql = new MySQLContainer<>("mysql:8.0");

    @MockBean private IdentityAccounts identityAccounts;
    @MockBean private LockedStaffDenylist denylist;
    @MockBean private BankAccountNames bankAccountNames;
    @MockBean private KycFileStore fileStore;

    @Autowired private SubmitOrganizationApplicationUseCase submit;
    @Autowired private ProposeOrganizationReviewDecisionUseCase propose;
    @Autowired private ApproveOrganizationReviewUseCase approve;
    @Autowired private GetOrganizationReviewUseCase getReview;
    @Autowired private GetMyOrganizationUseCase myOrganization;
    @Autowired private SubmitRepresentativeRequestUseCase representativeRequest;
    @Autowired private SubmitRepresentativeChangeUseCase representativeChange;
    @Autowired private SuspendOrganizationMemberEmergencyUseCase suspend;
    @Autowired private DownloadOrganizationReviewDocumentUseCase download;
    @Autowired private GetOrganizationMembershipInternalUseCase membershipInternal;
    @Autowired private UserProfileRepository profiles;
    @Autowired private DeleteMyKycDocumentUseCase deleteDocument;
    @Autowired private UploadKycDocumentUseCase upload;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private DataSource dataSource;
    @Autowired private EntityManagerFactory entityManagers;

    private String operatorA;
    private String operatorB;
    private String representative;
    private String organizationId;

    @BeforeEach
    void setUp() {
        org.mockito.Mockito.when(bankAccountNames.holderOf(org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any()))
                .thenReturn(java.util.Optional.of("CTY THU MUA"));
        for (String table : List.of("organization_notice_token", "organization_representative_request",
                "organization_representative_change", "organization_audit_event", "organization_membership",
                "organization_review", "organization_application_document", "organization_application",
                "organization", "processed_file_events", "idempotency_record", "kyc_read_audit", "kyc_document",
                "event_outbox", "user_profiles")) {
            jdbc.update("DELETE FROM " + table);
        }
        profiles.save(UserProfile.createStaff(new UserId(ADMIN), "Quan tri", Role.ADMIN, "admin@example.test", ADMIN,
                SEEDED));
        operatorA = staff();
        operatorB = staff();
        when(fileStore.store(anyString(), anyString(), anyString(), anyLong(), any())).thenAnswer(inv ->
                new KycFileStore.StoredFile(UUID.nameUUIDFromBytes(((String) inv.getArgument(1)).getBytes())
                        .toString(), "PROCESSING"));
        representative = trader("Cty Thu Mua Tay Nguyen");
        approveFully(submit.execute(application(representative, ApplicantCapacity.LEGAL_REPRESENTATIVE, null)));
        organizationId = myOrganization.execute(representative).organizationId();
    }

    @Test
    void authorizedPersonApproved_theRepresentativeGetsAnAuthorityGrantedNotice_withASingleUseRevokeToken()
            throws Exception {
        String employee = trader("Nam");
        approveFully(submit.execute(application(employee, ApplicantCapacity.AUTHORIZED_PERSON,
                Set.of(OrganizationPermission.SIGN))));

        JsonNode command = JSON.readTree(jdbc.queryForObject("SELECT envelope FROM event_outbox"
                + " WHERE event_type = 'notification.organization_authority_notice_requested'", String.class));
        FrozenSchemas.assertNotificationCommand("organizationAuthorityNoticeRequested", command);
        JsonNode payload = command.get("payload");
        assertThat(payload.get("noticeType").asText()).isEqualTo("AUTHORITY_GRANTED");
        assertThat(payload.get("recipientKind").asText()).isEqualTo("LEGAL_REPRESENTATIVE");
        assertThat(payload.get("recipientContact").asText()).isEqualTo(representative + "@example.com");
        assertThat(payload.get("memberName").asText()).isEqualTo("Nam");
        assertThat(payload.get("permissions")).extracting(JsonNode::asText).containsExactly("SIGN");
        String token = payload.get("revokeLinkToken").asText();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM organization_notice_token WHERE member_user_id = ?",
                Integer.class, employee)).isEqualTo(1);

        // the representative follows the link: the request names the member, and the token works once
        representativeRequest.execute(publicRequest(TAX_CODE, token));
        representativeRequest.execute(publicRequest(TAX_CODE, token));
        assertThat(jdbc.queryForList("SELECT member_user_id FROM organization_representative_request"
                + " ORDER BY received_at", String.class)).containsExactlyInAnyOrder(employee, null);
    }

    @Test
    void aWrongTaxCode_doesNotUseUpTheNoticeToken() throws Exception {
        String employee = trader("Nam");
        approveFully(submit.execute(application(employee, ApplicantCapacity.AUTHORIZED_PERSON,
                Set.of(OrganizationPermission.SIGN))));
        String token = JSON.readTree(jdbc.queryForObject("SELECT envelope FROM event_outbox"
                        + " WHERE event_type = 'notification.organization_authority_notice_requested'", String.class))
                .get("payload").get("revokeLinkToken").asText();
        // a token of another organization, so the typo can also be a tax code that exists
        jdbc.update("INSERT INTO organization_notice_token (token_hash, organization_id, member_user_id, created_at)"
                + " VALUES (?, ?, ?, ?)", NoticeTokens.hash("other-token"), UUID.randomUUID().toString(), "other",
                Timestamp.from(SEEDED));

        representativeRequest.execute(publicRequest("0399999999", token));
        representativeRequest.execute(publicRequest(TAX_CODE, "other-token"));
        assertThat(jdbc.queryForList("SELECT member_user_id FROM organization_representative_request", String.class))
                .containsExactly(null, null);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM organization_notice_token WHERE used_at IS NOT NULL",
                Integer.class)).isZero();

        representativeRequest.execute(publicRequest(TAX_CODE, token));
        assertThat(jdbc.queryForList("SELECT member_user_id FROM organization_representative_request"
                + " WHERE member_user_id IS NOT NULL", String.class)).containsExactly(employee);
    }

    @Test
    void publicRequest_isVerifiedByOneOperator_thenTheMemberIsSuspendedAtOnce() {
        String employee = trader("Nam");
        approveFully(submit.execute(application(employee, ApplicantCapacity.AUTHORIZED_PERSON,
                Set.of(OrganizationPermission.TRADE, OrganizationPermission.SIGN))));
        representativeRequest.execute(publicRequest(TAX_CODE, null));
        String reviewId = jdbc.queryForObject("SELECT review_id FROM organization_representative_request",
                String.class);
        OrganizationReviewResponse review = getReview.execute(operatorA, "OPERATOR", reviewId);
        assertThat(review.kind()).isEqualTo("REPRESENTATIVE_REQUEST");
        assertThat(review.existingOrganizationId()).isEqualTo(organizationId);
        assertThat(review.documentIds()).hasSize(2);
        assertThat(review.submission().legalRepresentativeName()).isEqualTo("Nguyễn Văn Hùng");
        assertThat(review.submission().requestType()).isEqualTo("REVOKE_AUTHORIZATION");
        assertThat(review.submission().memberName()).isEqualTo("Nam");
        assertThat(review.submission().memberUserId()).isNull();
        EmergencySuspensionCommand suspension = new EmergencySuspensionCommand(operatorA, UUID.randomUUID(),
                organizationId, employee, reviewId, "Công văn thu hồi ủy quyền ngày 22/12");
        assertThatThrownBy(() -> suspend.execute(suspension)).isInstanceOf(OrganizationReviewConflictException.class);

        OrganizationReviewResponse verified = propose.execute(new ProposeOrganizationReviewCommand(operatorA,
                UUID.randomUUID(), reviewId, proposal(ReviewOutcome.APPROVE)));
        assertThat(verified.stage()).isEqualTo("APPROVED");
        suspend.execute(suspension);

        assertThat(myOrganization.execute(employee).myPermissions()).isEmpty();
        assertThat(myOrganization.execute(representative).signersInEffect()).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT reason FROM organization_audit_event"
                + " WHERE action = 'MEMBER_SUSPENDED_EMERGENCY'", String.class))
                .isEqualTo("Công văn thu hồi ủy quyền ngày 22/12");
        assertThatThrownBy(() -> suspend.execute(new EmergencySuspensionCommand(operatorA, UUID.randomUUID(),
                organizationId, trader("Nguoi ngoai"), reviewId, "Không phải thành viên của tổ chức")))
                .isInstanceOf(OrganizationNotFoundException.class);
        verify(fileStore).confirmAttached(review.documentIds().get(0));
    }

    @Test
    void publicRequest_forAnUnknownTaxCode_isReceivedTheSameWay() {
        representativeRequest.execute(publicRequest("0399999999", null));

        assertThat(jdbc.queryForMap("SELECT kind, stage, existing_organization_id FROM organization_review"
                + " WHERE tax_code = '0399999999'")).containsEntry("kind", "REPRESENTATIVE_REQUEST")
                .containsEntry("stage", "WAITING_MAKER").containsEntry("existing_organization_id", null);
    }

    @Test
    void changeOfRepresentative_byTwoOperators_movesTheRootPosition_andAllowsASuspensionMeanwhile() {
        String nam = trader("Nam");
        approveFully(submit.execute(application(nam, ApplicantCapacity.AUTHORIZED_PERSON,
                Set.of(OrganizationPermission.TRADE))));
        String license = KycDocumentFixtures.insertReadyBusinessLicense(jdbc, nam);
        assertThatThrownBy(() -> representativeChange.execute(new RepresentativeChangeCommand(nam, UUID.randomUUID(),
                "Trần Thị Lan", null, "lan@example.test", List.of(license))))
                .isInstanceOf(OrganizationPermissionDeniedException.class);

        // Nam is the new representative and sends the new registration
        OrganizationApplicationReceipt receipt = representativeChange.execute(new RepresentativeChangeCommand(nam,
                UUID.randomUUID(), "Lê Văn Nam", nam, null, List.of(license)));
        assertThatThrownBy(() -> representativeChange.execute(new RepresentativeChangeCommand(representative,
                UUID.randomUUID(), "Lê Văn Nam", nam, null,
                List.of(KycDocumentFixtures.insertReadyBusinessLicense(jdbc, representative)))))
                .isInstanceOf(OrganizationApplicationConflictException.class);
        String reviewId = jdbc.queryForObject("SELECT review_id FROM organization_representative_change"
                + " WHERE change_id = ?", String.class, receipt.applicationId());
        suspend.execute(new EmergencySuspensionCommand(operatorA, UUID.randomUUID(), organizationId, representative,
                reviewId, "Công ty yêu cầu tạm khoá người đại diện cũ"));
        assertThat(myOrganization.execute(representative).myPermissions()).isEmpty();

        propose.execute(new ProposeOrganizationReviewCommand(operatorA, UUID.randomUUID(), reviewId,
                proposal(ReviewOutcome.APPROVE)));
        approve.execute(new ApproveOrganizationReviewCommand(operatorB, UUID.randomUUID(), reviewId, true, null,
                null));

        assertThat(myOrganization.execute(nam).isLegalRepresentative()).isTrue();
        assertThat(myOrganization.execute(nam).myPermissions()).containsExactly("TRADE", "SIGN", "ADMINISTER");
        assertThat(myOrganization.execute(nam).legalRepresentativeName()).isEqualTo("Lê Văn Nam");
        assertThat(myOrganization.execute(representative).isLegalRepresentative()).isFalse();
        assertThat(jdbc.queryForObject("SELECT legal_representative_user_id FROM organization", String.class))
                .isEqualTo(nam);
        // the suspension ended with the change; the previous representative keeps a membership without permissions
        assertThat(jdbc.queryForMap("SELECT status, suspension_review_id FROM organization_membership"
                + " WHERE user_id = ?", representative)).containsEntry("status", "ACTIVE")
                .containsEntry("suspension_review_id", null);
        assertThat(myOrganization.execute(representative).myPermissions()).isEmpty();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM organization_audit_event"
                + " WHERE action = 'MEMBER_SUSPENSION_ENDED'", Integer.class)).isEqualTo(1);
    }

    // IllegalArgumentException is the 400 of GlobalExceptionHandler
    @ParameterizedTest
    @NullSource
    @ValueSource(strings = " ")
    void aChangeNamingNoNewRepresentative_isRefused_andLeavesNoReview(String contact) {
        String license = KycDocumentFixtures.insertReadyBusinessLicense(jdbc, representative);

        assertThatThrownBy(() -> representativeChange.execute(new RepresentativeChangeCommand(representative,
                UUID.randomUUID(), "Trần Thị Lan", null, contact, List.of(license))))
                .isInstanceOf(IllegalArgumentException.class);

        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM organization_review"
                + " WHERE kind = 'REPRESENTATIVE_CHANGE'", Integer.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM organization_representative_change", Integer.class))
                .isZero();
    }

    @Test
    void reviewDocuments_areOnlyThoseOnTheReview_andEveryReadIsAudited() {
        String reviewId = jdbc.queryForObject("SELECT review_id FROM organization_review WHERE kind = 'APPLICATION'",
                String.class);
        String documentId = getReview.execute(operatorA, "OPERATOR", reviewId).documentIds().get(0);
        when(fileStore.open(documentId)).thenReturn(new KycFileStore.FileContent("application/pdf", 3,
                new ByteArrayInputStream("pdf".getBytes())));

        KycDocumentFile file = download.execute(operatorA, "OPERATOR", reviewId, documentId);

        assertThat(file.contentType()).isEqualTo("application/pdf");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM kyc_read_audit WHERE resource_id = ?", Integer.class,
                documentId)).isEqualTo(1);
        String other = KycDocumentFixtures.insertReadyBusinessLicense(jdbc, representative);
        assertThatThrownBy(() -> download.execute(operatorA, "OPERATOR", reviewId, other))
                .isInstanceOf(OrganizationNotFoundException.class);

        representativeRequest.execute(publicRequest(TAX_CODE, null));
        String requestReview = jdbc.queryForObject("SELECT review_id FROM organization_representative_request",
                String.class);
        String letter = getReview.execute(operatorA, "OPERATOR", requestReview).documentIds().get(0);
        assertThatThrownBy(() -> download.execute(operatorA, "OPERATOR", requestReview, letter))
                .isInstanceOfSatisfying(KycDocumentConflictException.class,
                        e -> assertThat(e.getReason()).isEqualTo("FILE_NOT_READY"));
        jdbc.update("INSERT INTO processed_file_events (event_id, event_type, file_id, processed_at)"
                + " VALUES (?, 'file.ready', ?, ?)", UUID.randomUUID().toString(), letter, Timestamp.from(SEEDED));
        when(fileStore.open(letter)).thenReturn(new KycFileStore.FileContent("image/png", 3,
                new ByteArrayInputStream("png".getBytes())));
        assertThat(download.execute(operatorA, "OPERATOR", requestReview, letter).fileName())
                .isEqualTo("representative-request-" + letter + ".png");
    }

    @Test
    void membershipInternal_givesTheOrganizationAndThePermissionsInEffect_and404OutsideOne() {
        var membership = membershipInternal.execute(representative);

        assertThat(membership.organizationId()).isEqualTo(organizationId);
        assertThat(membership.organizationName()).isEqualTo("Cty Thu Mua Tay Nguyen");
        assertThat(membership.tradingRole()).isEqualTo("BUYER");
        assertThat(membership.organizationStatus()).isEqualTo("VERIFIED");
        assertThat(membership.permissions()).containsExactly("TRADE", "SIGN", "ADMINISTER");
        assertThat(membership.suspended()).isFalse();
        String outsider = trader("Nguoi ngoai");
        assertThatThrownBy(() -> membershipInternal.execute(outsider))
                .isInstanceOf(OrganizationNotFoundException.class);
    }

    // Task 5: a forged change does not lock the director out for good; only the current representative is suspended.
    @Test
    void changeRejected_endsTheSuspension_andOnlyTheCurrentRepresentativeCanBeSuspended() {
        String nam = trader("Nam");
        approveFully(submit.execute(application(nam, ApplicantCapacity.AUTHORIZED_PERSON,
                Set.of(OrganizationPermission.TRADE))));
        OrganizationApplicationReceipt receipt = representativeChange.execute(new RepresentativeChangeCommand(nam,
                UUID.randomUUID(), "Lê Văn Nam", nam, null,
                List.of(KycDocumentFixtures.insertReadyBusinessLicense(jdbc, nam))));
        String reviewId = jdbc.queryForObject("SELECT review_id FROM organization_representative_change"
                + " WHERE change_id = ?", String.class, receipt.applicationId());
        assertThatThrownBy(() -> suspend.execute(new EmergencySuspensionCommand(operatorA, UUID.randomUUID(),
                organizationId, nam, reviewId, "Không phải người đại diện hiện tại")))
                .isInstanceOfSatisfying(OrganizationReviewConflictException.class,
                        e -> assertThat(e.getReason()).isEqualTo("ORGANIZATION_REVIEW_STATE_CONFLICT"));
        suspend.execute(new EmergencySuspensionCommand(operatorA, UUID.randomUUID(), organizationId, representative,
                reviewId, "Công ty yêu cầu tạm khoá người đại diện cũ"));
        assertThat(myOrganization.execute(representative).myPermissions()).isEmpty();

        propose.execute(new ProposeOrganizationReviewCommand(operatorB, UUID.randomUUID(), reviewId,
                new ReviewProposal(ReviewOutcome.REJECT, proposal(ReviewOutcome.APPROVE).checks(), null,
                        "ĐKKD mới là giả")));

        assertThat(myOrganization.execute(representative).myPermissions())
                .containsExactly("TRADE", "SIGN", "ADMINISTER");
        assertThat(myOrganization.execute(representative).isLegalRepresentative()).isTrue();
    }

    // Review round 2, Task 1: a verified request takes the suspension over, so rejecting the change leaves it. Both
    // ways a request suspends: suspendOrganizationMemberEmergency, and the verification of a notice-link request.
    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void aVerifiedRequest_takesOverASuspensionMadeOnAChange(boolean namesTheMember) {
        String changeReview = changeInReviewBy(trader("Nam"));
        suspendRepresentative(changeReview, "Công ty yêu cầu tạm khoá người đại diện cũ");

        String requestReview = verifiedRequest(namesTheMember);
        if (!namesTheMember) {
            suspendRepresentative(requestReview, "Công văn yêu cầu khoá");
        }
        assertThat(suspensionReview()).isEqualTo(requestReview);
        rejectChange(changeReview);

        assertThat(jdbc.queryForObject("SELECT status FROM organization_membership WHERE user_id = ?", String.class,
                representative)).isEqualTo("SUSPENDED");
        assertThat(myOrganization.execute(representative).myPermissions()).isEmpty();
        assertThat(jdbc.queryForList("SELECT review_id FROM organization_audit_event"
                + " WHERE action = 'MEMBER_SUSPENDED_EMERGENCY' ORDER BY id", String.class))
                .containsExactly(changeReview, requestReview);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM organization_audit_event"
                + " WHERE action = 'MEMBER_SUSPENSION_ENDED'", Integer.class)).isZero();
    }

    @Test
    void aChange_doesNotTakeOverASuspensionMadeOnARequest() {
        String changeReview = changeInReviewBy(trader("Nam"));
        String requestReview = verifiedRequest(false);
        suspendRepresentative(requestReview, "Công văn yêu cầu khoá");

        suspendRepresentative(changeReview, "Công ty yêu cầu tạm khoá người đại diện cũ");
        assertThat(suspensionReview()).isEqualTo(requestReview);
        rejectChange(changeReview);

        assertThat(suspensionReview()).isEqualTo(requestReview);
        assertThat(myOrganization.execute(representative).myPermissions()).isEmpty();
        assertThat(jdbc.queryForList("SELECT review_id FROM organization_audit_event"
                + " WHERE action = 'MEMBER_SUSPENDED_EMERGENCY'", String.class)).containsExactly(requestReview);
    }

    private String changeInReviewBy(String member) {
        approveFully(submit.execute(application(member, ApplicantCapacity.AUTHORIZED_PERSON,
                Set.of(OrganizationPermission.TRADE))));
        OrganizationApplicationReceipt receipt = representativeChange.execute(new RepresentativeChangeCommand(member,
                UUID.randomUUID(), "Lê Văn Nam", member, null,
                List.of(KycDocumentFixtures.insertReadyBusinessLicense(jdbc, member))));
        return jdbc.queryForObject("SELECT review_id FROM organization_representative_change WHERE change_id = ?",
                String.class, receipt.applicationId());
    }

    // namesTheMember: as if the request came from a notice link about the representative
    private String verifiedRequest(boolean namesTheMember) {
        representativeRequest.execute(publicRequest(TAX_CODE, null));
        if (namesTheMember) {
            jdbc.update("UPDATE organization_representative_request SET member_user_id = ?", representative);
        }
        String reviewId = jdbc.queryForObject("SELECT review_id FROM organization_representative_request",
                String.class);
        propose.execute(new ProposeOrganizationReviewCommand(operatorA, UUID.randomUUID(), reviewId,
                proposal(ReviewOutcome.APPROVE)));
        return reviewId;
    }

    private void suspendRepresentative(String reviewId, String reason) {
        suspend.execute(new EmergencySuspensionCommand(operatorA, UUID.randomUUID(), organizationId, representative,
                reviewId, reason));
    }

    private void rejectChange(String reviewId) {
        propose.execute(new ProposeOrganizationReviewCommand(operatorB, UUID.randomUUID(), reviewId,
                new ReviewProposal(ReviewOutcome.REJECT, proposal(ReviewOutcome.APPROVE).checks(), null,
                        "ĐKKD mới là giả")));
    }

    private String suspensionReview() {
        return jdbc.queryForObject("SELECT suspension_review_id FROM organization_membership WHERE user_id = ?",
                String.class, representative);
    }

    // Task 5: a new representative suspended meanwhile cannot take the root position.
    @Test
    void approvingAChangeToASuspendedMember_is409() {
        String nam = trader("Nam");
        approveFully(submit.execute(application(nam, ApplicantCapacity.AUTHORIZED_PERSON,
                Set.of(OrganizationPermission.TRADE))));
        OrganizationApplicationReceipt receipt = representativeChange.execute(new RepresentativeChangeCommand(nam,
                UUID.randomUUID(), "Lê Văn Nam", nam, null,
                List.of(KycDocumentFixtures.insertReadyBusinessLicense(jdbc, nam))));
        String reviewId = jdbc.queryForObject("SELECT review_id FROM organization_representative_change"
                + " WHERE change_id = ?", String.class, receipt.applicationId());
        propose.execute(new ProposeOrganizationReviewCommand(operatorA, UUID.randomUUID(), reviewId,
                proposal(ReviewOutcome.APPROVE)));
        jdbc.update("UPDATE organization_membership SET status = 'SUSPENDED', suspended_at = ?,"
                + " suspension_reason = 'test' WHERE user_id = ?", Timestamp.from(SEEDED), nam);

        assertThatThrownBy(() -> approve.execute(new ApproveOrganizationReviewCommand(operatorB, UUID.randomUUID(),
                reviewId, true, null, null))).isInstanceOf(OrganizationReviewConflictException.class);
        assertThat(jdbc.queryForObject("SELECT legal_representative_user_id FROM organization", String.class))
                .isEqualTo(representative);
    }

    // Task 2 (a): two members submitting a change at once: one 202, one 409.
    @Test
    void twoChangesSubmittedAtOnce_oneIsReceived_theOtherIs409() throws Exception {
        String nam = trader("Nam");
        String mai = trader("Mai");
        for (String member : List.of(nam, mai)) {
            approveFully(submit.execute(application(member, ApplicantCapacity.AUTHORIZED_PERSON,
                    Set.of(OrganizationPermission.TRADE))));
        }
        List<RepresentativeChangeCommand> commands = List.of(
                new RepresentativeChangeCommand(nam, UUID.randomUUID(), "Lê Văn Nam", nam, null,
                        List.of(KycDocumentFixtures.insertReadyBusinessLicense(jdbc, nam))),
                new RepresentativeChangeCommand(mai, UUID.randomUUID(), "Trần Thị Mai", mai, null,
                        List.of(KycDocumentFixtures.insertReadyBusinessLicense(jdbc, mai))));

        ExecutorService threads = Executors.newFixedThreadPool(2);
        List<Future<OrganizationApplicationReceipt>> submits = new ArrayList<>();
        int conflicts = 0;
        try {
            try (Connection holder = dataSource.getConnection()) {
                holder.setAutoCommit(false);
                try (PreparedStatement select = holder.prepareStatement(
                        "SELECT 1 FROM organization WHERE organization_id = ? FOR UPDATE")) {
                    select.setString(1, organizationId);
                    select.executeQuery().close();
                }
                for (RepresentativeChangeCommand command : commands) {
                    submits.add(threads.submit(() -> representativeChange.execute(command)));
                }
                awaitLockWaits(2);
                holder.commit();
            }
            for (Future<OrganizationApplicationReceipt> submitted : submits) {
                try {
                    submitted.get(20, TimeUnit.SECONDS);
                } catch (ExecutionException e) {
                    assertThat(e.getCause()).isInstanceOf(OrganizationApplicationConflictException.class);
                    conflicts++;
                }
            }
        } finally {
            threads.shutdownNow();
        }

        assertThat(conflicts).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM organization_representative_change", Integer.class))
                .isEqualTo(1);
    }

    // Task 4: a request from a notice link suspends the member it names as soon as one OPERATOR verifies it.
    @Test
    void requestFromANoticeLink_suspendsTheMemberAtOnce_andOnlyThatMemberCanBeSuspendedOnIt() throws Exception {
        String employee = trader("Nam");
        approveFully(submit.execute(application(employee, ApplicantCapacity.AUTHORIZED_PERSON,
                Set.of(OrganizationPermission.TRADE, OrganizationPermission.SIGN))));
        String token = JSON.readTree(jdbc.queryForObject("SELECT envelope FROM event_outbox"
                        + " WHERE event_type = 'notification.organization_authority_notice_requested'", String.class))
                .get("payload").get("revokeLinkToken").asText();
        representativeRequest.execute(publicRequest(TAX_CODE, token));
        String reviewId = jdbc.queryForObject("SELECT review_id FROM organization_representative_request",
                String.class);

        propose.execute(new ProposeOrganizationReviewCommand(operatorA, UUID.randomUUID(), reviewId,
                proposal(ReviewOutcome.APPROVE)));

        assertThat(myOrganization.execute(employee).myPermissions()).isEmpty();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM organization_audit_event"
                + " WHERE action = 'MEMBER_SUSPENDED_EMERGENCY' AND review_id = ?", Integer.class, reviewId))
                .isEqualTo(1);
        assertThatThrownBy(() -> suspend.execute(new EmergencySuspensionCommand(operatorA, UUID.randomUUID(),
                organizationId, representative, reviewId, "Nhầm người")))
                .isInstanceOf(OrganizationReviewConflictException.class);
    }

    @Test
    void requestWithoutAToken_suspendsNobodyYet_andAnUnknownTaxCodeCannotBeVerified() {
        String employee = trader("Nam");
        approveFully(submit.execute(application(employee, ApplicantCapacity.AUTHORIZED_PERSON,
                Set.of(OrganizationPermission.SIGN))));
        representativeRequest.execute(publicRequest(TAX_CODE, null));
        representativeRequest.execute(publicRequest("0399999999", null));
        String known = jdbc.queryForObject("SELECT review_id FROM organization_representative_request"
                + " WHERE tax_code = ?", String.class, TAX_CODE);
        String unknown = jdbc.queryForObject("SELECT review_id FROM organization_representative_request"
                + " WHERE tax_code = '0399999999'", String.class);

        propose.execute(new ProposeOrganizationReviewCommand(operatorA, UUID.randomUUID(), known,
                proposal(ReviewOutcome.APPROVE)));
        assertThat(myOrganization.execute(employee).myPermissions()).containsExactly("SIGN");
        assertThatThrownBy(() -> propose.execute(new ProposeOrganizationReviewCommand(operatorA, UUID.randomUUID(),
                unknown, proposal(ReviewOutcome.APPROVE))))
                .isInstanceOfSatisfying(OrganizationReviewConflictException.class,
                        e -> assertThat(e.getReason()).isEqualTo("ORGANIZATION_REVIEW_STATE_CONFLICT"));
        assertThat(jdbc.queryForObject("SELECT stage FROM organization_review WHERE review_id = ?", String.class,
                unknown)).isEqualTo("WAITING_MAKER");
    }

    // Task 3: the evidence of an application stays while it is in review or approved; a rejection frees it.
    @Test
    void aDocumentOnAnApplication_cannotBeDeleted_untilTheApplicationIsRejected() {
        String applicant = trader("Nam");
        OrganizationApplicationReceipt pending = submit.execute(application(applicant,
                ApplicantCapacity.AUTHORIZED_PERSON, Set.of(OrganizationPermission.SIGN)));
        String document = jdbc.queryForObject("SELECT document_id FROM organization_application_document"
                + " WHERE application_id = ? ORDER BY position LIMIT 1", String.class, pending.applicationId());
        assertThatThrownBy(() -> deleteDocument.execute(applicant, document))
                .isInstanceOfSatisfying(KycDocumentConflictException.class,
                        e -> assertThat(e.getReason()).isEqualTo("DOCUMENT_IN_USE"));

        String reviewId = jdbc.queryForObject("SELECT review_id FROM organization_review WHERE application_id = ?",
                String.class, pending.applicationId());
        propose.execute(new ProposeOrganizationReviewCommand(operatorA, UUID.randomUUID(), reviewId,
                new ReviewProposal(ReviewOutcome.REJECT, proposal(ReviewOutcome.APPROVE).checks(), null,
                        "Giấy ủy quyền không có dấu")));
        deleteDocument.execute(applicant, document);
        assertThat(jdbc.queryForObject("SELECT deleted_at FROM kyc_document WHERE document_id = ?", Timestamp.class,
                document)).isNotNull();

        // the representative's approved application keeps its evidence
        String approvedDocument = jdbc.queryForObject("SELECT d.document_id FROM organization_application_document d"
                + " JOIN organization_application a ON a.application_id = d.application_id"
                + " WHERE a.applicant_user_id = ?", String.class, representative);
        assertThatThrownBy(() -> deleteDocument.execute(representative, approvedDocument))
                .isInstanceOfSatisfying(KycDocumentConflictException.class,
                        e -> assertThat(e.getReason()).isEqualTo("DOCUMENT_IN_USE"));
    }

    // Task 11: after VERIFIED a member of a VERIFIED organization still uploads a letter or OTHER, not a registration.
    @Test
    void aVerifiedMember_uploadsALetter_butNotABusinessLicense() {
        jdbc.update("UPDATE user_profiles SET verification_status = 'VERIFIED' WHERE user_id = ?", representative);

        assertThat(upload.execute(kycUpload(representative, KycDocumentType.AUTHORIZATION_LETTER)).documentId())
                .isNotNull();
        assertThat(upload.execute(kycUpload(representative, KycDocumentType.OTHER)).documentId()).isNotNull();
        assertThatThrownBy(() -> upload.execute(kycUpload(representative, KycDocumentType.BUSINESS_LICENSE)))
                .isInstanceOfSatisfying(KycDocumentConflictException.class,
                        e -> assertThat(e.getReason()).isEqualTo("PROFILE_VERIFIED"));
        String outsider = trader("Nguoi ngoai");
        jdbc.update("UPDATE user_profiles SET verification_status = 'VERIFIED' WHERE user_id = ?", outsider);
        assertThatThrownBy(() -> upload.execute(kycUpload(outsider, KycDocumentType.AUTHORIZATION_LETTER)))
                .isInstanceOf(KycDocumentConflictException.class);
    }

    // #1188, open-in-view: the membership read before the file is stored must not answer the check after it.
    @Test
    void aMemberRemovedWhileTheirLetterIsStored_recordsNoDocument() {
        jdbc.update("UPDATE user_profiles SET verification_status = 'VERIFIED' WHERE user_id = ?", representative);
        int before = documentsOf(representative);
        when(fileStore.store(anyString(), anyString(), anyString(), anyLong(), any())).thenAnswer(inv -> {
            jdbc.update("DELETE FROM organization_membership WHERE user_id = ?", representative);
            return new KycFileStore.StoredFile(UUID.randomUUID().toString(), "PROCESSING");
        });
        KycDocumentUpload letter = kycUpload(representative, KycDocumentType.AUTHORIZATION_LETTER);

        inOneSessionLikeAWebRequest(() -> assertThatThrownBy(() -> upload.execute(letter))
                .isInstanceOfSatisfying(KycDocumentConflictException.class,
                        e -> assertThat(e.getReason()).isEqualTo("PROFILE_VERIFIED")));

        verify(fileStore).store(representative, letter.idempotencyKey(), "application/pdf", 3, letter.body());
        assertThat(documentsOf(representative)).isEqualTo(before);
    }

    // #1188: ADMINISTER is checked on the membership as it is once the organization lock is held.
    @Test
    void aMemberSuspendedWhileWaitingForTheOrganization_submitsNoChange() throws Exception {
        RepresentativeChangeCommand command = new RepresentativeChangeCommand(representative, UUID.randomUUID(),
                "Lê Văn Nam", null, "nam@example.test",
                List.of(KycDocumentFixtures.insertReadyBusinessLicense(jdbc, representative)));
        ExecutorService thread = Executors.newSingleThreadExecutor();
        try (Connection other = dataSource.getConnection()) {
            other.setAutoCommit(false);
            try (PreparedStatement lock = other.prepareStatement(
                    "SELECT 1 FROM organization WHERE organization_id = ? FOR UPDATE")) {
                lock.setString(1, organizationId);
                lock.executeQuery().close();
            }
            Future<?> submitted = thread.submit(() -> representativeChange.execute(command));
            awaitLockWaits(1);
            try (PreparedStatement suspension = other.prepareStatement(
                    "UPDATE organization_membership SET status = 'SUSPENDED' WHERE user_id = ?")) {
                suspension.setString(1, representative);
                suspension.executeUpdate();
            }
            other.commit();

            assertThatThrownBy(() -> submitted.get(30, TimeUnit.SECONDS)).isInstanceOf(ExecutionException.class)
                    .hasCauseInstanceOf(OrganizationPermissionDeniedException.class);
        } finally {
            thread.shutdownNow();
        }
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM organization_representative_change", Integer.class))
                .isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM organization_review WHERE kind = 'REPRESENTATIVE_CHANGE'",
                Integer.class)).isZero();
    }

    private int documentsOf(String userId) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM kyc_document WHERE user_id = ?", Integer.class, userId);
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

    private static KycDocumentUpload kycUpload(String userId, KycDocumentType type) {
        return new KycDocumentUpload(userId, type, UUID.randomUUID().toString(), "application/pdf", 3,
                new ByteArrayInputStream("pdf".getBytes()));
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

    private RepresentativeRequestCommand publicRequest(String taxCode, String token) {
        return new RepresentativeRequestCommand(taxCode, "Nguyễn Văn Hùng", "hung@example.test",
                "REVOKE_AUTHORIZATION", "Nam", token,
                new RepresentativeRequestCommand.UploadedFile("application/pdf", 3,
                        new ByteArrayInputStream("pdf".getBytes())),
                new RepresentativeRequestCommand.UploadedFile("image/png", 3,
                        new ByteArrayInputStream("png".getBytes())));
    }

    private void approveFully(OrganizationApplicationReceipt receipt) {
        String reviewId = jdbc.queryForObject("SELECT review_id FROM organization_review WHERE application_id = ?",
                String.class, receipt.applicationId());
        propose.execute(new ProposeOrganizationReviewCommand(operatorA, UUID.randomUUID(), reviewId,
                proposal(ReviewOutcome.APPROVE)));
        approve.execute(new ApproveOrganizationReviewCommand(operatorB, UUID.randomUUID(), reviewId, true, null,
                null));
    }

    private SubmitOrganizationApplicationCommand application(String userId, ApplicantCapacity capacity,
                                                             Set<OrganizationPermission> permissions) {
        boolean authorized = capacity == ApplicantCapacity.AUTHORIZED_PERSON;
        return new SubmitOrganizationApplicationCommand(userId, UUID.randomUUID(), TAX_CODE,
                OrganizationType.ENTERPRISE, TradingRole.BUYER, capacity,
                authorized ? List.of(KycDocumentFixtures.insertReadyBusinessLicense(jdbc, userId),
                        KycDocumentFixtures.insertReadyAuthorizationLetter(jdbc, userId))
                        : List.of(KycDocumentFixtures.insertReadyBusinessLicense(jdbc, userId)), true,
                authorized ? "Nguyễn Văn Hùng" : null, authorized ? "giamdoc@example.test" : null, permissions,
                authorized ? LocalDate.now(ZoneId.of("Asia/Ho_Chi_Minh")).plusMonths(6) : null, "VCB",
                "0011234567", true);
    }

    private static ReviewProposal proposal(ReviewOutcome outcome) {
        return new ReviewProposal(outcome, List.of(new ReviewCheck(ReviewCheckSubject.LEGAL_REPRESENTATIVE,
                "ĐKKD bản gốc", ReviewCheckResult.MATCH, Instant.parse("2026-12-20T02:00:00Z"))), null, null);
    }

    private String trader(String name) {
        String id = UUID.randomUUID().toString();
        UserProfile profile = UserProfile.create(new UserId(id), name, Role.BUYER,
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
