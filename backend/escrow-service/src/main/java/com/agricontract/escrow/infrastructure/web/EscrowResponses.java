package com.agricontract.escrow.infrastructure.web;

import com.agricontract.escrow.application.dto.EscrowSummary;
import com.agricontract.escrow.application.dto.ResultPage;
import com.agricontract.escrow.application.dto.StatementLine;
import com.agricontract.escrow.domain.model.EscrowPosition;
import com.agricontract.escrow.domain.model.EscrowPosition.FundType;
import com.agricontract.escrow.domain.model.FailedMoneyLeg;
import com.fasterxml.jackson.annotation.JsonInclude;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Objects;
import java.util.function.Function;

/** golden-flow-api.yaml schemas of the escrow reads (#899). Money is a decimal string with two places. */
final class EscrowResponses {

    private EscrowResponses() {
    }

    record Page<T>(List<T> content, int page, int size, long totalElements, long totalPages) {
        static <S, T> Page<T> of(ResultPage<S> page, Function<S, T> map) {
            return new Page<>(page.content().stream().map(map).toList(), page.page(), page.size(),
                    page.totalElements(), page.totalPages());
        }
    }

    /** expectedAt is null: escrow does not know the delivery dates, and the events it reads do not carry them. */
    record Summary(String locked, String releasedThisMonth, String receivedThisMonth, List<NextPayout> nextPayouts) {
        record NextPayout(String contractId, String milestoneId, String amount, String expectedAt) {
        }

        static Summary of(EscrowSummary s) {
            return new Summary(money(s.locked()), money(s.releasedThisMonth()), money(s.receivedThisMonth()),
                    s.nextPayouts().stream()
                            .map(p -> new NextPayout(p.contractId(), p.milestoneId(), money(p.amount()), null))
                            .toList());
        }
    }

    /** productName is null: escrow holds no contract terms. */
    record Entry(String entryId, String createdAt, String contractId, String milestoneId, String productName,
                 String entryType, String fundType, String direction, String amount) {
        static Entry of(StatementLine line) {
            var e = line.entry();
            return new Entry(e.entryId().toString(), e.createdAt().toString(), e.contractId().toString(),
                    Objects.toString(e.milestoneId(), null), null, e.entryType(), e.fundType(),
                    line.direction().name(), money(e.amount()));
        }
    }

    /** The organisation names are null: escrow does not store them. */
    record FailedLeg(String kind, String contractId, String milestoneId, String amount, String failureReason,
                     int failedAttempts, String nextAttemptAt, String buyerOrgName, String sellerOrgName) {
        static FailedLeg of(FailedMoneyLeg leg) {
            return new FailedLeg(leg.kind().name(), leg.contractId(), leg.milestoneId(), money(leg.amount()),
                    leg.failureReason(), leg.failedAttempts(), Objects.toString(leg.nextAttemptAt(), null), null,
                    null);
        }
    }

    record ContractEscrow(String contractId, Totals totals, List<Deposit> deposits, List<Milestone> milestones) {

        record Totals(String locked, String released, String refunded) {
        }

        @JsonInclude(JsonInclude.Include.NON_NULL)
        record Deposit(String role, String amount, String status, String failureReason) {
        }

        record Milestone(String milestoneId, int milestoneIndex, String amount, String status, String lockedAt,
                         String settledAt, @JsonInclude(JsonInclude.Include.NON_NULL) String failureReason) {
        }

        /** Failure reasons are for OPERATOR only. */
        static ContractEscrow of(String contractId, List<EscrowPosition> positions, boolean operator) {
            return new ContractEscrow(contractId,
                    new Totals(total(positions, EscrowPosition::locked), total(positions, EscrowPosition::released),
                            total(positions, EscrowPosition::refunded)),
                    positions.stream().filter(p -> p.fundType() != FundType.MILESTONE_PAYMENT)
                            .map(p -> new Deposit(p.fundType() == FundType.BUYER_DEPOSIT ? "BUYER" : "SELLER",
                                    money(p.amount()), p.status().name(), operator ? p.failureReason() : null))
                            .toList(),
                    positions.stream().filter(p -> p.fundType() == FundType.MILESTONE_PAYMENT)
                            .map(p -> new Milestone(p.milestoneId(), p.milestoneIndex(), money(p.amount()),
                                    p.status().name(), Objects.toString(p.lockedAt(), null),
                                    Objects.toString(p.closedAt(), null), operator ? p.failureReason() : null))
                            .toList());
        }

        private static String total(List<EscrowPosition> positions, Function<EscrowPosition, BigDecimal> part) {
            return money(positions.stream().map(part).reduce(BigDecimal.ZERO, BigDecimal::add));
        }
    }

    private static String money(BigDecimal amount) {
        return amount.setScale(2, RoundingMode.UNNECESSARY).toPlainString();
    }
}
