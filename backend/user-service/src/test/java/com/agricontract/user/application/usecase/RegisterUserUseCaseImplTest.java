package com.agricontract.user.application.usecase;

import java.time.Clock;
import org.junit.jupiter.api.BeforeEach;
import com.agricontract.user.domain.model.vo.BusinessType;
import com.agricontract.user.domain.repository.OrganizationMembershipRepository;
import com.agricontract.user.application.service.MyProfiles;
import com.agricontract.user.application.dto.EmailVerificationSentResponse;
import com.agricontract.user.application.dto.RegisterUserCommand;
import com.agricontract.user.application.dto.RegisterUserResult;
import com.agricontract.user.application.exception.VerificationEmailNotSentException;
import com.agricontract.user.application.service.EmailVerificationCodeIssuer;
import com.agricontract.user.domain.exception.EmailAlreadyClaimedException;
import com.agricontract.user.domain.exception.PhoneAlreadyClaimedException;
import com.agricontract.user.domain.exception.PhoneNotVerifiedException;
import com.agricontract.user.domain.model.PhoneVerificationChallenge;
import com.agricontract.user.domain.model.UserProfile;
import com.agricontract.user.domain.model.vo.ContactInfo;
import com.agricontract.user.domain.model.vo.Role;
import com.agricontract.user.domain.model.vo.UserId;
import com.agricontract.user.domain.repository.PhoneVerificationChallengeRepository;
import com.agricontract.user.domain.repository.UserProfileRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RegisterUserUseCaseImplTest {

    private static final UserId USER_ID = new UserId("user-1");
    private static final Instant CODE_EXPIRES_AT = Instant.parse("2026-11-16T10:10:00Z");
    private static final Instant PHONE_VERIFIED_AT = Instant.parse("2026-11-16T09:55:00Z");
    private static final String PHONE = "84912345678";

    @Mock private UserProfileRepository userProfileRepository;
    @Mock private EmailVerificationCodeIssuer codeIssuer;
    @Mock private OrganizationMembershipRepository memberships;
    @Mock private PhoneVerificationChallengeRepository phoneChallengeRepository;
    private RegisterUserUseCaseImpl useCase;

    @BeforeEach
    void setUp() {
        useCase = new RegisterUserUseCaseImpl(userProfileRepository, codeIssuer,
                new MyProfiles(memberships, Clock.systemUTC()), phoneChallengeRepository);
    }

    private static RegisterUserCommand command(String email) {
        return command(email, PHONE);
    }

    private static RegisterUserCommand command(String email, String phone) {
        return new RegisterUserCommand("user-1", "HTX Ca Phe", Role.SELLER, email, phone, null);
    }

    private static PhoneVerificationChallenge challenge(String phone, Instant verifiedAt) {
        return new PhoneVerificationChallenge("user-1", phone, "0".repeat(64), PHONE_VERIFIED_AT,
                PHONE_VERIFIED_AT.plusSeconds(600), 5, verifiedAt);
    }

    private void phoneVerified() {
        when(phoneChallengeRepository.findByUserId("user-1"))
                .thenReturn(Optional.of(challenge(PHONE, PHONE_VERIFIED_AT)));
    }

    private void newProfileAccepted() {
        when(userProfileRepository.findById(USER_ID)).thenReturn(Optional.empty());
        when(userProfileRepository.isEmailVerifiedByAnotherUser("seller@example.com", USER_ID)).thenReturn(false);
        phoneVerified();
        when(userProfileRepository.isPhoneVerifiedByAnotherUser(PHONE, USER_ID)).thenReturn(false);
        when(userProfileRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
    }

    @Test
    void aCompanyOrCooperativeNeedsItsTaxCode_andTheDetailsAreStored() {
        when(userProfileRepository.findById(USER_ID)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> useCase.execute(new RegisterUserCommand("user-1", "HTX Ca Phe", Role.SELLER,
                "seller@example.com", null, null, "Tran Thi Lan", null, BusinessType.COOPERATIVE)))
                .isInstanceOf(IllegalArgumentException.class);
        verify(userProfileRepository, never()).save(any());

        newProfileAccepted();
        when(codeIssuer.issue("user-1")).thenReturn(new EmailVerificationSentResponse(CODE_EXPIRES_AT));
        RegisterUserResult result = useCase.execute(new RegisterUserCommand("user-1", "HTX Ca Phe", Role.SELLER,
                "seller@example.com", PHONE, null, "Tran Thi Lan", "0312345678", BusinessType.COOPERATIVE));
        assertThat(result.profile().taxCode()).isEqualTo("0312345678");
        assertThat(result.profile().businessType()).isEqualTo(BusinessType.COOPERATIVE);
        assertThat(result.profile().organizationPermissions()).isEmpty();
    }

    @Test
    void newUser_storedUnverified_thenFirstCodeSent() {
        newProfileAccepted();
        when(codeIssuer.issue("user-1")).thenReturn(new EmailVerificationSentResponse(CODE_EXPIRES_AT));

        RegisterUserResult result = useCase.execute(command("seller@example.com"));

        assertThat(result.isNew()).isTrue();
        assertThat(result.profile().email()).isEqualTo("seller@example.com");
        assertThat(result.profile().emailVerified()).isFalse();
        assertThat(result.verificationEmailSent()).isTrue();
        assertThat(result.verificationCodeExpiresAt()).isEqualTo(CODE_EXPIRES_AT);
        InOrder order = inOrder(userProfileRepository, codeIssuer);
        order.verify(userProfileRepository).save(any());
        order.verify(codeIssuer).issue("user-1");
        ArgumentCaptor<UserProfile> saved = ArgumentCaptor.forClass(UserProfile.class);
        verify(userProfileRepository).save(saved.capture());
        assertThat(saved.getValue().getVerifiedPhone()).isEqualTo(PHONE);
        assertThat(saved.getValue().getPhoneVerifiedAt()).isEqualTo(PHONE_VERIFIED_AT);
        assertThat(saved.getValue().getContactInfo().phone()).isEqualTo(PHONE);
        verify(phoneChallengeRepository).deleteByUserId("user-1");
    }

    @Test
    void newUser_phoneNeverVerified_refused() {
        when(userProfileRepository.findById(USER_ID)).thenReturn(Optional.empty());
        when(userProfileRepository.isEmailVerifiedByAnotherUser("seller@example.com", USER_ID)).thenReturn(false);
        when(phoneChallengeRepository.findByUserId("user-1")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> useCase.execute(command("seller@example.com")))
                .isInstanceOf(PhoneNotVerifiedException.class);
        verify(userProfileRepository, never()).save(any());
        verifyNoInteractions(codeIssuer);
    }

    @Test
    void newUser_codeSentButNotConfirmed_refused() {
        when(userProfileRepository.findById(USER_ID)).thenReturn(Optional.empty());
        when(userProfileRepository.isEmailVerifiedByAnotherUser("seller@example.com", USER_ID)).thenReturn(false);
        when(phoneChallengeRepository.findByUserId("user-1")).thenReturn(Optional.of(challenge(PHONE, null)));

        assertThatThrownBy(() -> useCase.execute(command("seller@example.com")))
                .isInstanceOf(PhoneNotVerifiedException.class);
        verify(userProfileRepository, never()).save(any());
    }

    @Test
    void newUser_otherNumberThanTheVerifiedOne_refused() {
        when(userProfileRepository.findById(USER_ID)).thenReturn(Optional.empty());
        when(userProfileRepository.isEmailVerifiedByAnotherUser("seller@example.com", USER_ID)).thenReturn(false);
        phoneVerified();

        assertThatThrownBy(() -> useCase.execute(command("seller@example.com", "84987654321")))
                .isInstanceOf(PhoneNotVerifiedException.class);
        verify(userProfileRepository, never()).save(any());
    }

    @Test
    void newUser_phoneVerifiedByAnotherAccount_refused() {
        when(userProfileRepository.findById(USER_ID)).thenReturn(Optional.empty());
        when(userProfileRepository.isEmailVerifiedByAnotherUser("seller@example.com", USER_ID)).thenReturn(false);
        phoneVerified();
        when(userProfileRepository.isPhoneVerifiedByAnotherUser(PHONE, USER_ID)).thenReturn(true);

        assertThatThrownBy(() -> useCase.execute(command("seller@example.com")))
                .isInstanceOf(PhoneAlreadyClaimedException.class);
        verify(userProfileRepository, never()).save(any());
        verifyNoInteractions(codeIssuer);
    }

    @Test
    void newUser_firstCodeNotSent_stillRegistered() {
        newProfileAccepted();
        when(codeIssuer.issue("user-1")).thenThrow(new VerificationEmailNotSentException("down", null));

        RegisterUserResult result = useCase.execute(command("seller@example.com"));

        assertThat(result.isNew()).isTrue();
        assertThat(result.verificationEmailSent()).isFalse();
        assertThat(result.verificationCodeExpiresAt()).isNull();
    }

    @Test
    void newUser_addressClaimedJustAfterTheCheck_stillRegistered_noCode() {
        newProfileAccepted();
        when(codeIssuer.issue("user-1")).thenThrow(new EmailAlreadyClaimedException());

        RegisterUserResult result = useCase.execute(command("seller@example.com"));

        assertThat(result.isNew()).isTrue();
        assertThat(result.verificationEmailSent()).isFalse();
    }

    @Test
    void newUser_addressVerifiedByAnotherUser_refused() {
        when(userProfileRepository.findById(USER_ID)).thenReturn(Optional.empty());
        when(userProfileRepository.isEmailVerifiedByAnotherUser("taken@example.com", USER_ID)).thenReturn(true);

        assertThatThrownBy(() -> useCase.execute(command("taken@example.com")))
                .isInstanceOf(EmailAlreadyClaimedException.class);
        verify(userProfileRepository, never()).save(any());
        verifyNoInteractions(codeIssuer);
    }

    @Test
    void existingUser_returnedUnchanged_withoutAddressCheckOrNewCode() {
        UserProfile existing = UserProfile.create(USER_ID, "HTX Ca Phe", Role.SELLER,
                new ContactInfo("first@example.com", null, null));
        when(userProfileRepository.findById(USER_ID)).thenReturn(Optional.of(existing));

        RegisterUserResult result = useCase.execute(command("other@example.com"));

        assertThat(result.isNew()).isFalse();
        assertThat(result.profile().email()).isEqualTo("first@example.com");
        assertThat(result.verificationCodeExpiresAt()).isNull();
        verify(userProfileRepository, never()).isEmailVerifiedByAnotherUser(any(), any());
        verify(userProfileRepository, never()).save(any());
        verifyNoInteractions(codeIssuer);
    }
}
