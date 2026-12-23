package com.agricontract.escrow.infrastructure.web;

import com.agricontract.escrow.application.dto.StatementLine;
import com.agricontract.escrow.application.usecase.GetContractEscrowUseCase;
import com.agricontract.escrow.application.usecase.GetEscrowSummaryUseCase;
import com.agricontract.escrow.application.usecase.ListFailedMoneyLegsUseCase;
import com.agricontract.escrow.application.usecase.ListParticipantStatementUseCase;
import com.agricontract.escrow.domain.model.FailedMoneyLeg;
import com.agricontract.web.error.ApiException;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.OffsetDateTime;
import java.util.UUID;

/** The escrow screens (#899). Roles per path are in SecurityConfig. */
@RestController
@RequestMapping("/api/v1/escrows")
@RequiredArgsConstructor
public class EscrowReadController {

    private final GetEscrowSummaryUseCase summary;
    private final ListParticipantStatementUseCase statement;
    private final GetContractEscrowUseCase contractEscrow;
    private final ListFailedMoneyLegsUseCase failedLegs;

    @GetMapping("/summary")
    public EscrowResponses.Summary getMyEscrowSummary(Authentication caller) {
        return EscrowResponses.Summary.of(summary.execute(caller.getName()));
    }

    @GetMapping("/entries")
    public EscrowResponses.Page<EscrowResponses.Entry> listMyEscrowEntries(
            Authentication caller,
            @RequestParam(required = false) UUID contractId,
            @RequestParam(required = false) StatementLine.Direction direction,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) OffsetDateTime from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) OffsetDateTime to,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        checkPage(page, size);
        if (from != null && to != null && !from.isBefore(to)) {
            throw invalid("from must precede to");
        }
        return EscrowResponses.Page.of(statement.page(UUID.fromString(caller.getName()), contractId, direction,
                from == null ? null : from.toInstant(), to == null ? null : to.toInstant(), page, size),
                EscrowResponses.Entry::of);
    }

    @GetMapping("/contracts/{contractId}")
    public EscrowResponses.ContractEscrow getContractEscrow(Authentication caller, @PathVariable UUID contractId) {
        String id = contractId.toString();
        boolean operator = caller.getAuthorities().stream().anyMatch(a -> a.getAuthority().equals("ROLE_OPERATOR"));
        return EscrowResponses.ContractEscrow.of(id,
                operator ? contractEscrow.forOperator(id) : contractEscrow.forParty(id, caller.getName()), operator);
    }

    @GetMapping("/failed-legs")
    public EscrowResponses.Page<EscrowResponses.FailedLeg> listFailedMoneyLegs(
            @RequestParam(required = false) FailedMoneyLeg.Kind kind,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        checkPage(page, size);
        return EscrowResponses.Page.of(failedLegs.execute(kind, page, size), EscrowResponses.FailedLeg::of);
    }

    private static void checkPage(int page, int size) {
        if (page < 0 || page > 10_000 || size < 1 || size > 100) {
            throw invalid("page must be 0 to 10000 and size 1 to 100");
        }
    }

    private static ApiException invalid(String message) {
        return new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", message);
    }
}
