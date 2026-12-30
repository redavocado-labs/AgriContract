package com.agricontract.user.application.dto;

import com.agricontract.user.domain.model.vo.BusinessType;
import com.agricontract.user.domain.model.vo.Role;
import com.agricontract.user.domain.model.vo.VerificationStatus;
import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.Builder;

import java.time.LocalDate;

// Public view of another user (contract PublicUserResponse, user design §4.1): no email, phone, address or tax code.
// Services that need contact data use GET /internal/v1/users/{userId} instead (design §4.3, KI-3).
// memberSince: the day the profile was created, in Vietnam. logoUrl stays null: no operation sets a logo.
@Builder
public record PublicUserResponse(String userId,
                                 String organizationName,
                                 Role role,
                                 VerificationStatus verificationStatus,
                                 // the contract has no null for these two: absent when unknown
                                 @JsonInclude(JsonInclude.Include.NON_NULL) BusinessType businessType,
                                 String province,
                                 String about,
                                 String logoUrl,
                                 @JsonInclude(JsonInclude.Include.NON_NULL) LocalDate memberSince
) {
}
