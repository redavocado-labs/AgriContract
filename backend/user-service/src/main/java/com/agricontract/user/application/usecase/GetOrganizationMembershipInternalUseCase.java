package com.agricontract.user.application.usecase;

import com.agricontract.user.application.dto.OrganizationMembershipInternalResponse;

public interface GetOrganizationMembershipInternalUseCase {
    OrganizationMembershipInternalResponse execute(String userId);
}
