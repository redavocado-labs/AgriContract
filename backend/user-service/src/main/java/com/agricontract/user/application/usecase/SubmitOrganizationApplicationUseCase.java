package com.agricontract.user.application.usecase;

import com.agricontract.user.application.dto.OrganizationApplicationReceipt;
import com.agricontract.user.application.dto.SubmitOrganizationApplicationCommand;

public interface SubmitOrganizationApplicationUseCase {
    OrganizationApplicationReceipt execute(SubmitOrganizationApplicationCommand command);
}
