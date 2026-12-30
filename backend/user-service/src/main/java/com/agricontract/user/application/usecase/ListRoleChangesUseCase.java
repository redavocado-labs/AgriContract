package com.agricontract.user.application.usecase;

import com.agricontract.user.application.dto.PageResult;
import com.agricontract.user.application.dto.RoleChangeRow;

public interface ListRoleChangesUseCase {
    // targetUserId null: every user. page is zero-based.
    PageResult<RoleChangeRow> execute(String targetUserId, int page, int size);
}
