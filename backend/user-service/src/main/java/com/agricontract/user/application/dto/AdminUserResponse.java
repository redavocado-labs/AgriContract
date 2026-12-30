package com.agricontract.user.application.dto;

import com.agricontract.user.domain.model.KycDecision;
import com.agricontract.user.domain.model.UserProfile;
import com.agricontract.user.domain.model.vo.BusinessType;
import com.agricontract.user.domain.model.vo.Role;
import com.agricontract.user.domain.model.vo.VerificationStatus;
import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.Builder;

import java.time.Instant;
import java.util.List;

// Staff-only view (contract KycProfile); contact info is needed to reach the applicant. Restricted data, returned by
// GetKycProfileUseCase (OPERATOR), which writes a read-audit entry first (#155).
@Builder
public record AdminUserResponse(
        String userId,
        String organizationName,
        Role role,
        String email,
        String phone,
        VerificationStatus verificationStatus,
        Instant authorizationExpiresAt,
        String verifiedByActorId,
        Instant verifiedAt,
        String rejectionReason,
        String address,
        String taxCode,
        // the contract has no null for these: absent when unknown
        @JsonInclude(JsonInclude.Include.NON_NULL) BusinessType businessType,
        @JsonInclude(JsonInclude.Include.NON_NULL) Instant submittedAt,
        @JsonInclude(JsonInclude.Include.NON_NULL) List<Decision> decisionHistory,
        @JsonInclude(JsonInclude.Include.NON_NULL) List<Duplicate> duplicateOf
) {
    public record Decision(VerificationStatus decision, Instant decidedAt, String reason) {
    }

    /** Another profile with the same tax code, else the same phone: a warning for the OPERATOR, never a block. */
    public record Duplicate(String userId, String organizationName, Match match) {
        public enum Match { PHONE, TAX_CODE }
    }

    public static AdminUserResponse from(UserProfile profile, List<KycDecision> decisions, List<UserProfile> sharing) {
        String taxCode = profile.getDetails().taxCode();
        return AdminUserResponse.builder()
                .userId(profile.getUserId().value())
                .organizationName(profile.getOrganizationName())
                .role(profile.getRole())
                .email(profile.getContactInfo().email())
                .phone(profile.getContactInfo().phone())
                .verificationStatus(profile.getVerificationStatus())
                .authorizationExpiresAt(profile.getAuthorizationExpiresAt())
                .verifiedByActorId(profile.getVerifiedByActorId())
                .verifiedAt(profile.getVerifiedAt())
                .rejectionReason(profile.getRejectionReason())
                .address(profile.getContactInfo().address())
                .taxCode(taxCode)
                .businessType(profile.getDetails().businessType())
                .submittedAt(profile.getKycSubmittedAt())
                .decisionHistory(decisions.stream()
                        .map(d -> new Decision(d.decision(), d.decidedAt(), d.reason())).toList())
                .duplicateOf(sharing.stream().map(other -> new Duplicate(other.getUserId().value(),
                        other.getOrganizationName(), taxCode != null && taxCode.equals(other.getDetails().taxCode())
                        ? Duplicate.Match.TAX_CODE : Duplicate.Match.PHONE)).toList())
                .build();
    }
}
