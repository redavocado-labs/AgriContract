package com.agricontract.user.application.usecase;

import com.agricontract.user.application.dto.OrganizationAuthorizationResponse;
import com.agricontract.user.application.dto.SubmitOrganizationAuthorizationCommand;

public interface SubmitOrganizationAuthorizationUseCase {
    OrganizationAuthorizationResponse execute(SubmitOrganizationAuthorizationCommand command);
}
