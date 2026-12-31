package com.agricontract.user.application.usecase;

import com.agricontract.user.application.dto.RecoveryTicketResponse;

public interface ConfirmPhoneRecoveryUseCase {
    RecoveryTicketResponse execute(String phone, String code, String newEmail);
}
