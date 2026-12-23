package com.agricontract.contract.domain.repository;

import com.agricontract.contract.domain.model.consent.SignerRole;
import com.agricontract.contract.domain.model.vo.ContractStatus;

import java.time.Instant;
import java.util.Objects;

/**
 * Which contracts of one participant to read; every field but {@code participantId} may be null (no restriction). The
 * list and the CSV export share it, so both always show the same contracts.
 *
 * @param role             the side the participant is on; null for either side
 * @param text             contained in the product name or the other party's organisation name, any case
 * @param counterpartyId   the other party as stored on the contract
 * @param createdFrom      inclusive
 * @param createdBefore    exclusive
 * @param needsMySignature true keeps the OFFERED/NEGOTIATING contracts whose current terms the participant has not
 *                         signed; false and null keep everything
 */
public record ContractFilter(String participantId, SignerRole role, ContractStatus status, String text,
                             String listingId, String counterpartyId, Instant createdFrom, Instant createdBefore,
                             Boolean needsMySignature) {

    public ContractFilter {
        Objects.requireNonNull(participantId, "participantId");
        text = text == null || text.isBlank() ? null : text.trim();
        if (createdFrom != null && createdBefore != null && !createdFrom.isBefore(createdBefore)) {
            throw new IllegalArgumentException("from must be before to");
        }
    }
}
