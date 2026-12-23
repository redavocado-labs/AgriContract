package com.agricontract.escrow.application.usecase;

import com.agricontract.escrow.application.dto.EscrowSummary;
import com.agricontract.escrow.application.dto.EscrowSummary.NextPayout;
import com.agricontract.escrow.domain.model.EscrowPosition;
import com.agricontract.escrow.domain.model.EscrowPosition.FundType;
import com.agricontract.escrow.domain.model.EscrowPosition.Payout;
import com.agricontract.escrow.domain.repository.EscrowContractRepository;
import com.agricontract.escrow.domain.repository.EscrowPositionRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** getMyEscrowSummary (#899). The month is the calendar month in Vietnam. */
@Service
@RequiredArgsConstructor
public class GetEscrowSummaryUseCase {

    private static final ZoneId VIETNAM = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final int NEXT_PAYOUTS = 5;

    private final EscrowPositionRepository positions;
    private final EscrowContractRepository contracts;
    private final Clock clock;

    public EscrowSummary execute(String userId) {
        Instant monthStart = clock.instant().atZone(VIETNAM).toLocalDate().withDayOfMonth(1).atStartOfDay(VIETNAM)
                .toInstant();
        Set<String> asSeller = new HashSet<>(contracts.findIdsBySeller(userId));
        BigDecimal locked = BigDecimal.ZERO;
        BigDecimal released = BigDecimal.ZERO;
        BigDecimal received = BigDecimal.ZERO;
        List<EscrowPosition> toBePaid = new ArrayList<>();
        for (EscrowPosition position : positions.findByParticipant(userId)) {
            boolean mine = userId.equals(position.ownerId());
            if (mine) {
                locked = locked.add(position.locked());
            }
            for (Payout payout : position.payouts()) {
                if (!payout.completed() || payout.completedAt().isBefore(monthStart)) {
                    continue;
                }
                if (userId.equals(payout.payeeId())) {
                    received = received.add(payout.amount());
                } else if (mine) {
                    released = released.add(payout.amount());
                }
            }
            if (position.fundType() == FundType.MILESTONE_PAYMENT && asSeller.contains(position.contractId())
                    && owed(position, userId).signum() > 0) {
                toBePaid.add(position);
            }
        }
        List<NextPayout> next = toBePaid.stream()
                .sorted(Comparator.comparing(EscrowPosition::lockedAt).thenComparing(EscrowPosition::milestoneId))
                .limit(NEXT_PAYOUTS)
                .map(p -> new NextPayout(p.contractId(), p.milestoneId(), owed(p, userId)))
                .toList();
        return new EscrowSummary(locked, released, received, next);
    }

    /** The whole lock while nothing is decided; afterwards only what is on its way to this user. */
    private static BigDecimal owed(EscrowPosition milestone, String userId) {
        if (milestone.payouts().isEmpty()) {
            return milestone.locked();
        }
        return milestone.payouts().stream().filter(p -> !p.completed() && userId.equals(p.payeeId()))
                .map(Payout::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
    }
}
