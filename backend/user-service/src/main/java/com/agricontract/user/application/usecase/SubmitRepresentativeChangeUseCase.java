package com.agricontract.user.application.usecase;

import com.agricontract.user.application.dto.OrganizationApplicationReceipt;
import com.agricontract.user.application.dto.RepresentativeChangeCommand;

public interface SubmitRepresentativeChangeUseCase {
    OrganizationApplicationReceipt execute(RepresentativeChangeCommand command);
}
