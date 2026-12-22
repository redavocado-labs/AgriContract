package com.agricontract.user.application.usecase;

import com.agricontract.user.application.dto.EmergencySuspensionCommand;

public interface SuspendOrganizationMemberEmergencyUseCase {
    void execute(EmergencySuspensionCommand command);
}
