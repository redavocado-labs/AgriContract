package com.agricontract.user.application.usecase;

import com.agricontract.user.application.dto.ApproveOrganizationReviewCommand;
import com.agricontract.user.application.dto.EmergencySuspensionCommand;
import com.agricontract.user.application.dto.KycDocumentFile;
import com.agricontract.user.application.dto.OrganizationApplicationReceipt;
import com.agricontract.user.application.dto.OrganizationReviewResponse;
import com.agricontract.user.application.dto.ProposeOrganizationReviewCommand;
import com.agricontract.user.application.dto.RepresentativeChangeCommand;
import com.agricontract.user.application.dto.RepresentativeRequestCommand;
import com.agricontract.user.application.dto.SubmitOrganizationApplicationCommand;
import com.agricontract.user.application.port.IdentityAccounts;
import com.agricontract.user.application.port.KycFileStore;
import com.agricontract.user.application.port.LockedStaffDenylist;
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

import java.io.ByteArrayInputStream;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Set;
import java.util.UUID;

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
    @Autowired private JdbcTemplate jdbc;

    private String operatorA;
    private String operatorB;
    private String representative;
    private String organizationId;

    @BeforeEach
    void setUp() {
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
                List.of(KycDocumentFixtures.insertReadyBusinessLicense(jdbc, userId)), true,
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
