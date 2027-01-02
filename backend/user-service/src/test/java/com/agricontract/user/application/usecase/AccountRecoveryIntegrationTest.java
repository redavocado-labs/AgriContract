package com.agricontract.user.application.usecase;

import com.agricontract.user.application.dto.AccountRecoveryDetailResponse;
import com.agricontract.user.application.dto.AccountRecoveryRequestResponse;
import com.agricontract.user.application.dto.AccountRecoverySubmission;
import com.agricontract.user.application.dto.DecideAccountRecoveryCommand;
import com.agricontract.user.application.dto.RecoveryTicketResponse;
import com.agricontract.user.application.dto.UpdateMyProfileCommand;
import com.agricontract.user.application.exception.IdentityAccountExistsException;
import com.agricontract.user.application.exception.IdentityProviderUnavailableException;
import com.agricontract.user.application.exception.VerificationEmailNotSentException;
import com.agricontract.user.application.exception.VerificationSmsNotSentException;
import com.agricontract.user.application.port.IdentityAccounts;
import com.agricontract.user.application.port.KycFileStore;
import com.agricontract.user.application.port.OtpSmsSender;
import com.agricontract.user.application.port.VerificationEmailSender;
import com.agricontract.user.domain.exception.AccountRecoveryConflictException;
import com.agricontract.user.domain.exception.AccountRecoveryNotFoundException;
import com.agricontract.user.domain.exception.EmailAlreadyClaimedException;
import com.agricontract.user.domain.exception.KycDocumentConflictException;
import com.agricontract.user.domain.exception.PhoneAlreadyClaimedException;
import com.agricontract.user.domain.exception.PhoneVerificationConflictException;
import com.agricontract.user.domain.exception.RecoveryCodeRejectedException;
import com.agricontract.user.domain.exception.RecoveryContactsNotVerifiedException;
import com.agricontract.user.domain.model.UserProfile;
import com.agricontract.user.domain.model.vo.AccountRecoveryStatus;
import com.agricontract.user.domain.model.vo.ContactInfo;
import com.agricontract.user.domain.model.vo.RecoveryDocumentType;
import com.agricontract.user.domain.model.vo.Role;
import com.agricontract.user.domain.model.vo.SystemCloseReason;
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
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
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
    @Autowired private SendPhoneRecoveryCodesUseCase sendCodes;
    @Autowired private ConfirmPhoneRecoveryUseCase confirmPhone;
    @Autowired private ConfirmRecoveryEmailUseCase confirmEmail;
    @Autowired private StartRecoveryContactsUseCase startContacts;
    @Autowired private ConfirmRecoveryContactsUseCase confirmContacts;
    @Autowired private PurgeRecoveryLeftoversUseCase purgeLeftovers;
    @Autowired private GetAccountRecoveryRequestUseCase detail;
    @Autowired private DownloadAccountRecoveryDocumentUseCase download;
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
                "recovery_email_ticket", "phone_recovery_start", "phone_recovery_challenge", "recovery_contact_ticket",
                "recovery_sms_count", "kyc_read_audit", "idempotency_record", "event_outbox",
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
        verify(identityAccounts).moveLogin(owner, NEW_EMAIL);
        JsonNode notice = notices("RECOVERED_BY_PHONE").get(0);
        assertThat(notice.get("recipients")).hasSize(1);
        assertThat(notice.get("recipients").get(0).get("email").asText()).isEqualTo(OLD_EMAIL);
        assertThatThrownBy(() -> confirmEmail.execute(ticket.ticketId(), code))
                .isInstanceOf(RecoveryCodeRejectedException.class);
    }

    @Test
    void unknownPhone_isAcceptedSilently_andItsCodeFailsLikeAWrongOne() {
        start.execute(NEW_PHONE);
        sendCodes.execute();

        assertNoSms();
        assertThat(waitingStarts()).isZero();
        assertThatThrownBy(() -> confirmPhone.execute(NEW_PHONE, "123456", NEW_EMAIL))
                .isInstanceOf(RecoveryCodeRejectedException.class);
    }

    @Test
    void theStep_onlyKeepsThePhone_andTheJobTextsTheCodeOnce() {
        start.execute(OLD_PHONE);
        start.execute(NEW_PHONE);
        start.execute(OLD_PHONE);

        assertNoSms();
        assertThat(waitingStarts()).isEqualTo(3);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM phone_recovery_challenge", Integer.class)).isZero();

        sendCodes.execute();
        sendCodes.execute();

        verify(sms).send(anyString(), eq(owner), eq(OLD_PHONE), anyString(), any(),
                eq(OtpSmsSender.Purpose.RECOVER_ACCOUNT));
        assertThat(waitingStarts()).isZero();
    }

    @Test
    void aFailedSms_doesNotHoldUpTheNextPhone() {
        String other = trader("other@example.com", NEW_PHONE);
        doThrow(new VerificationSmsNotSentException("down", null)).when(sms)
                .send(anyString(), eq(owner), anyString(), anyString(), any(), any());
        start.execute(OLD_PHONE);
        start.execute(NEW_PHONE);

        sendCodes.execute();

        verify(sms).send(anyString(), eq(other), eq(NEW_PHONE), anyString(), any(), any());
        assertThat(waitingStarts()).isZero();
        doNothing().when(sms).send(anyString(), anyString(), anyString(), anyString(), any(), any());
        assertThat(smsCode()).isNotNull();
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
                .moveLogin(owner, NEW_EMAIL);

        assertThatThrownBy(() -> confirmEmail.execute(ticket.ticketId(), code))
                .isInstanceOf(IdentityProviderUnavailableException.class);
        assertThat(profile(owner).getVerifiedEmail()).isEqualTo(OLD_EMAIL);
        assertThat(notices("RECOVERED_BY_PHONE")).isEmpty();

        doNothing().when(identityAccounts).moveLogin(owner, NEW_EMAIL);
        confirmEmail.execute(ticket.ticketId(), code);
        assertThat(profile(owner).getVerifiedEmail()).isEqualTo(NEW_EMAIL);
    }

    @Test
    void phoneRecovery_closesEveryOpenPapersRequest_soTheDueJobCannotReplaceTheNewContacts() throws Exception {
        String waiting = scannedRequest(OLD_EMAIL, "thief@example.com", NEW_PHONE);
        approve(waiting);
        String submitted = scannedRequest(OLD_EMAIL, "thief2@example.com", "84911111111");
        assertThat(internalInfo.execute(owner).recoveryPending()).isTrue();
        RecoveryTicketResponse ticket = confirmPhone.execute(OLD_PHONE, smsCode(), NEW_EMAIL);

        confirmEmail.execute(ticket.ticketId(), mailCode());

        for (String requestId : List.of(waiting, submitted)) {
            AccountRecoveryDetailResponse closed = detail.execute(OPERATOR, "OPERATOR", requestId);
            assertThat(closed.status()).isEqualTo(AccountRecoveryStatus.REJECTED);
            assertThat(closed.systemCloseReason()).isEqualTo(SystemCloseReason.RECOVERED_BY_PHONE);
            assertThat(decidedBy(requestId)).isNull();
            assertThat(closed.oldPhone()).isEqualTo(OLD_PHONE);
        }
        assertThat(internalInfo.execute(owner).recoveryPending()).isFalse();
        assertThat(results()).isEmpty();

        waitIsOver(waiting);
        assertThat(completeDue.execute()).isZero();
        assertThat(profile(owner).getVerifiedEmail()).isEqualTo(NEW_EMAIL);
        assertThat(profile(owner).getVerifiedPhone()).isEqualTo(OLD_PHONE);
        assertThatThrownBy(() -> approve(waiting)).isInstanceOf(AccountRecoveryConflictException.class);
    }

    @Test
    void phoneRecovery_closesAnObjectedRequest() throws Exception {
        String requestId = scannedRequest(OLD_EMAIL, "thief@example.com", NEW_PHONE);
        approve(requestId);
        object.execute(requestId, notices("REQUESTED").get(0).get("objectionLinkToken").asText());
        RecoveryTicketResponse ticket = confirmPhone.execute(OLD_PHONE, smsCode(), NEW_EMAIL);

        confirmEmail.execute(ticket.ticketId(), mailCode());

        assertThat(status(requestId)).isEqualTo("REJECTED");
        assertThat(internalInfo.execute(owner).recoveryPending()).isFalse();
    }

    @Test
    void aFailedPhoneRecovery_leavesThePapersRequestOpen() {
        String requestId = scannedRequest(OLD_EMAIL, "other@example.com", NEW_PHONE);
        approve(requestId);
        RecoveryTicketResponse ticket = confirmPhone.execute(OLD_PHONE, smsCode(), NEW_EMAIL);
        String code = mailCode();

        assertThatThrownBy(() -> confirmEmail.execute(ticket.ticketId(), other(code)))
                .isInstanceOf(RecoveryCodeRejectedException.class);
        assertThat(status(requestId)).isEqualTo("WAITING");

        doThrow(new IdentityProviderUnavailableException("down", null)).when(identityAccounts)
                .moveLogin(owner, NEW_EMAIL);
        assertThatThrownBy(() -> confirmEmail.execute(ticket.ticketId(), code))
                .isInstanceOf(IdentityProviderUnavailableException.class);
        assertThat(status(requestId)).isEqualTo("WAITING");
    }

    @Test
    void phoneRecovery_sendsFiveCodesADay_evenAfterACodeIsUsed_andTheLastOneStaysUsable() {
        confirmPhone.execute(OLD_PHONE, smsCode(), NEW_EMAIL); // uses the first code up
        String last = null;
        for (int i = 2; i <= 5; i++) {
            last = smsCode();
            cooldownIsOver();
        }
        clearInvocations(sms);

        start.execute(OLD_PHONE);
        sendCodes.execute();

        assertNoSms();
        assertThat(confirmPhone.execute(OLD_PHONE, last, NEW_EMAIL).ticketId()).isNotNull();

        jdbc.update("UPDATE recovery_sms_count SET sent_on = sent_on - INTERVAL 1 DAY");
        assertThat(smsCode()).isNotNull();
    }

    // --- new contacts of a papers request ---

    @Test
    void newContacts_needBothCodes_andTheTicketCarriesOneRequest() {
        RecoveryTicketResponse started = startContacts.execute(NEW_EMAIL, NEW_PHONE);
        String emailCode = contactMailCode(started.ticketId());
        String phoneCode = contactSmsCode(started.ticketId());
        assertThatThrownBy(() -> submitWith(started.ticketId()))
                .isInstanceOf(RecoveryContactsNotVerifiedException.class);
        assertThatThrownBy(() -> confirmContacts.execute(started.ticketId(), emailCode, other(phoneCode)))
                .isInstanceOf(RecoveryCodeRejectedException.class);
        assertThatThrownBy(() -> confirmContacts.execute(started.ticketId(), other(emailCode), phoneCode))
                .isInstanceOf(RecoveryCodeRejectedException.class);

        RecoveryTicketResponse confirmed = confirmContacts.execute(started.ticketId(), emailCode, phoneCode);

        assertThat(confirmed.ticketId()).isEqualTo(started.ticketId());
        assertThat(confirmed.expiresAt()).isBetween(Instant.now().plusSeconds(3500), Instant.now().plusSeconds(3601));
        submitWith(started.ticketId());
        AccountRecoveryDetailResponse request = detail.execute(OPERATOR, "OPERATOR", requestIds().get(0));
        assertThat(request.newEmail()).isEqualTo(NEW_EMAIL);
        assertThat(request.newPhone()).isEqualTo(NEW_PHONE);
        assertThatThrownBy(() -> submitWith(started.ticketId()))
                .isInstanceOf(RecoveryContactsNotVerifiedException.class);
        assertThat(requestIds()).hasSize(1);
    }

    @Test
    void fiveWrongPairs_endTheTicket() {
        RecoveryTicketResponse started = startContacts.execute(NEW_EMAIL, NEW_PHONE);
        String emailCode = contactMailCode(started.ticketId());
        String phoneCode = contactSmsCode(started.ticketId());
        for (int i = 0; i < 5; i++) {
            assertThatThrownBy(() -> confirmContacts.execute(started.ticketId(), emailCode, other(phoneCode)))
                    .isInstanceOf(RecoveryCodeRejectedException.class);
        }
        assertThatThrownBy(() -> confirmContacts.execute(started.ticketId(), emailCode, phoneCode))
                .isInstanceOf(RecoveryCodeRejectedException.class);
    }

    @Test
    void anExpiredTicket_cannotBeUsed_andIsPurged() {
        String ticketId = confirmedTicket(NEW_EMAIL, NEW_PHONE);
        String live = confirmedTicket("live@example.com", "84911111111");
        jdbc.update("UPDATE recovery_contact_ticket SET expires_at = '2026-01-01' WHERE ticket_id = ?", ticketId);
        jdbc.update("INSERT INTO recovery_sms_count VALUES ('PHONE', ?, '2026-01-01', 5)", NEW_PHONE);

        assertThatThrownBy(() -> submitWith(ticketId)).isInstanceOf(RecoveryContactsNotVerifiedException.class);
        verify(fileStore, never()).store(anyString(), anyString(), anyString(), anyLong(), any());
        purgeLeftovers.execute();

        assertThat(jdbc.queryForList("SELECT ticket_id FROM recovery_contact_ticket", String.class))
                .containsExactly(live);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM recovery_sms_count", Integer.class)).isZero();
    }

    @Test
    void fileServiceDown_keepsTheTicket() {
        String ticketId = confirmedTicket(NEW_EMAIL, NEW_PHONE);
        doThrow(new IllegalStateException("down")).when(fileStore)
                .store(anyString(), anyString(), anyString(), anyLong(), any());
        assertThatThrownBy(() -> submitWith(ticketId)).isInstanceOf(IllegalStateException.class);
        org.mockito.Mockito.doReturn(new KycFileStore.StoredFile(UUID.randomUUID().toString(), "PROCESSING"))
                .when(fileStore).store(anyString(), anyString(), anyString(), anyLong(), any());

        submitWith(ticketId);

        assertThat(requestIds()).hasSize(1);
    }

    @Test
    void newContacts_waitACooldown_andTakeFiveCodesANumberADay() {
        startContacts.execute(NEW_EMAIL, NEW_PHONE);
        assertThatThrownBy(() -> startContacts.execute("x@example.com", NEW_PHONE))
                .isInstanceOf(PhoneVerificationConflictException.class)
                .extracting("reason").isEqualTo(PhoneVerificationConflictException.RESEND_TOO_SOON);
        for (int i = 2; i <= 5; i++) {
            cooldownIsOver();
            startContacts.execute(NEW_EMAIL, NEW_PHONE);
        }
        cooldownIsOver();

        assertThatThrownBy(() -> startContacts.execute("x@example.com", NEW_PHONE))
                .isInstanceOf(PhoneVerificationConflictException.class)
                .extracting("reason").isEqualTo(PhoneVerificationConflictException.DAILY_LIMIT);
        assertThat(startContacts.execute("x@example.com", "84911111111").ticketId()).isNotNull();
    }

    @Test
    void contactsOfAnotherAccount_areNotToldInPublic() {
        trader("taken@example.com", NEW_PHONE);

        assertThat(startContacts.execute("taken@example.com", NEW_PHONE).ticketId()).isNotNull();
    }

    @Test
    void smsNotSent_dropsTheTicket_andTheNextTryNeedsNoCooldown() {
        doThrow(new VerificationSmsNotSentException("down", null)).when(sms)
                .send(anyString(), anyString(), anyString(), anyString(), any(), any());
        assertThatThrownBy(() -> startContacts.execute(NEW_EMAIL, NEW_PHONE))
                .isInstanceOf(VerificationSmsNotSentException.class);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM recovery_contact_ticket", Integer.class)).isZero();

        assertThat(smsCountOf(NEW_PHONE)).isEqualTo(1);

        doNothing().when(sms).send(anyString(), anyString(), anyString(), anyString(), any(), any());
        assertThat(startContacts.execute(NEW_EMAIL, NEW_PHONE).ticketId()).isNotNull();
    }

    @Test
    void emailNotSent_givesTheSmsOfTheDayBack() {
        startContacts.execute("first@example.com", NEW_PHONE);
        cooldownIsOver();
        clearInvocations(sms);
        doThrow(new VerificationEmailNotSentException("down", null)).when(mail)
                .send(anyString(), anyString(), anyString(), anyString(), any());

        for (int i = 0; i < 6; i++) {
            assertThatThrownBy(() -> startContacts.execute(NEW_EMAIL, NEW_PHONE))
                    .isInstanceOf(VerificationEmailNotSentException.class);
        }

        assertNoSms();
        assertThat(smsCountOf(NEW_PHONE)).isEqualTo(1);
    }

    // --- new contacts that belong to another account (D187) ---

    @Test
    void aContactVerifiedByAnotherAccount_isRefusedBeforeAnyFile_andTheTicketStaysUsable() {
        String other = trader(NEW_EMAIL, NEW_PHONE);
        String takenEmail = confirmedTicket(NEW_EMAIL, "84911111111");
        String takenPhone = confirmedTicket("free@example.com", NEW_PHONE);

        // The same answer whether or not an account matched.
        for (String account : List.of(OLD_EMAIL, "nobody@example.com")) {
            assertThatThrownBy(() -> submit(account, takenEmail)).isInstanceOf(EmailAlreadyClaimedException.class);
            assertThatThrownBy(() -> submit(account, takenPhone)).isInstanceOf(PhoneAlreadyClaimedException.class);
        }
        verify(fileStore, never()).store(anyString(), anyString(), anyString(), anyLong(), any());
        assertThat(requestIds()).isEmpty();

        jdbc.update("DELETE FROM user_profiles WHERE user_id = ?", other);
        submitWith(takenEmail);
        assertThat(requestIds()).hasSize(1);
    }

    @Test
    void onlyThePhoneChanges_theOwnEmailIsAccepted() {
        String requestId = scannedRequest(OLD_EMAIL, OLD_EMAIL, NEW_PHONE);
        approve(requestId);
        waitIsOver(requestId);

        assertThat(completeDue.execute()).isEqualTo(1);

        assertThat(profile(owner).getVerifiedEmail()).isEqualTo(OLD_EMAIL);
        assertThat(profile(owner).getVerifiedPhone()).isEqualTo(NEW_PHONE);
    }

    @Test
    void anEmailOnALoginThatIsNeverPurged_isRefusedLikeAVerifiedOne() {
        String requestId = scannedRequest(OLD_EMAIL, NEW_EMAIL, NEW_PHONE);
        emailIsOn(IdentityAccounts.EmailHolder.PERMANENT);

        assertThatThrownBy(() -> approve(requestId)).isInstanceOf(EmailAlreadyClaimedException.class);
        assertThat(status(requestId)).isEqualTo("SUBMITTED");
        String ticketId = confirmedTicket(NEW_EMAIL, NEW_PHONE);
        assertThatThrownBy(() -> submitWith(ticketId)).isInstanceOf(EmailAlreadyClaimedException.class);
    }

    @Test
    void keycloakDown_doesNotRefuseTheForm() {
        when(identityAccounts.otherHolderOf(anyString(), anyString()))
                .thenThrow(new IdentityProviderUnavailableException("down", null));

        submitWith(confirmedTicket(NEW_EMAIL, NEW_PHONE));

        assertThat(requestIds()).hasSize(1);
    }

    @Test
    void anEmailOnAnUnverifiedLogin_keepsTheDueRequestWaiting_untilThatLoginIsGone() throws Exception {
        emailIsOn(IdentityAccounts.EmailHolder.UNVERIFIED_SELF_REGISTERED);
        doThrow(new IdentityAccountExistsException()).when(identityAccounts).moveLogin(owner, NEW_EMAIL);
        String requestId = scannedRequest(OLD_EMAIL, NEW_EMAIL, NEW_PHONE);
        approve(requestId);
        waitIsOver(requestId);

        assertThat(completeDue.execute()).isZero();
        assertThat(status(requestId)).isEqualTo("WAITING");
        assertThat(profile(owner).getVerifiedEmail()).isEqualTo(OLD_EMAIL);
        assertThat(results()).isEmpty();

        doNothing().when(identityAccounts).moveLogin(owner, NEW_EMAIL);
        assertThat(completeDue.execute()).isEqualTo(1);
        assertThat(profile(owner).getVerifiedEmail()).isEqualTo(NEW_EMAIL);
    }

    @Test
    void approvalAfterAnObjection_withTheEmailOnAnUnverifiedLogin_staysObjected() throws Exception {
        String requestId = scannedRequest(OLD_EMAIL, NEW_EMAIL, NEW_PHONE);
        approve(requestId);
        object.execute(requestId, notices("REQUESTED").get(0).get("objectionLinkToken").asText());
        doThrow(new IdentityAccountExistsException()).when(identityAccounts).moveLogin(owner, NEW_EMAIL);

        assertThatThrownBy(() -> approve(requestId)).isInstanceOf(IdentityAccountExistsException.class);
        assertThat(status(requestId)).isEqualTo("OBJECTED");

        doNothing().when(identityAccounts).moveLogin(owner, NEW_EMAIL);
        assertThat(approve(requestId).status()).isEqualTo(AccountRecoveryStatus.COMPLETED);
    }

    // --- what the OPERATOR sees ---

    @Test
    void operatorReads_areAudited_andShowWhatTheDecisionNeeds() throws Exception {
        String requestId = request(OLD_EMAIL, NEW_EMAIL, NEW_PHONE);
        assertThat(detail.execute(OPERATOR, "OPERATOR", requestId).documents())
                .containsExactly(new AccountRecoveryDetailResponse.Document(RecoveryDocumentType.ID_DOCUMENT,
                        "SCANNING"));
        assertThatThrownBy(() -> download.execute(OPERATOR, "OPERATOR", requestId, RecoveryDocumentType.ID_DOCUMENT))
                .isInstanceOf(KycDocumentConflictException.class)
                .extracting("reason").isEqualTo(KycDocumentConflictException.FILE_NOT_READY);
        scan(requestId, "file.ready");
        approve(requestId);
        when(fileStore.open(anyString())).thenReturn(new KycFileStore.FileContent("image/png", 3,
                new ByteArrayInputStream(new byte[3])));

        AccountRecoveryDetailResponse seen = detail.execute(OPERATOR, "OPERATOR", requestId);
        assertThat(download.execute(OPERATOR, "OPERATOR", requestId, RecoveryDocumentType.ID_DOCUMENT).fileName())
                .isEqualTo("account-recovery-" + requestId + "-id-document.png");

        assertThat(seen.userId()).isEqualTo(owner);
        assertThat(seen.oldPhone()).isEqualTo(OLD_PHONE);
        assertThat(seen.idNumber()).isEqualTo("012345678901");
        assertThat(seen.documents().get(0).scanStatus()).isEqualTo("READY");
        assertThat(seen.decisions()).singleElement().satisfies(decision -> {
            assertThat(decision.decision()).isEqualTo("APPROVE");
            assertThat(decision.decidedBy()).isEqualTo(OPERATOR);
        });
        assertThat(seen.systemCloseReason()).isNull();
        assertThat(jdbc.queryForList("SELECT CONCAT(resource_type, ' ', resource_id) FROM kyc_read_audit ORDER BY id",
                String.class)).containsExactly("ACCOUNT_RECOVERY_REQUEST " + requestId,
                "ACCOUNT_RECOVERY_REQUEST " + requestId,
                "ACCOUNT_RECOVERY_DOCUMENT " + requestId + "/ID_DOCUMENT");
        assertThatThrownBy(() -> download.execute(OPERATOR, "OPERATOR", requestId,
                RecoveryDocumentType.BUSINESS_REGISTRATION)).isInstanceOf(AccountRecoveryNotFoundException.class);
    }

    @Test
    void theOldPhone_staysOnARequest_afterTheAccountHasANewOne() {
        String rejected = scannedRequest(OLD_EMAIL, "other@example.com", "84911111111");
        decide(rejected, false);
        String completed = scannedRequest(OLD_EMAIL, NEW_EMAIL, NEW_PHONE);
        assertThat(oldPhoneOf(completed)).isEqualTo(OLD_PHONE);
        approve(completed);
        waitIsOver(completed);
        assertThat(completeDue.execute()).isEqualTo(1);

        assertThat(profile(owner).getVerifiedPhone()).isEqualTo(NEW_PHONE);
        assertThat(oldPhoneOf(completed)).isEqualTo(OLD_PHONE);
        assertThat(oldPhoneOf(rejected)).isEqualTo(OLD_PHONE);
    }

    private String oldPhoneOf(String requestId) {
        return detail.execute(OPERATOR, "OPERATOR", requestId).oldPhone();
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
        verify(identityAccounts).moveLogin(owner, NEW_EMAIL);
        assertThat(results()).containsExactly(requestId + " " + NEW_EMAIL + " COMPLETED");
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
        verify(identityAccounts, never()).moveLogin(anyString(), anyString());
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
    void unmatchedRequest_isKept_butCanOnlyBeRejected() throws Exception {
        String requestId = scannedRequest("nobody@example.com", NEW_EMAIL, NEW_PHONE);

        assertThatThrownBy(() -> approve(requestId)).isInstanceOf(AccountRecoveryConflictException.class)
                .extracting("reason").isEqualTo(AccountRecoveryConflictException.ACCOUNT_NOT_MATCHED);
        AccountRecoveryRequestResponse rejected = decide(requestId, false);
        assertThat(rejected.userId()).isNull();
        assertThat(rejected.status()).isEqualTo(AccountRecoveryStatus.REJECTED);
        assertThat(results()).containsExactly(requestId + " " + NEW_EMAIL + " REJECTED");
        assertThat(detail.execute(OPERATOR, "OPERATOR", requestId).oldPhone()).isNull();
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
    void contactsTakenDuringTheWait_closeTheRequest_andChangeNothing() throws Exception {
        String requestId = scannedRequest(OLD_EMAIL, NEW_EMAIL, NEW_PHONE);
        approve(requestId);
        trader("someone@example.com", NEW_PHONE);
        waitIsOver(requestId);

        assertThat(completeDue.execute()).isZero();

        assertContactTaken(requestId);
        verify(identityAccounts, never()).moveLogin(anyString(), anyString());
    }

    @Test
    void newEmailOfAPermanentLogin_closesTheRequestToo() throws Exception {
        String requestId = scannedRequest(OLD_EMAIL, NEW_EMAIL, NEW_PHONE);
        approve(requestId);
        emailIsOn(IdentityAccounts.EmailHolder.PERMANENT);
        waitIsOver(requestId);
        doThrow(new IdentityAccountExistsException()).when(identityAccounts).moveLogin(owner, NEW_EMAIL);

        assertThat(completeDue.execute()).isZero();

        assertContactTaken(requestId);
    }

    private void assertContactTaken(String requestId) throws Exception {
        assertThat(status(requestId)).isEqualTo("REJECTED");
        assertThat(detail.execute(OPERATOR, "OPERATOR", requestId).systemCloseReason())
                .isEqualTo(SystemCloseReason.CONTACT_TAKEN);
        assertThat(decidedBy(requestId)).isNull();
        assertThat(profile(owner).getVerifiedEmail()).isEqualTo(OLD_EMAIL);
        assertThat(internalInfo.execute(owner).recoveryPending()).isFalse();
        assertThat(results()).containsExactly(requestId + " " + NEW_EMAIL + " REJECTED");
        assertThat(notices("COMPLETED")).isEmpty();
    }

    @Test
    void keycloakDownAtTheEndOfTheWait_isRetriedByTheNextRun() {
        String requestId = scannedRequest(OLD_EMAIL, NEW_EMAIL, NEW_PHONE);
        approve(requestId);
        waitIsOver(requestId);
        doThrow(new IdentityProviderUnavailableException("down", null)).when(identityAccounts)
                .moveLogin(owner, NEW_EMAIL);

        assertThat(completeDue.execute()).isZero();
        assertThat(status(requestId)).isEqualTo("WAITING");

        doNothing().when(identityAccounts).moveLogin(owner, NEW_EMAIL);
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

    private void assertNoSms() {
        verify(sms, never()).send(anyString(), anyString(), anyString(), anyString(), any(), any());
    }

    private int waitingStarts() {
        return jdbc.queryForObject("SELECT COUNT(*) FROM phone_recovery_start", Integer.class);
    }

    private int smsCountOf(String phone) {
        return jdbc.queryForObject("SELECT COALESCE(SUM(sent), 0) FROM recovery_sms_count WHERE subject = ?",
                Integer.class, phone);
    }

    private void emailIsOn(IdentityAccounts.EmailHolder holder) {
        when(identityAccounts.otherHolderOf(eq(NEW_EMAIL), anyString())).thenReturn(holder);
    }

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
        sendCodes.execute();
        ArgumentCaptor<String> code = ArgumentCaptor.forClass(String.class);
        verify(sms).send(anyString(), eq(owner), eq(OLD_PHONE), code.capture(), any(),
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
        submit(emailOrPhone, confirmedTicket(newEmail, newPhone));
        return requestIds().stream().filter(id -> !before.contains(id)).findFirst().orElseThrow();
    }

    private void submitWith(String ticketId) {
        submit(OLD_EMAIL, ticketId);
    }

    private void submit(String emailOrPhone, String ticketId) {
        submit.execute(new AccountRecoverySubmission(emailOrPhone, "Tran Thi Lan", "012345678901", ticketId,
                new AccountRecoverySubmission.UploadedFile("image/png", 3, new ByteArrayInputStream(new byte[3])),
                null));
    }

    // A ticket whose two codes were right, without sending them.
    private String confirmedTicket(String email, String phone) {
        String ticketId = UUID.randomUUID().toString();
        Timestamp now = Timestamp.from(Instant.now());
        jdbc.update("INSERT INTO recovery_contact_ticket VALUES (?, ?, ?, 'x', 'x', ?, ?, 5, ?)", ticketId, email,
                phone, now, Timestamp.from(Instant.now().plusSeconds(3600)), now);
        return ticketId;
    }

    private String contactMailCode(String ticketId) {
        ArgumentCaptor<String> code = ArgumentCaptor.forClass(String.class);
        verify(mail).send(anyString(), eq(ticketId), eq(NEW_EMAIL), code.capture(), any());
        return code.getValue();
    }

    private String contactSmsCode(String ticketId) {
        ArgumentCaptor<String> code = ArgumentCaptor.forClass(String.class);
        verify(sms).send(anyString(), eq(ticketId), eq(NEW_PHONE), code.capture(), any(),
                eq(OtpSmsSender.Purpose.VERIFY_PHONE));
        return code.getValue();
    }

    private void cooldownIsOver() {
        jdbc.update("UPDATE phone_recovery_challenge SET sent_at = sent_at - INTERVAL 2 MINUTE");
        jdbc.update("UPDATE recovery_contact_ticket SET sent_at = sent_at - INTERVAL 2 MINUTE");
    }

    private String decidedBy(String requestId) {
        return jdbc.queryForObject("SELECT decided_by FROM account_recovery_request WHERE request_id = ?",
                String.class, requestId);
    }

    // "requestId recipientEmail result" of every result mail.
    private List<String> results() throws Exception {
        List<String> found = new java.util.ArrayList<>();
        for (String envelope : jdbc.queryForList("SELECT CAST(envelope AS CHAR) FROM event_outbox WHERE event_type ="
                + " 'notification.account_recovery_result_requested' ORDER BY id", String.class)) {
            JsonNode payload = JSON.readTree(envelope).get("payload");
            found.add(payload.get("requestId").asText() + " " + payload.get("recipientEmail").asText() + " "
                    + payload.get("result").asText());
        }
        return found;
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
