package com.agricontract.user.application.usecase;

public interface ConfirmRecoveryEmailUseCase {
    void execute(String ticketId, String code);
}
