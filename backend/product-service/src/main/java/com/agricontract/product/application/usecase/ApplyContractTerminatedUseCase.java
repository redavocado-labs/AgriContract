package com.agricontract.product.application.usecase;

import com.agricontract.product.application.dto.ContractTerminatedCommand;

public interface ApplyContractTerminatedUseCase {
    void execute(ContractTerminatedCommand command);
}
