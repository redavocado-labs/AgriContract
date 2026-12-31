package com.agricontract.user.infrastructure.web;

import java.util.UUID;
import com.agricontract.user.infrastructure.web.dto.ProfileChangeRequestBody;
import com.agricontract.user.application.dto.ProfileChangeResponse;
import com.agricontract.user.application.dto.RequestProfileChangeCommand;
import com.agricontract.user.application.usecase.RequestProfileChangeUseCase;
import com.agricontract.user.infrastructure.web.dto.UpdateMyProfileRequest;
import com.agricontract.user.infrastructure.web.dto.BusinessTypeParam;
import com.agricontract.user.application.usecase.UpdateMyProfileUseCase;
import com.agricontract.user.application.usecase.GetMyEligibilityUseCase;
import com.agricontract.user.application.dto.UpdateMyProfileCommand;
import com.agricontract.user.application.dto.MyEligibilityResponse;
import com.agricontract.user.application.dto.EmailVerificationConfirmation;
import com.agricontract.user.application.dto.EmailVerificationSentResponse;
import com.agricontract.user.application.dto.PhoneVerificationConfirmation;
import com.agricontract.user.application.dto.PhoneVerificationSentResponse;
import com.agricontract.user.application.usecase.ConfirmPhoneVerificationUseCase;
import com.agricontract.user.application.usecase.SendPhoneVerificationCodeUseCase;
import com.agricontract.user.infrastructure.web.dto.PhoneVerificationRequest;
import com.agricontract.user.infrastructure.web.dto.RegisterUserResponse;
import com.agricontract.user.application.dto.RegisterUserCommand;
import com.agricontract.user.application.usecase.ConfirmEmailVerificationUseCase;
import com.agricontract.user.application.usecase.RequestEmailVerificationUseCase;
import com.agricontract.user.infrastructure.web.dto.ConfirmEmailVerificationRequest;
import com.agricontract.user.application.dto.RegisterUserResult;
import com.agricontract.user.application.dto.PublicUserResponse;
import com.agricontract.user.application.dto.UserProfileResponse;
import com.agricontract.user.application.usecase.GetUserInfoUseCase;
import com.agricontract.user.application.usecase.GetUserProfileUseCase;
import com.agricontract.user.application.usecase.RegisterUserUseCase;
import com.agricontract.user.domain.model.vo.Role;
import com.agricontract.user.infrastructure.web.dto.RegisterUserRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.Arrays;

@RestController
@RequestMapping("/api/v1/users")
@RequiredArgsConstructor
public class UserController {
    private final GetUserProfileUseCase getUserProfileUseCase;
    private final RegisterUserUseCase registerUserUseCase;
    private final GetUserInfoUseCase getUserInfoUseCase;
    private final RequestEmailVerificationUseCase requestEmailVerificationUseCase;
    private final ConfirmEmailVerificationUseCase confirmEmailVerificationUseCase;
    private final UpdateMyProfileUseCase updateMyProfileUseCase;
    private final GetMyEligibilityUseCase getMyEligibilityUseCase;
    private final RequestProfileChangeUseCase requestProfileChangeUseCase;
    private final SendPhoneVerificationCodeUseCase sendPhoneVerificationCodeUseCase;
    private final ConfirmPhoneVerificationUseCase confirmPhoneVerificationUseCase;

    @PostMapping("/register")
    public ResponseEntity<RegisterUserResponse> register(
            @RequestBody @Valid RegisterUserRequest req,
            @RequestHeader("X-User-Id") String userId,
            @RequestHeader("X-User-Role") String rawRoles
    ) {
        Role role = Arrays.stream(rawRoles.split(","))
                .map(String::trim)
                .flatMap(token -> Arrays.stream(Role.values())
                        .filter(r -> r.name().equalsIgnoreCase(token)))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("No valid role found in X-User-Role: " + rawRoles));

        RegisterUserResult result = registerUserUseCase.execute(
                new RegisterUserCommand(userId, req.organizationName(), role, req.email(), req.phone(), req.address(),
                        req.fullName(), req.taxCode(), BusinessTypeParam.toDomain(req.businessType()))
        );

