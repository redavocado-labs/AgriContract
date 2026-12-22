package com.agricontract.user.application.usecase;

import com.agricontract.user.application.dto.AddApplicationDocumentsCommand;

public interface AddOrganizationApplicationDocumentsUseCase {
    void execute(AddApplicationDocumentsCommand command);
}
