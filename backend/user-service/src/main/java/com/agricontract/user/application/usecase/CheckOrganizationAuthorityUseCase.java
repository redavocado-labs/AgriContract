package com.agricontract.user.application.usecase;

import com.agricontract.user.application.dto.OrganizationAuthorityDecision;
import com.agricontract.user.domain.model.vo.OrganizationPermission;

public interface CheckOrganizationAuthorityUseCase {
    OrganizationAuthorityDecision execute(String userId, String organizationId, OrganizationPermission permission);
}