        return ResponseEntity.status(result.isNew() ? 201 : 200).body(RegisterUserResponse.from(result));
    }

    // The owner is the authenticated principal set by HeaderAuthenticationFilter, never the raw X-User-Id header:
    // an internal-secret call carries no principal and must not read a full profile by sending any X-User-Id.
    @GetMapping("/me")
    public ResponseEntity<UserProfileResponse> getMyProfile(
            @AuthenticationPrincipal String userId
    ) {
        return ResponseEntity.ok(getUserProfileUseCase.execute(userId));
    }

    @PatchMapping("/me")
    public UserProfileResponse updateMyProfile(@RequestHeader("Idempotency-Key") UUID idempotencyKey,
                                               @RequestBody @Valid UpdateMyProfileRequest req,
                                               @AuthenticationPrincipal String userId) {
        return updateMyProfileUseCase.execute(new UpdateMyProfileCommand(userId, idempotencyKey, req.getPhone(),
                req.getAddress(), req.getProvince(), req.getAbout()));
    }

    // Another bank account for the caller's organization (D142); the old one is used until two OPERATORs approve.
    @PostMapping("/me/profile-change")
    public ResponseEntity<ProfileChangeResponse> requestProfileChange(
            @RequestHeader("Idempotency-Key") UUID idempotencyKey,
            @RequestBody @Valid ProfileChangeRequestBody req,
            @AuthenticationPrincipal String userId) {
        return ResponseEntity.status(201).body(requestProfileChangeUseCase.execute(new RequestProfileChangeCommand(
                userId, idempotencyKey, req.bankAccount().bankCode(), req.bankAccount().accountNumber())));
    }

    // What the caller may do now and what blocks them (BUYER, SELLER).
    @GetMapping("/me/eligibility")
    public MyEligibilityResponse getMyEligibility(@AuthenticationPrincipal String userId) {
        return getMyEligibilityUseCase.execute(userId);
    }

    // Resends a code to the caller's contact address; register sends the first one (design §4.4).
    @PostMapping("/me/email-verification")
    public ResponseEntity<EmailVerificationSentResponse> requestEmailVerification(
            @AuthenticationPrincipal String userId
    ) {
        return ResponseEntity.status(202).body(requestEmailVerificationUseCase.execute(userId));
    }

    @PostMapping("/me/email-verification/confirm")
    public ResponseEntity<UserProfileResponse> confirmEmailVerification(
            @AuthenticationPrincipal String userId,
            @RequestBody @Valid ConfirmEmailVerificationRequest req
    ) {
        // The wrong guess has already been counted and committed; only the response is an error.
        return switch (confirmEmailVerificationUseCase.execute(userId, req.code())) {
            case EmailVerificationConfirmation.Verified verified -> ResponseEntity.ok(verified.profile());
            case EmailVerificationConfirmation.Rejected rejected ->
                    throw new InvalidVerificationCodeException(rejected.attemptsLeft());
        };
    }

    // D141 (design §14): SMS code to the phone typed on the onboarding page, before the profile is submitted.
    @PostMapping("/me/phone-verification")
    public ResponseEntity<PhoneVerificationSentResponse> sendPhoneVerificationCode(
            @AuthenticationPrincipal String userId,
            @RequestBody @Valid PhoneVerificationRequest req
    ) {
        return ResponseEntity.status(202).body(sendPhoneVerificationCodeUseCase.execute(userId, req.phone()));
    }

    @PostMapping("/me/phone-verification/confirm")
    public ResponseEntity<Void> confirmPhoneVerification(
            @AuthenticationPrincipal String userId,
            @RequestBody @Valid ConfirmEmailVerificationRequest req
    ) {
        return switch (confirmPhoneVerificationUseCase.execute(userId, req.code())) {
            case PhoneVerificationConfirmation.Verified verified -> ResponseEntity.ok().build();
            case PhoneVerificationConfirmation.Rejected rejected ->
                    throw new InvalidVerificationCodeException(rejected.attemptsLeft());
        };
    }

    @GetMapping("/{userId}")
    public ResponseEntity<PublicUserResponse> getProfile(
            @PathVariable String userId
    ) {
        return ResponseEntity.ok(getUserInfoUseCase.execute(userId));
    }

}
