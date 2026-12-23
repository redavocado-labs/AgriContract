package com.agricontract.escrow.application.usecase;

import com.agricontract.escrow.application.dto.ResultPage;
import com.agricontract.escrow.domain.model.FailedMoneyLeg;
import com.agricontract.escrow.domain.repository.EscrowPositionRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/** listFailedMoneyLegs (#899, #750): the operator's queue behind the retry buttons. */
@Service
@RequiredArgsConstructor
public class ListFailedMoneyLegsUseCase {

    private final EscrowPositionRepository positions;

    public ResultPage<FailedMoneyLeg> execute(FailedMoneyLeg.Kind kind, int page, int size) {
        return new ResultPage<>(positions.findFailed(kind, page * size, size), page, size,
                positions.countFailed(kind));
    }
}
