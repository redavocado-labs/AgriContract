package com.agricontract.user.application.usecase;

import com.agricontract.user.application.dto.AccountRecoveryRequestResponse;
import com.agricontract.user.application.dto.AccountRecoverySubmission;
import com.agricontract.user.application.dto.DecideAccountRecoveryCommand;
import com.agricontract.user.application.dto.RecoveryTicketResponse;
import com.agricontract.user.application.dto.UpdateMyProfileCommand;
import com.agricontract.user.application.exception.IdentityProviderUnavailableException;
import com.agricontract.user.application.port.IdentityAccounts;
import com.agricontract.user.application.port.KycFileStore;
import com.agricontract.user.application.port.OtpSmsSender;
import com.agricontract.user.application.port.VerificationEmailSender;
import com.agricontract.user.domain.exception.AccountRecoveryConflictException;
import com.agricontract.user.domain.exception.AccountRecoveryNotFoundException;
import com.agricontract.user.domain.exception.EmailAlreadyClaimedException;
import com.agricontract.user.domain.exception.KycDocumentConflictException;
import com.agricontract.user.domain.exception.PhoneVerificationConflictException;
import com.agricontract.user.domain.exception.RecoveryCodeRejectedException;
import com.agricontract.user.domain.model.UserProfile;
import com.agricontract.user.domain.model.vo.AccountRecoveryStatus;
import com.agricontract.user.domain.model.vo.ContactInfo;
import com.agricontract.user.domain.model.vo.Role;
import com.agricontract.user.domain.model.vo.UserId;
import com.agricontract.user.domain.repository.ProcessedFileEventRepository;
import com.agricontract.user.domain.repository.UserProfileRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.io.ByteArrayInputStream;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.after;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Both ways to recover an account against real MySQL (#876, design §14, D141, D171); Keycloak and files are mocks. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
@Testcontainers(disabledWithoutDocker = true)
class AccountRecoveryIntegrationTest {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final Instant SEEDED = Instant.parse("2026-12-01T00:00:00Z");
    private static final String OPERATOR = "0e66c774-e2dd-42fb-9d4c-d8e4a2d20250";
    private static final String OLD_EMAIL = "old@example.com";
    private static final String NEW_EMAIL = "new@example.com";
    private static final String OLD_PHONE = "84912345678";
    private static final String NEW_PHONE = "84987654321";

    @Container
    @ServiceConnection
    static MySQLContainer<?> mysql = new MySQLContainer<>("mysql:8.0");

    @MockBean private IdentityAccounts identityAccounts;
    @MockBean private OtpSmsSender sms;
    @MockBean private VerificationEmailSender mail;
    @MockBean private KycFileStore fileStore;

    @Autowired private StartPhoneRecoveryUseCase start;
    @Autowired private ConfirmPhoneRecoveryUseCase confirmPhone;
    @Autowired private ConfirmRecoveryEmailUseCase confirmEmail;
    @Autowired private SubmitAccountRecoveryRequestUseCase submit;
    @Autowired private DecideAccountRecoveryRequestUseCase decide;
    @Autowired private ObjectAccountRecoveryUseCase object;
    @Autowired private CompleteDueAccountRecoveriesUseCase completeDue;
    @Autowired private GetInternalUserInfoUseCase internalInfo;
    @Autowired private UpdateMyProfileUseCase updateProfile;
    @Autowired private UserProfileRepository profiles;
    @Autowired private ProcessedFileEventRepository fileEvents;
    @Autowired private TransactionTemplate transactions;
    @Autowired private JdbcTemplate jdbc;

    private String owner;

    @BeforeEach
    void setUp() {
        for (String table : List.of("account_recovery_decision", "account_recovery_request",
                "recovery_email_ticket", "phone_recovery_challenge", "idempotency_record", "event_outbox",
                "user_profiles")) {
            jdbc.update("DELETE FROM " + table);
        }
        profiles.save(UserProfile.createStaff(new UserId(OPERATOR), "Van hanh", Role.OPERATOR, "op@example.test",
                OPERATOR, SEEDED));
        owner = trader(OLD_EMAIL, OLD_PHONE);
        when(fileStore.store(anyString(), anyString(), anyString(), anyLong(), any()))
                .thenAnswer(call -> new KycFileStore.StoredFile(UUID.randomUUID().toString(), "PROCESSING"));
    }

    // --- by the verified phone ---

    @Test
    void phoneRecovery_movesTheAccountToTheNewEmail_andTellsTheOldOne() throws Exception {
        RecoveryTicketResponse ticket = confirmPhone.execute(OLD_PHONE, smsCode(), NEW_EMAIL);
        String code = mailCode();
        assertThat(profile(owner).getVerifiedEmail()).isEqualTo(OLD_EMAIL);

        confirmEmail.execute(ticket.ticketId(), code);

        UserProfile account = profile(owner);
        assertThat(account.getContactInfo().email()).isEqualTo(NEW_EMAIL);
        assertThat(account.getVerifiedEmail()).isEqualTo(NEW_EMAIL);
        assertThat(account.getVerifiedPhone()).isEqualTo(OLD_PHONE);
        verify(identityAccounts).changeEmail(owner, NEW_EMAIL);
        JsonNode notice = notices("RECOVERED_BY_PHONE").get(0);
        assertThat(notice.get("recipients")).hasSize(1);
        assertThat(notice.get("recipients").get(0).get("email").asText()).isEqualTo(OLD_EMAIL);
        assertThatThrownBy(() -> confirmEmail.execute(ticket.ticketId(), code))
                .isInstanceOf(RecoveryCodeRejectedException.class);
    }

    @Test
    void unknownPhone_isAcceptedSilently_andItsCodeFailsLikeAWrongOne() {
        start.execute(NEW_PHONE);

        verify(sms, after(700).never()).send(anyString(), anyString(), anyString(), anyString(), any(), any());
        assertThatThrownBy(() -> confirmPhone.execute(NEW_PHONE, "123456", NEW_EMAIL))
                .isInstanceOf(RecoveryCodeRejectedException.class);
    }

    @Test
    void wrongSmsCodes_useUpTheChallenge() {
        String code = smsCode();
        for (int i = 0; i < 5; i++) {
            assertThatThrownBy(() -> confirmPhone.execute(OLD_PHONE, other(code), NEW_EMAIL))
                    .isInstanceOf(RecoveryCodeRejectedException.class);
        }
        assertThatThrownBy(() -> confirmPhone.execute(OLD_PHONE, code, NEW_EMAIL))
                .isInstanceOf(RecoveryCodeRejectedException.class);
        verify(mail, never()).send(anyString(), anyString(), anyString(), anyString(), any());
    }

    @Test
    void newEmailOfAnotherAccount_isRefused_andTheSmsCodeStaysUsable() {
        trader(NEW_EMAIL, NEW_PHONE);
        String code = smsCode();

        assertThatThrownBy(() -> confirmPhone.execute(OLD_PHONE, code, NEW_EMAIL))
                .isInstanceOf(EmailAlreadyClaimedException.class);
        assertThat(confirmPhone.execute(OLD_PHONE, code, "free@example.com").ticketId()).isNotNull();
    }

    @Test
    void keycloakDown_changesNothing_andTheTicketStillWorks() throws Exception {
        RecoveryTicketResponse ticket = confirmPhone.execute(OLD_PHONE, smsCode(), NEW_EMAIL);
        String code = mailCode();
        doThrow(new IdentityProviderUnavailableException("down", null)).when(identityAccounts)
                .changeEmail(owner, NEW_EMAIL);

        assertThatThrownBy(() -> confirmEmail.execute(ticket.ticketId(), code))
                .isInstanceOf(IdentityProviderUnavailableException.class);
        assertThat(profile(owner).getVerifiedEmail()).isEqualTo(OLD_EMAIL);
        assertThat(notices("RECOVERED_BY_PHONE")).isEmpty();

        doNothing().when(identityAccounts).changeEmail(owner, NEW_EMAIL);
        confirmEmail.execute(ticket.ticketId(), code);
        assertThat(profile(owner).getVerifiedEmail()).isEqualTo(NEW_EMAIL);
    }

    // --- by identity papers ---

    @Test
    void approvedRequest_waits_blocksSigning_thenReplacesBothContacts() throws Exception {
        String requestId = scannedRequest(OLD_EMAIL, NEW_EMAIL, NEW_PHONE);
        assertThat(internalInfo.execute(owner).recoveryPending()).isFalse();

        AccountRecoveryRequestResponse waiting = approve(requestId);

        assertThat(waiting.status()).isEqualTo(AccountRecoveryStatus.WAITING);
        assertThat(waiting.waitUntil()).isAfter(Instant.now().plusSeconds(86_400));
        assertThat(internalInfo.execute(owner).recoveryPending()).isTrue();
        assertThat(completeDue.execute()).isZero();
        assertThat(profile(owner).getVerifiedEmail()).isEqualTo(OLD_EMAIL);

        waitIsOver(requestId);
        assertThat(completeDue.execute()).isEqualTo(1);

        UserProfile account = profile(owner);
        assertThat(account.getVerifiedEmail()).isEqualTo(NEW_EMAIL);
        assertThat(account.getVerifiedPhone()).isEqualTo(NEW_PHONE);
        assertThat(account.getContactInfo().phone()).isEqualTo(NEW_PHONE);
        assertThat(internalInfo.execute(owner).recoveryPending()).isFalse();
        verify(identityAccounts).changeEmail(owner, NEW_EMAIL);
        assertThat(notices("COMPLETED").get(0).get("recipients").get(0).get("email").asText()).isEqualTo(OLD_EMAIL);
        assertThat(completeDue.execute()).isZero();
    }

    @Test
    void hijack_isStoppedByNotMe_andRejected() throws Exception {
        String requestId = scannedRequest(OLD_PHONE, "thief@example.com", NEW_PHONE);
        approve(requestId);
        String token = notices("REQUESTED").get(0).get("objectionLinkToken").asText();
        assertThatThrownBy(() -> object.execute(requestId, "x".repeat(43)))
                .isInstanceOf(AccountRecoveryNotFoundException.class);

        object.execute(requestId, token);
        object.execute(requestId, token);

        assertThat(notices("STOPPED")).hasSize(1);
        assertThat(internalInfo.execute(owner).recoveryPending()).isTrue();
        waitIsOver(requestId);
        assertThat(completeDue.execute()).isZero();

        assertThat(decide(requestId, false).status()).isEqualTo(AccountRecoveryStatus.REJECTED);
        assertThat(internalInfo.execute(owner).recoveryPending()).isFalse();
        assertThat(profile(owner).getVerifiedEmail()).isEqualTo(OLD_EMAIL);
        verify(identityAccounts, never()).changeEmail(anyString(), anyString());
        assertThatThrownBy(() -> object.execute(requestId, token)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void approvalAfterAnObjection_completesAtOnce_andEveryDecisionIsKept() throws Exception {
        String requestId = scannedRequest(OLD_EMAIL, NEW_EMAIL, NEW_PHONE);
        approve(requestId);
        object.execute(requestId, notices("REQUESTED").get(0).get("objectionLinkToken").asText());

        assertThat(approve(requestId).status()).isEqualTo(AccountRecoveryStatus.COMPLETED);

        assertThat(profile(owner).getVerifiedPhone()).isEqualTo(NEW_PHONE);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM account_recovery_decision WHERE request_id = ?",
                Integer.class, requestId)).isEqualTo(2);
    }

    @Test
    void approval_needsEveryFileScannedClean() {
        String requestId = request(OLD_EMAIL, NEW_EMAIL, NEW_PHONE);
        assertThatThrownBy(() -> approve(requestId)).isInstanceOf(KycDocumentConflictException.class)
                .extracting("reason").isEqualTo(KycDocumentConflictException.FILE_NOT_READY);

        scan(requestId, "file.failed");
        assertThatThrownBy(() -> approve(requestId)).isInstanceOf(KycDocumentConflictException.class)
                .extracting("reason").isEqualTo(KycDocumentConflictException.FILE_REJECTED);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM account_recovery_decision", Integer.class)).isZero();
        assertThat(decide(requestId, false).status()).isEqualTo(AccountRecoveryStatus.REJECTED);
    }

    @Test
    void unmatchedRequest_isKept_butCanOnlyBeRejected() {
        String requestId = scannedRequest("nobody@example.com", NEW_EMAIL, NEW_PHONE);

        assertThatThrownBy(() -> approve(requestId)).isInstanceOf(AccountRecoveryConflictException.class)
                .extracting("reason").isEqualTo(AccountRecoveryConflictException.ACCOUNT_NOT_MATCHED);
        AccountRecoveryRequestResponse rejected = decide(requestId, false);
        assertThat(rejected.userId()).isNull();
        assertThat(rejected.status()).isEqualTo(AccountRecoveryStatus.REJECTED);
    }

    @Test
    void secondRequestOfTheSameAccount_cannotWaitToo() {
        approve(scannedRequest(OLD_EMAIL, NEW_EMAIL, NEW_PHONE));
        String second = scannedRequest(OLD_EMAIL, "other@example.com", "84911111111");

        assertThatThrownBy(() -> approve(second)).isInstanceOf(AccountRecoveryConflictException.class)
                .extracting("reason").isEqualTo(AccountRecoveryConflictException.ALREADY_PENDING);
    }

    @Test
    void repeatedDecision_isReplayed_withoutASecondNotice() throws Exception {
        String requestId = scannedRequest(OLD_EMAIL, NEW_EMAIL, NEW_PHONE);
        DecideAccountRecoveryCommand command = new DecideAccountRecoveryCommand(OPERATOR, UUID.randomUUID(),
                requestId, true, "Papers match the account");

        AccountRecoveryRequestResponse first = decide.execute(command);

        assertThat(decide.execute(command)).isEqualTo(first);
        assertThat(notices("REQUESTED")).hasSize(1);
    }

    @Test
    void contactsTakenDuringTheWait_goBackToAnOperator() {
        String requestId = scannedRequest(OLD_EMAIL, NEW_EMAIL, NEW_PHONE);
        approve(requestId);
        trader("someone@example.com", NEW_PHONE);
        waitIsOver(requestId);

        assertThat(completeDue.execute()).isZero();

        assertThat(status(requestId)).isEqualTo("OBJECTED");
        assertThat(profile(owner).getVerifiedEmail()).isEqualTo(OLD_EMAIL);
    }

    @Test
    void keycloakDownAtTheEndOfTheWait_isRetriedByTheNextRun() {
        String requestId = scannedRequest(OLD_EMAIL, NEW_EMAIL, NEW_PHONE);
        approve(requestId);
        waitIsOver(requestId);
        doThrow(new IdentityProviderUnavailableException("down", null)).when(identityAccounts)
                .changeEmail(owner, NEW_EMAIL);

        assertThat(completeDue.execute()).isZero();
        assertThat(status(requestId)).isEqualTo("WAITING");

        doNothing().when(identityAccounts).changeEmail(owner, NEW_EMAIL);
        assertThat(completeDue.execute()).isEqualTo(1);
    }

    @Test
    void aVerifiedPhone_cannotChangeOnTheProfilePage() {
        assertThatThrownBy(() -> updateProfile.execute(new UpdateMyProfileCommand(owner, UUID.randomUUID(),
                NEW_PHONE, null, null, null))).isInstanceOf(PhoneVerificationConflictException.class);
        updateProfile.execute(new UpdateMyProfileCommand(owner, UUID.randomUUID(), "0912 345 678", null, null,
                "Ca phe"));
        assertThat(profile(owner).getContactInfo().phone()).isEqualTo(OLD_PHONE);
    }

    // --- helpers ---

    private String trader(String email, String phone) {
        String id = UUID.randomUUID().toString();
        UserProfile profile = UserProfile.create(new UserId(id), "HTX Ca Phe", Role.SELLER,
                new ContactInfo(email, phone, null));
        profile.markEmailVerified(email, SEEDED);
        profile.markPhoneVerified(phone, SEEDED);
        profiles.save(profile);
        return id;
    }

    private UserProfile profile(String userId) {
        return profiles.findById(new UserId(userId)).orElseThrow();
    }

    private String smsCode() {
        clearInvocations(sms);
        start.execute(OLD_PHONE);
        ArgumentCaptor<String> code = ArgumentCaptor.forClass(String.class);
        verify(sms, timeout(5000)).send(anyString(), eq(owner), eq(OLD_PHONE), code.capture(), any(),
                eq(OtpSmsSender.Purpose.RECOVER_ACCOUNT));
        return code.getValue();
    }

    private String mailCode() {
        ArgumentCaptor<String> code = ArgumentCaptor.forClass(String.class);
        verify(mail).send(anyString(), eq(owner), eq(NEW_EMAIL), code.capture(), any());
        return code.getValue();
    }

    private static String other(String code) {
        return code.equals("000000") ? "111111" : "000000";
    }

    private String request(String emailOrPhone, String newEmail, String newPhone) {
        List<String> before = requestIds();
        submit.execute(new AccountRecoverySubmission(emailOrPhone, "Tran Thi Lan", "012345678901", newEmail, newPhone,
                new AccountRecoverySubmission.UploadedFile("image/png", 3, new ByteArrayInputStream(new byte[3])),
                null));
        return requestIds().stream().filter(id -> !before.contains(id)).findFirst().orElseThrow();
    }

    private String scannedRequest(String emailOrPhone, String newEmail, String newPhone) {
        String requestId = request(emailOrPhone, newEmail, newPhone);
        scan(requestId, "file.ready");
        return requestId;
    }

    private void scan(String requestId, String eventType) {
        String fileId = jdbc.queryForObject("SELECT id_document_file_id FROM account_recovery_request"
                + " WHERE request_id = ?", String.class, requestId);
        transactions.executeWithoutResult(tx -> fileEvents.record(UUID.randomUUID().toString(), eventType, fileId,
                eventType.equals("file.failed") ? "INFECTED" : null));
    }

    private List<String> requestIds() {
        return jdbc.queryForList("SELECT request_id FROM account_recovery_request", String.class);
    }

    private String status(String requestId) {
        return jdbc.queryForObject("SELECT status FROM account_recovery_request WHERE request_id = ?", String.class,
                requestId);
    }

    private AccountRecoveryRequestResponse approve(String requestId) {
        return decide(requestId, true);
    }

    private AccountRecoveryRequestResponse decide(String requestId, boolean approve) {
        return decide.execute(new DecideAccountRecoveryCommand(OPERATOR, UUID.randomUUID(), requestId, approve,
                "Called the old phone, nobody answered"));
    }

    private void waitIsOver(String requestId) {
        jdbc.update("UPDATE account_recovery_request SET wait_until = '2026-01-01' WHERE request_id = ?", requestId);
    }

    private List<JsonNode> notices(String stage) throws Exception {
        List<JsonNode> found = new java.util.ArrayList<>();
        for (String envelope : jdbc.queryForList("SELECT CAST(envelope AS CHAR) FROM event_outbox WHERE event_type ="
                + " 'notification.account_recovery_notice_requested' ORDER BY id", String.class)) {
            JsonNode payload = JSON.readTree(envelope).get("payload");
            if (payload.get("stage").asText().equals(stage)) {
                found.add(payload);
            }
        }
        return found;
    }
}
