package com.agricontract.user.application.usecase;

import com.agricontract.user.application.dto.PublicOrganizationResponse;

public interface GetPublicOrganizationUseCase {
    PublicOrganizationResponse execute(String organizationId);
}
