package com.agricontract.user.application.usecase;

import com.agricontract.user.application.dto.ConsentStatementResponse;

public interface GetConsentStatementUseCase {
    ConsentStatementResponse execute(String code);
}
