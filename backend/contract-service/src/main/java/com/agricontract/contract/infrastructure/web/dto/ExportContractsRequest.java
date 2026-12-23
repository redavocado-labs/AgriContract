package com.agricontract.contract.infrastructure.web.dto;

import com.agricontract.contract.domain.model.consent.SignerRole;
import com.agricontract.contract.domain.model.vo.ContractStatus;
import com.agricontract.contract.domain.repository.ContractFilter;
import jakarta.validation.constraints.Size;
import lombok.Data;
import org.springframework.format.annotation.DateTimeFormat;

import java.time.OffsetDateTime;
import java.util.Objects;
import java.util.UUID;

/** The filters of {@link ListContractsRequest}; the contract gives the export instants where the list takes days. */
@Data
public class ExportContractsRequest {
    private SignerRole role;
    private ContractStatus status;
    @Size(max = 100)
    private String q;
    private UUID listingId;
    private UUID counterpartyId;
    /** Created at or after. */
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME)
    private OffsetDateTime from;
    /** Created before. */
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME)
    private OffsetDateTime to;
    private Boolean needsMySignature;

    public ContractFilter toFilter(String participantId) {
        return new ContractFilter(participantId, role, status, q, Objects.toString(listingId, null),
                Objects.toString(counterpartyId, null), from == null ? null : from.toInstant(),
                to == null ? null : to.toInstant(), needsMySignature);
    }
}
