package com.agricontract.user.infrastructure.web;

import java.util.UUID;
import com.agricontract.user.application.dto.ProfileChangeResponse;
import com.agricontract.user.application.dto.RequestProfileChangeCommand;
import com.agricontract.user.application.dto.UpdateMyProfileCommand;
import com.agricontract.user.application.usecase.GetMyEligibilityUseCase;
import com.agricontract.user.application.usecase.UpdateMyProfileUseCase;
import com.agricontract.user.application.usecase.RequestProfileChangeUseCase;
import com.agricontract.user.application.dto.PublicUserResponse;
import com.agricontract.user.application.dto.RegisterUserCommand;
import com.agricontract.user.application.dto.RegisterUserResult;
import com.agricontract.user.application.dto.UserProfileResponse;
import com.agricontract.user.application.usecase.GetUserInfoUseCase;
import com.agricontract.user.application.usecase.GetUserProfileUseCase;
import com.agricontract.user.application.usecase.RegisterUserUseCase;
import com.agricontract.user.domain.model.vo.Role;
import com.agricontract.user.domain.model.vo.VerificationStatus;
import com.agricontract.user.infrastructure.config.SecurityConfig;
import com.agricontract.user.application.dto.EmailVerificationConfirmation;
import com.agricontract.user.application.dto.EmailVerificationSentResponse;
import com.agricontract.user.application.usecase.ConfirmEmailVerificationUseCase;
import com.agricontract.user.application.usecase.RequestEmailVerificationUseCase;
import com.agricontract.user.domain.exception.EmailAlreadyClaimedException;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import com.agricontract.user.application.dto.PhoneVerificationConfirmation;
import com.agricontract.user.application.dto.PhoneVerificationSentResponse;
import com.agricontract.user.domain.exception.PhoneAlreadyClaimedException;
import com.agricontract.user.domain.exception.PhoneNotVerifiedException;
import com.agricontract.user.application.usecase.ConfirmPhoneVerificationUseCase;
import com.agricontract.user.application.usecase.SendPhoneVerificationCodeUseCase;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.util.NoSuchElementException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(UserController.class)
@Import(SecurityConfig.class)
@TestPropertySource(properties = {
        "gateway.internal-secret=test-gateway-secret",
        "service.internal-secret=test-internal-secret"
})
class UserControllerTest {

    private static final String GATEWAY_SECRET = "test-gateway-secret";
    private static final String INTERNAL_SECRET = "test-internal-secret";
    private static final String CALLER_ID = "buyer-1";
    private static final String TARGET_ID = "seller-1";
    private static final String PUBLIC_URL = "/api/v1/users/" + TARGET_ID;

    @Autowired private MockMvc mockMvc;

    @MockBean private GetUserProfileUseCase getUserProfileUseCase;
    @MockBean private RegisterUserUseCase registerUserUseCase;
    @MockBean private GetUserInfoUseCase getUserInfoUseCase;
    @MockBean private RequestEmailVerificationUseCase requestEmailVerificationUseCase;
    @MockBean private ConfirmEmailVerificationUseCase confirmEmailVerificationUseCase;
    @MockBean private UpdateMyProfileUseCase updateMyProfileUseCase;
    @MockBean private GetMyEligibilityUseCase getMyEligibilityUseCase;
    @MockBean private RequestProfileChangeUseCase requestProfileChangeUseCase;
    @MockBean private SendPhoneVerificationCodeUseCase sendPhoneVerificationCodeUseCase;
    @MockBean private ConfirmPhoneVerificationUseCase confirmPhoneVerificationUseCase;

    private MockHttpServletRequestBuilder viaGateway(MockHttpServletRequestBuilder request) {
        return request
                .header("X-Gateway-Secret", GATEWAY_SECRET)
                .header("X-User-Id", CALLER_ID)
                .header("X-User-Role", "default-roles-agricontract,BUYER");
    }

    // --- public user DTO ---

