package com.agricontract.contract.infrastructure.web.dto;

import com.agricontract.contract.common.PaginatedRequest;
import com.agricontract.contract.domain.model.consent.SignerRole;
import com.agricontract.contract.domain.model.vo.ContractStatus;
import com.agricontract.contract.domain.repository.ContractFilter;
import jakarta.validation.constraints.Size;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Objects;
import java.util.UUID;

@Data
@EqualsAndHashCode(callSuper = true)
@NoArgsConstructor
public class ListContractsRequest extends PaginatedRequest {
    private static final ZoneId VIETNAM = ZoneId.of("Asia/Ho_Chi_Minh");

    /** BUYER or SELLER; without it, the contracts of either side. */
    private SignerRole role;
    private ContractStatus status;
    @Size(min = 1, max = 100)
    private String q;
    private UUID listingId;
    private UUID counterpartyId;
    /** Creation day in Vietnam, both ends included. */
    private LocalDate from;
    private LocalDate to;
    private Boolean needsMySignature;

    public ContractFilter toFilter(String participantId) {
        Instant start = from == null ? null : from.atStartOfDay(VIETNAM).toInstant();
        Instant end = to == null ? null : to.plusDays(1).atStartOfDay(VIETNAM).toInstant();
        return new ContractFilter(participantId, role, status, q, Objects.toString(listingId, null),
                Objects.toString(counterpartyId, null), start, end, needsMySignature);
    }
}
