package com.agricontract.contract.application.dto;

import java.util.UUID;

public record ExecuteTerminationCommand(String contractId, String actorId, UUID idempotencyKey,
                                        String attributionDecisionId, String breachCaseId) {}
