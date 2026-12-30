package com.agricontract.user.application.usecase;

import com.agricontract.user.application.dto.MyEligibilityResponse;

public interface GetMyEligibilityUseCase {
    MyEligibilityResponse execute(String userId);
}
