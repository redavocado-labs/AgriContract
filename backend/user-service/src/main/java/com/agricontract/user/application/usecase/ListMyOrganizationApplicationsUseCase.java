package com.agricontract.user.application.usecase;

import com.agricontract.user.application.dto.OrganizationApplicationStatusResponse;

import java.util.List;

public interface ListMyOrganizationApplicationsUseCase {
    List<OrganizationApplicationStatusResponse> execute(String userId);
}
