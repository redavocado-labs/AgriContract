package com.agricontract.user.application.usecase;

import com.agricontract.user.application.dto.MyOrganizationResponse;

public interface GetMyOrganizationUseCase {
    MyOrganizationResponse execute(String userId);
}
