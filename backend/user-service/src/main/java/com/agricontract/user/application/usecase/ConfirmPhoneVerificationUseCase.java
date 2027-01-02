package com.agricontract.user.application.usecase;

import com.agricontract.user.application.dto.PhoneVerificationConfirmation;

public interface ConfirmPhoneVerificationUseCase {
    PhoneVerificationConfirmation execute(String userId, String code);
}
