package com.agricontract.user.application.usecase;

import com.agricontract.user.application.dto.StaffAccountResponse;
import com.agricontract.user.application.dto.StaffLockCommand;

// lockStaffAccount and unlockStaffAccount (design §13).
public interface LockStaffAccountUseCase {
    StaffAccountResponse lock(StaffLockCommand command);

    StaffAccountResponse unlock(StaffLockCommand command);
}
