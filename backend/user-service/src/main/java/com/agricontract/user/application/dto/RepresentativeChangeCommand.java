package com.agricontract.user.application.dto;

import java.util.List;
import java.util.UUID;

// submitRepresentativeChange.
public record RepresentativeChangeCommand(String actorId, UUID idempotencyKey, String newRepresentativeName,
                                          String newRepresentativeUserId, String newRepresentativeContact,
                                          List<String> documentIds) {
}
