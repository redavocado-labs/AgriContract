package com.agricontract.user.application.usecase;

import com.agricontract.user.application.dto.ProfileChangeResponse;
import com.agricontract.user.application.dto.RequestProfileChangeCommand;

public interface RequestProfileChangeUseCase {
    ProfileChangeResponse execute(RequestProfileChangeCommand command);
}
