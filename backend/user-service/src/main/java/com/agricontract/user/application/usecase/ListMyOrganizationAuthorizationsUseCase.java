package com.agricontract.user.application.usecase;

import com.agricontract.user.application.dto.OrganizationAuthorizationResponse;

import java.util.List;

public interface ListMyOrganizationAuthorizationsUseCase {
    List<OrganizationAuthorizationResponse> execute(String userId);
}
