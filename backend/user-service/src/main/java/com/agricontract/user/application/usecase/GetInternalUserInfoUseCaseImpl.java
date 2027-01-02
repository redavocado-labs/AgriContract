package com.agricontract.user.application.usecase;

import com.agricontract.user.application.dto.InternalUserInfoResponse;
import com.agricontract.user.domain.model.UserProfile;
import com.agricontract.user.domain.model.vo.UserId;
import com.agricontract.user.domain.repository.AccountRecoveryRequestRepository;
import com.agricontract.user.domain.repository.UserProfileRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.NoSuchElementException;

// Returns the raw eligibility facts; the listing/offer/sign gate is decided by the calling use case (design §3).
@Service
@RequiredArgsConstructor
public class GetInternalUserInfoUseCaseImpl implements GetInternalUserInfoUseCase {
    private final UserProfileRepository userProfileRepository;
    private final AccountRecoveryRequestRepository recoveryRequests;

    @Override
    public InternalUserInfoResponse execute(String userId) {
        // A staff account an ADMIN locked fails at once, like an unknown user, so every caller fails closed without
        // knowing about staff locks (design §13).
        UserProfile profile = userProfileRepository.findById(new UserId(userId))
                .filter(found -> !found.isStaffLocked())
                .orElseThrow(() -> new NoSuchElementException("User not found: " + userId));
        return InternalUserInfoResponse.builder()
                .userId(profile.getUserId().value())
                .organizationName(profile.getOrganizationName())
                // null until the user proves the address, so an unproven address never leaves this service;
                // emailVerified lets callers answer "email not verified" instead of guessing from the null (§4.3).
                .email(profile.verifiedContactEmail())
                .emailVerified(profile.isEmailVerified())
                .role(profile.getRole())
                .verificationStatus(profile.getVerificationStatus())
                .authorizationExpiresAt(profile.getAuthorizationExpiresAt())
                .lockedUntil(profile.getLockedUntil())
                // As stored, null when there is none; contract-service shows it to the other party of an ACTIVE contract (D186).
                .phone(profile.getContactInfo().phone())
                // WAITING or OBJECTED: contract-service refuses to sign (design §14)
                .recoveryPending(recoveryRequests.isPending(userId))
                .build();
    }
}
