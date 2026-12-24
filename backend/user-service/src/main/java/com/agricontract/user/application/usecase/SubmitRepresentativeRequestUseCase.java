package com.agricontract.user.application.usecase;

import com.agricontract.user.application.dto.RepresentativeRequestCommand;

public interface SubmitRepresentativeRequestUseCase {
    void execute(RepresentativeRequestCommand command);
}
