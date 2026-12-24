package com.agricontract.user.application.dto;

import java.util.List;
import java.util.UUID;

// addOrganizationApplicationDocuments.
public record AddApplicationDocumentsCommand(String actorId, UUID idempotencyKey, String applicationId,
                                             List<String> documentIds) {
}
