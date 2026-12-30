package com.agricontract.user.application.usecase;

import com.agricontract.user.application.dto.ConsentStateResponse;
import com.agricontract.user.application.dto.SetConsentCommand;

public interface SetConsentUseCase {
    ConsentStateResponse execute(SetConsentCommand command);
}
