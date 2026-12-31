package com.agricontract.user.application.usecase;

import com.agricontract.user.application.dto.PhoneVerificationSentResponse;

public interface SendPhoneVerificationCodeUseCase {
    PhoneVerificationSentResponse execute(String userId, String phone);
}
