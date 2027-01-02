package com.agricontract.user.application.usecase;

import com.agricontract.user.application.dto.PhoneVerificationConfirmation;
import com.agricontract.user.application.dto.RegisterUserCommand;
import com.agricontract.user.application.exception.VerificationSmsNotSentException;
import com.agricontract.user.application.port.OtpSmsSender;
import com.agricontract.user.application.port.VerificationEmailSender;
import com.agricontract.user.domain.exception.PhoneAlreadyClaimedException;
import com.agricontract.user.domain.exception.PhoneNotVerifiedException;
import com.agricontract.user.domain.exception.PhoneVerificationConflictException;
import com.agricontract.user.domain.model.UserProfile;
import com.agricontract.user.domain.model.vo.Role;
import com.agricontract.user.domain.model.vo.UserId;
import com.agricontract.user.domain.repository.UserProfileRepository;
import com.agricontract.user.testsupport.VerifiedPhones;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

/**
 * Phone verification on the onboarding page against real MySQL (V22, D141): the code is confirmed before the profile
 * exists, register copies the verified phone onto the profile, and one phone belongs to one account only.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
@Testcontainers(disabledWithoutDocker = true)
class PhoneVerificationIntegrationTest {

    private static final String PHONE = "84912345678";

    @Container
    @ServiceConnection
    static MySQLContainer<?> mysql = new MySQLContainer<>("mysql:8.0");

    @MockBean private OtpSmsSender smsSender;
    @MockBean private VerificationEmailSender emailSender;

    @Autowired private SendPhoneVerificationCodeUseCase sendUseCase;
    @Autowired private ConfirmPhoneVerificationUseCase confirmUseCase;
    @Autowired private RegisterUserUseCase registerUseCase;
    @Autowired private UserProfileRepository profiles;
    @Autowired private JdbcTemplate jdbcTemplate;

    @BeforeEach
    void setUp() {
        jdbcTemplate.update("DELETE FROM phone_verification_challenge");
        jdbcTemplate.update("DELETE FROM email_verification_challenge");
        jdbcTemplate.update("DELETE FROM user_profiles");
    }

    @Test
    void codeConfirmedBeforeRegister_profileGetsTheVerifiedPhone() {
        String code = sendAndCaptureCode("seller-1", PHONE);

        assertThat(confirmUseCase.execute("seller-1", code))
                .isInstanceOf(PhoneVerificationConfirmation.Verified.class);
        register("seller-1", "seller1@example.com", PHONE);

        UserProfile profile = profiles.findById(new UserId("seller-1")).orElseThrow();
        assertThat(profile.getVerifiedPhone()).isEqualTo(PHONE);
        assertThat(profile.getPhoneVerifiedAt()).isNotNull();
        assertThat(profile.getContactInfo().phone()).isEqualTo(PHONE);
        assertThat(challengeRows("seller-1")).isZero();
    }

    @Test
    void registerWithoutConfirmingTheCode_refused() {
        sendAndCaptureCode("seller-1", PHONE);

        assertThatThrownBy(() -> register("seller-1", "seller1@example.com", PHONE))
                .isInstanceOf(PhoneNotVerifiedException.class);
        assertThat(profiles.existsById(new UserId("seller-1"))).isFalse();
    }

    @Test
    void registerWithAnotherNumberThanTheVerifiedOne_refused() {
        confirmUseCase.execute("seller-1", sendAndCaptureCode("seller-1", PHONE));

        assertThatThrownBy(() -> register("seller-1", "seller1@example.com", "84987654321"))
                .isInstanceOf(PhoneNotVerifiedException.class);
    }

    @Test
    void wrongCode_costsAnAttempt_andIsCommitted() {
        String code = sendAndCaptureCode("seller-1", PHONE);
        String wrong = code.equals("000000") ? "111111" : "000000";

        PhoneVerificationConfirmation result = confirmUseCase.execute("seller-1", wrong);

        assertThat(result).isEqualTo(new PhoneVerificationConfirmation.Rejected(4));
        assertThat(jdbcTemplate.queryForObject(
                "SELECT attempts_left FROM phone_verification_challenge WHERE user_id = ?", Integer.class,
                "seller-1")).isEqualTo(4);
    }

    @Test
    void secondAccountWithTheSamePhone_rejectedAtSend() {
        confirmUseCase.execute("seller-1", sendAndCaptureCode("seller-1", PHONE));
        register("seller-1", "seller1@example.com", PHONE);
        clearInvocations(smsSender);

        assertThatThrownBy(() -> sendUseCase.execute("buyer-2", PHONE))
                .isInstanceOf(PhoneAlreadyClaimedException.class);
        verify(smsSender, never()).send(anyString(), anyString(), anyString(), anyString(), any(), any());
    }

    @Test
    void secondAccountWithTheSamePhone_rejectedAtRegister_whenBothConfirmedFirst() {
        confirmUseCase.execute("seller-1", sendAndCaptureCode("seller-1", PHONE));
        confirmUseCase.execute("buyer-2", sendAndCaptureCode("buyer-2", PHONE));
        register("seller-1", "seller1@example.com", PHONE);

        assertThatThrownBy(() -> register("buyer-2", "buyer2@example.com", PHONE))
                .isInstanceOf(PhoneAlreadyClaimedException.class);
        assertThat(profiles.existsById(new UserId("buyer-2"))).isFalse();
    }

    @Test
    void verifiedPhoneCannotBeChangedBySelfService() {
        confirmUseCase.execute("seller-1", sendAndCaptureCode("seller-1", PHONE));
        register("seller-1", "seller1@example.com", PHONE);

        assertThatThrownBy(() -> sendUseCase.execute("seller-1", "84987654321"))
                .isInstanceOf(PhoneVerificationConflictException.class)
                .extracting("reason").isEqualTo(PhoneVerificationConflictException.ALREADY_VERIFIED);
    }

    @Test
    void accountFromBeforeD141_verifiesThePhoneOnItsProfile() {
        // Registered before phone verification existed: no verified phone, no challenge.
        String legacyPhone = VerifiedPhones.verifiedBeforeRegister(jdbcTemplate, "legacy-1");
        register("legacy-1", "legacy@example.com", legacyPhone);
        jdbcTemplate.update("UPDATE user_profiles SET verified_phone = NULL, phone_verified_at = NULL "
                + "WHERE user_id = 'legacy-1'");

        confirmUseCase.execute("legacy-1", sendAndCaptureCode("legacy-1", PHONE));

        UserProfile profile = profiles.findById(new UserId("legacy-1")).orElseThrow();
        assertThat(profile.getVerifiedPhone()).isEqualTo(PHONE);
        assertThat(challengeRows("legacy-1")).isZero();
    }

    @Test
    void smsNotSent_codeExpired_andCooldownNotHeld() {
        doThrow(new VerificationSmsNotSentException("down", null)).when(smsSender)
                .send(anyString(), eq("seller-1"), eq(PHONE), anyString(), any(), any());

        assertThatThrownBy(() -> sendUseCase.execute("seller-1", PHONE))
                .isInstanceOf(VerificationSmsNotSentException.class);
        assertThatThrownBy(() -> confirmUseCase.execute("seller-1", "123456"))
                .isInstanceOf(PhoneVerificationConflictException.class)
                .extracting("reason").isEqualTo(PhoneVerificationConflictException.EXPIRED);
        // The expired code does not hold the 60 s cooldown: a retry is sent at once.
        assertThatThrownBy(() -> sendUseCase.execute("seller-1", PHONE))
                .isInstanceOf(VerificationSmsNotSentException.class);
    }

    @Test
    void resendWithinCooldown_refused() {
        sendAndCaptureCode("seller-1", PHONE);

        assertThatThrownBy(() -> sendUseCase.execute("seller-1", PHONE))
                .isInstanceOf(PhoneVerificationConflictException.class)
                .extracting("reason").isEqualTo(PhoneVerificationConflictException.RESEND_TOO_SOON);
    }

    private String sendAndCaptureCode(String userId, String phone) {
        clearInvocations(smsSender);
        sendUseCase.execute(userId, phone);
        ArgumentCaptor<String> code = ArgumentCaptor.forClass(String.class);
        verify(smsSender).send(anyString(), eq(userId), eq(phone), code.capture(), any(),
                eq(OtpSmsSender.Purpose.VERIFY_PHONE));
        return code.getValue();
    }

    private void register(String userId, String email, String phone) {
        registerUseCase.execute(new RegisterUserCommand(userId, "HTX Ca Phe", Role.SELLER, email, phone, null));
    }

    private int challengeRows(String userId) {
        return jdbcTemplate.queryForObject("SELECT COUNT(*) FROM phone_verification_challenge WHERE user_id = ?",
                Integer.class, userId);
    }
}
