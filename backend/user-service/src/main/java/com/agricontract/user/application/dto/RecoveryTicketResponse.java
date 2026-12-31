package com.agricontract.user.application.dto;

import java.time.Instant;

// Contract RecoveryTicket.
public record RecoveryTicketResponse(String ticketId, Instant expiresAt) {
}
