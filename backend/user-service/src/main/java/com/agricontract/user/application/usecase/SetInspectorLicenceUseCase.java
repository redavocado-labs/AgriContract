package com.agricontract.user.application.usecase;

import com.agricontract.user.application.dto.SetInspectorLicenceCommand;
import com.agricontract.user.application.dto.StaffAccountResponse;

// setInspectorLicence (design §13, D141).
public interface SetInspectorLicenceUseCase {
    StaffAccountResponse execute(SetInspectorLicenceCommand command);
}