    @Test
    void getPublicUser_authenticated_returnsPublicFieldsOnly() throws Exception {
        when(getUserInfoUseCase.execute(TARGET_ID)).thenReturn(PublicUserResponse.builder()
                .userId(TARGET_ID).organizationName("HTX Ca Phe").role(Role.SELLER)
                .verificationStatus(VerificationStatus.VERIFIED).build());

        mockMvc.perform(viaGateway(get(PUBLIC_URL)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.userId").value(TARGET_ID))
                .andExpect(jsonPath("$.organizationName").value("HTX Ca Phe"))
                .andExpect(jsonPath("$.role").value("SELLER"))
                .andExpect(jsonPath("$.verificationStatus").value("VERIFIED"))
                .andExpect(jsonPath("$.email").doesNotExist())
                .andExpect(jsonPath("$.phone").doesNotExist())
                .andExpect(jsonPath("$.address").doesNotExist());
    }

    @Test
    void getPublicUser_unknownUser_notFound() throws Exception {
        when(getUserInfoUseCase.execute(TARGET_ID)).thenThrow(new NoSuchElementException("User not found: " + TARGET_ID));

        mockMvc.perform(viaGateway(get(PUBLIC_URL)))
                .andExpect(status().isNotFound());
    }

    @Test
    void getPublicUser_withoutAnySecret_forbidden() throws Exception {
        mockMvc.perform(get(PUBLIC_URL).header("X-User-Id", CALLER_ID))
                .andExpect(status().isForbidden());
        verifyNoInteractions(getUserInfoUseCase);
    }

    @Test
    void getPublicUser_gatewaySecretWithoutIdentity_unauthorized() throws Exception {
        mockMvc.perform(get(PUBLIC_URL).header("X-Gateway-Secret", GATEWAY_SECRET))
                .andExpect(status().isUnauthorized());
        verifyNoInteractions(getUserInfoUseCase);
    }

    @Test
    void getPublicUser_internalSecret_unauthorized() throws Exception {
        // Service callers read GET /internal/v1/users/{userId}; the public path is for logged-in users only.
        mockMvc.perform(get(PUBLIC_URL).header("X-Internal-Secret", INTERNAL_SECRET))
                .andExpect(status().isUnauthorized());
        verifyNoInteractions(getUserInfoUseCase);
    }

    // --- own profile ---

    @Test
    void getMyProfile_readsOwnerFromPrincipal() throws Exception {
        when(getUserProfileUseCase.execute(CALLER_ID)).thenReturn(UserProfileResponse.builder()
                .userId(CALLER_ID).organizationName("Cong ty Xuat Khau").role(Role.BUYER)
                .email("buyer@agricontract.test").phone("0900000000").address("Ha Noi")
                .verificationStatus(VerificationStatus.PENDING).build());

        mockMvc.perform(viaGateway(get("/api/v1/users/me")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.userId").value(CALLER_ID))
                .andExpect(jsonPath("$.email").value("buyer@agricontract.test"));

        verify(getUserProfileUseCase).execute(CALLER_ID);
    }

    @Test
    void getMyProfile_internalSecretWithForgedUserId_unauthorized() throws Exception {
        // Before: the internal secret skipped identity, and /me trusted the raw X-User-Id header,
        // so any service could read anyone's email, phone and address.
        mockMvc.perform(get("/api/v1/users/me")
                        .header("X-Internal-Secret", INTERNAL_SECRET)
                        .header("X-User-Id", TARGET_ID))
                .andExpect(status().isUnauthorized());
        verifyNoInteractions(getUserProfileUseCase);
    }

    @Test
    void getMyProfile_gatewaySecretWithoutIdentity_unauthorized() throws Exception {
        mockMvc.perform(get("/api/v1/users/me").header("X-Gateway-Secret", GATEWAY_SECRET))
                .andExpect(status().isUnauthorized());
        verifyNoInteractions(getUserProfileUseCase);
    }

    // --- updateMyProfile, getMyEligibility (#911) ---

    private MockHttpServletRequestBuilder patchMe(String body) {
        return viaGateway(patch("/api/v1/users/me")).header("Idempotency-Key", KEY)
                .contentType(MediaType.APPLICATION_JSON).content(body);
    }

    private static final String KEY = "0b5e6c3a-1d2f-4e5a-8b9c-0d1e2f3a4b5c";

    @Test
    void updateMyProfile_passesOnlyTheFieldsSent_forThePrincipal() throws Exception {
        mockMvc.perform(patchMe("{\"phone\":\"0901234567\",\"about\":\"\"}")).andExpect(status().isOk());
        verify(updateMyProfileUseCase).execute(new UpdateMyProfileCommand(CALLER_ID, UUID.fromString(KEY),
                "0901234567", null, null, ""));
    }

    @Test
    void updateMyProfile_refusesAnEmptyBody_aNull_anUnknownField_aBlankPhone_andAMissingKey() throws Exception {
        for (String body : new String[] {"{}", "{\"phone\":null,\"address\":\"Ha Noi\"}",
                "{\"organizationName\":\"Cty khac\"}", "{\"phone\":\"  \"}", "{\"phone\":\"" + "0".repeat(21) + "\"}",
                "{\"address\":\"\"}", "{\"about\":\"" + "a".repeat(1001) + "\"}"}) {
            mockMvc.perform(patchMe(body)).andExpect(status().isBadRequest());
        }
        mockMvc.perform(viaGateway(patch("/api/v1/users/me")).contentType(MediaType.APPLICATION_JSON)
                .content("{\"phone\":\"0901234567\"}")).andExpect(status().isBadRequest());
        mockMvc.perform(patch("/api/v1/users/me").header("X-Gateway-Secret", GATEWAY_SECRET)
                .header("Idempotency-Key", KEY).contentType(MediaType.APPLICATION_JSON)
                .content("{\"phone\":\"0901234567\"}")).andExpect(status().isUnauthorized());
        verifyNoInteractions(updateMyProfileUseCase);
    }

    @Test
    void eligibility_isForTradingAccountsOnly() throws Exception {
        mockMvc.perform(viaGateway(get("/api/v1/users/me/eligibility"))).andExpect(status().isOk());
        verify(getMyEligibilityUseCase).execute(CALLER_ID);
        mockMvc.perform(get("/api/v1/users/me/eligibility").header("X-Gateway-Secret", GATEWAY_SECRET)
                .header("X-User-Id", CALLER_ID).header("X-User-Role", "OPERATOR")).andExpect(status().isForbidden());
    }

    @Test
    void register_refusesAMalformedTaxCode_orBusinessType() throws Exception {
        for (String extra : new String[] {"\"taxCode\":\"123\"", "\"businessType\":\"BANK\"", "\"fullName\":\"L\""}) {
            mockMvc.perform(viaGateway(post(REGISTER_URL)).contentType(MediaType.APPLICATION_JSON)
                    .content("{\"organizationName\":\"Cty\",\"email\":\"a@test.com\"," + extra + "}"))
                    .andExpect(status().isBadRequest());
        }
        verifyNoInteractions(registerUserUseCase);
    }

    // --- register (#153: email comes from the body, never from a header) ---

    private static final String REGISTER_URL = "/api/v1/users/register";

    private static UserProfileResponse profile(String email) {
        return UserProfileResponse.builder().userId(CALLER_ID).organizationName("Cong ty Mua").role(Role.BUYER)
                .email(email).verificationStatus(VerificationStatus.PENDING).build();
    }

    private static String registerBody(String emailJson) {
        return "{\"organizationName\":\"Cong ty Mua\"" + (emailJson == null ? "" : ",\"email\":" + emailJson) + "}";
    }

    @Test
    void register_new_takesEmailFromBody_is201() throws Exception {
        when(registerUserUseCase.execute(any())).thenReturn(RegisterUserResult.created(profile("body@test.com"),
                Instant.parse("2026-11-16T10:10:00Z")));

        mockMvc.perform(viaGateway(post(REGISTER_URL)).contentType(MediaType.APPLICATION_JSON)
                        .content(registerBody("\"body@test.com\"")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.email").value("body@test.com"))
                .andExpect(jsonPath("$.emailVerified").value(false))
                .andExpect(jsonPath("$.verificationEmailSent").value(true))
                .andExpect(jsonPath("$.verificationCodeExpiresAt").value("2026-11-16T10:10:00Z"));

        ArgumentCaptor<RegisterUserCommand> command = ArgumentCaptor.forClass(RegisterUserCommand.class);
        verify(registerUserUseCase).execute(command.capture());
        assertThat(command.getValue().userId()).isEqualTo(CALLER_ID);
        assertThat(command.getValue().email()).isEqualTo("body@test.com");
        assertThat(command.getValue().role()).isEqualTo(Role.BUYER);
    }

    @Test
    void register_forgedEmailHeaders_areIgnored() throws Exception {
        when(registerUserUseCase.execute(any())).thenReturn(RegisterUserResult.created(profile("body@test.com"),
                Instant.parse("2026-11-16T10:10:00Z")));

        // Two values used to be rejected (403) when X-User-Email was an identity header; it no longer is one.
        mockMvc.perform(viaGateway(post(REGISTER_URL)).contentType(MediaType.APPLICATION_JSON)
                        .header("X-User-Email", "forged-1@test.com").header("X-User-Email", "forged-2@test.com")
                        .content(registerBody("\"body@test.com\"")))
                .andExpect(status().isCreated());

        ArgumentCaptor<RegisterUserCommand> command = ArgumentCaptor.forClass(RegisterUserCommand.class);
        verify(registerUserUseCase).execute(command.capture());
        assertThat(command.getValue().email()).isEqualTo("body@test.com");
    }

    @ParameterizedTest
    @ValueSource(strings = {"<missing>", "\"\"", "\"not-an-email\""})
    void register_missingOrMalformedEmail_is400(String emailJson) throws Exception {
        mockMvc.perform(viaGateway(post(REGISTER_URL)).contentType(MediaType.APPLICATION_JSON)
                        .content(registerBody("<missing>".equals(emailJson) ? null : emailJson)))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(registerUserUseCase);
    }

    // #993: wider than the user_profiles column is a 400, never the database error that surfaced as 409
    @ParameterizedTest
    @ValueSource(strings = {
            "{\"organizationName\":\"%256\",\"email\":\"a@test.com\"}",
            "{\"organizationName\":\"Cong ty Mua\",\"email\":\"%250@test.com\"}",
            "{\"organizationName\":\"Cong ty Mua\",\"email\":\"a@test.com\",\"phone\":\"%51\"}",
            "{\"organizationName\":\"Cong ty Mua\",\"email\":\"a@test.com\",\"address\":\"%1001\"}"})
    void register_valueWiderThanItsColumn_is400(String template) throws Exception {
        java.util.regex.Matcher width = java.util.regex.Pattern.compile("%(\\d+)").matcher(template);
        assertThat(width.find()).isTrue();
        String body = template.replace(width.group(), "1".repeat(Integer.parseInt(width.group(1))));

        mockMvc.perform(viaGateway(post(REGISTER_URL)).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));

        verifyNoInteractions(registerUserUseCase);
    }

    @Test
    void register_valuesAtTheirColumnWidth_areAccepted() throws Exception {
        when(registerUserUseCase.execute(any())).thenReturn(RegisterUserResult.created(profile("body@test.com"), null));

        mockMvc.perform(viaGateway(post(REGISTER_URL)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"organizationName\":\"" + "o".repeat(255) + "\",\"email\":\"body@test.com\","
                                + "\"phone\":\"" + "1".repeat(50) + "\"}"))
                .andExpect(status().isCreated());
    }

    @Test
    void register_existingUser_is200_withStoredEmail() throws Exception {
        when(registerUserUseCase.execute(any())).thenReturn(RegisterUserResult.existing(profile("stored@test.com")));

        mockMvc.perform(viaGateway(post(REGISTER_URL)).contentType(MediaType.APPLICATION_JSON)
                        .content(registerBody("\"body@test.com\"")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value("stored@test.com"))
                .andExpect(jsonPath("$.verificationEmailSent").doesNotExist())
                .andExpect(jsonPath("$.verificationCodeExpiresAt").doesNotExist());
    }

    @Test
    void register_new_firstCodeNotSent_is201_andSaysSo() throws Exception {
        when(registerUserUseCase.execute(any())).thenReturn(RegisterUserResult.created(profile("body@test.com"), null));

        mockMvc.perform(viaGateway(post(REGISTER_URL)).contentType(MediaType.APPLICATION_JSON)
                        .content(registerBody("\"body@test.com\"")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.verificationEmailSent").value(false))
                .andExpect(jsonPath("$.verificationCodeExpiresAt").doesNotExist());
    }

    // --- email verification ---

    @Test
    void requestEmailVerification_usesPrincipal_accepted() throws Exception {
        Instant expiresAt = Instant.parse("2026-11-11T10:10:00Z");
        when(requestEmailVerificationUseCase.execute(CALLER_ID)).thenReturn(new EmailVerificationSentResponse(expiresAt));

        mockMvc.perform(viaGateway(post("/api/v1/users/me/email-verification")))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.expiresAt").exists());
    }

    @Test
    void requestEmailVerification_withoutPrincipal_unauthorized() throws Exception {
        mockMvc.perform(post("/api/v1/users/me/email-verification").header("X-Internal-Secret", INTERNAL_SECRET))
                .andExpect(status().isUnauthorized());
        verifyNoInteractions(requestEmailVerificationUseCase);
    }

    @Test
    void confirmEmailVerification_rightCode_returnsVerifiedProfile() throws Exception {
        when(confirmEmailVerificationUseCase.execute(CALLER_ID, "123456")).thenReturn(new EmailVerificationConfirmation.Verified(
                UserProfileResponse.builder().userId(CALLER_ID).email("buyer@agricontract.test").emailVerified(true)
                        .build()));

        mockMvc.perform(viaGateway(post("/api/v1/users/me/email-verification/confirm"))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"code\":\"123456\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.emailVerified").value(true));
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "{\"code\":\"12345\"}", "{\"code\":\"abcdef\"}"})
    void confirmEmailVerification_malformedCode_badRequest(String body) throws Exception {
        mockMvc.perform(viaGateway(post("/api/v1/users/me/email-verification/confirm"))
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(confirmEmailVerificationUseCase);
    }

    @Test
    void confirmEmailVerification_wrongCode_badRequest() throws Exception {
        when(confirmEmailVerificationUseCase.execute(CALLER_ID, "000000"))
                .thenReturn(new EmailVerificationConfirmation.Rejected(4));

        mockMvc.perform(viaGateway(post("/api/v1/users/me/email-verification/confirm"))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"code\":\"000000\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VERIFICATION_CODE_INVALID"));
    }

    @Test
    void register_addressClaimedByAnotherUser_conflict() throws Exception {
        when(registerUserUseCase.execute(any())).thenThrow(new EmailAlreadyClaimedException());

        mockMvc.perform(viaGateway(post(REGISTER_URL)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"organizationName\":\"HTX\",\"email\":\"taken@example.com\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("EMAIL_ALREADY_CLAIMED"));
    }

    @Test
    void profileChange_takesABankAccountOnly_fromATrader() throws Exception {
        String key = "0b5e6c3a-1d2f-4e5a-8b9c-0d1e2f3a4b5c";
        String body = "{\"bankAccount\":{\"bankCode\":\"VCB\",\"accountNumber\":\"0011234567\"}}";
        when(requestProfileChangeUseCase.execute(new RequestProfileChangeCommand(CALLER_ID, UUID.fromString(key),
                "VCB", "0011234567"))).thenReturn(new ProfileChangeResponse("PENDING", null, null,
                Instant.parse("2026-12-30T03:00:00Z"), null));

        mockMvc.perform(post("/api/v1/users/me/profile-change").header("X-Gateway-Secret", GATEWAY_SECRET)
                        .header("X-User-Id", CALLER_ID).header("X-User-Role", "BUYER").header("Idempotency-Key", key)
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.status").value("PENDING"));
        for (String refused : new String[]{"{}", "{\"organizationName\":\"Ten moi\"}",
                body.replace("}}", "},\"taxCode\":\"0312345678\"}")}) {
            mockMvc.perform(post("/api/v1/users/me/profile-change").header("X-Gateway-Secret", GATEWAY_SECRET)
                            .header("X-User-Id", CALLER_ID).header("X-User-Role", "BUYER")
                            .header("Idempotency-Key", key).contentType(MediaType.APPLICATION_JSON).content(refused))
                    .andExpect(status().isBadRequest());
        }
        mockMvc.perform(post("/api/v1/users/me/profile-change").header("X-Gateway-Secret", GATEWAY_SECRET)
                        .header("X-User-Id", "op-1").header("X-User-Role", "OPERATOR").header("Idempotency-Key", key)
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isForbidden());
        verify(requestProfileChangeUseCase, times(1)).execute(any());
    }

    @Test
    void sendPhoneVerificationCode_seller_accepted() throws Exception {
        when(sendPhoneVerificationCodeUseCase.execute(CALLER_ID, "84912345678"))
                .thenReturn(new PhoneVerificationSentResponse(Instant.parse("2026-12-20T10:10:00Z")));

        mockMvc.perform(viaGateway(post("/api/v1/users/me/phone-verification"))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"phone\":\"84912345678\"}"))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.expiresAt").exists());
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "{\"phone\":\"0912345678\"}", "{\"phone\":\"+84912345678\"}",
            "{\"phone\":\"8491234\"}"})
    void sendPhoneVerificationCode_malformedPhone_badRequest(String body) throws Exception {
        mockMvc.perform(viaGateway(post("/api/v1/users/me/phone-verification"))
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(sendPhoneVerificationCodeUseCase);
    }

    @Test
    void sendPhoneVerificationCode_staff_forbidden() throws Exception {
        mockMvc.perform(post("/api/v1/users/me/phone-verification")
                        .header("X-Gateway-Secret", GATEWAY_SECRET)
                        .header("X-User-Id", CALLER_ID)
                        .header("X-User-Role", "OPERATOR")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"phone\":\"84912345678\"}"))
                .andExpect(status().isForbidden());
        verifyNoInteractions(sendPhoneVerificationCodeUseCase);
    }

    @Test
    void sendPhoneVerificationCode_phoneOfAnotherAccount_conflict() throws Exception {
        when(sendPhoneVerificationCodeUseCase.execute(CALLER_ID, "84912345678"))
                .thenThrow(new PhoneAlreadyClaimedException());

        mockMvc.perform(viaGateway(post("/api/v1/users/me/phone-verification"))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"phone\":\"84912345678\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PHONE_ALREADY_CLAIMED"));
    }

    @Test
    void confirmPhoneVerification_rightCode_ok() throws Exception {
        when(confirmPhoneVerificationUseCase.execute(CALLER_ID, "123456"))
                .thenReturn(new PhoneVerificationConfirmation.Verified());

        mockMvc.perform(viaGateway(post("/api/v1/users/me/phone-verification/confirm"))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"code\":\"123456\"}"))
                .andExpect(status().isOk());
    }

    @Test
    void confirmPhoneVerification_wrongCode_badRequest() throws Exception {
        when(confirmPhoneVerificationUseCase.execute(CALLER_ID, "000000"))
                .thenReturn(new PhoneVerificationConfirmation.Rejected(4));

        mockMvc.perform(viaGateway(post("/api/v1/users/me/phone-verification/confirm"))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"code\":\"000000\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VERIFICATION_CODE_INVALID"));
    }

    @Test
    void register_phoneNotVerified_badRequest() throws Exception {
        when(registerUserUseCase.execute(any())).thenThrow(new PhoneNotVerifiedException());

        mockMvc.perform(viaGateway(post(REGISTER_URL)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"organizationName\":\"HTX\",\"email\":\"a@example.com\",\"phone\":\"84912345678\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("PHONE_NOT_VERIFIED"));
    }
}
