package com.agricontract.user.application.usecase;

import com.agricontract.user.application.dto.CreateStaffAccountCommand;
import com.agricontract.user.application.dto.StaffAccountResponse;

public interface CreateStaffAccountUseCase {
    StaffAccountResponse execute(CreateStaffAccountCommand command);
}
