package com.agricontract.contract.application.dto;

import java.time.Instant;
import java.util.UUID;

/** D105, D137 termination commands. authTime: the caller's JWT auth_time (step-up), null if the gateway sent none. */
public final class TerminationCommands {
    private TerminationCommands() {
    }

    /** The statement version the party ticked and the signedContentHash shown with it. */
    public record Consent(String statementVersion, String presentedContentHash) {
    }

    /** The emailed code; the code is kept out of toString. */
    public record Code(UUID otpId, String otpCode, Instant authTime) {
        @Override
        public String toString() {
            return "Code[otpId=" + otpId + "]";
        }
    }

    public record ProposeMutual(String contractId, String actorId, UUID idempotencyKey, Consent consent) {
    }

    public record InitiateConfirmMutual(String contractId, String actorId, UUID idempotencyKey, Consent consent,
                                        Instant authTime) {
    }

    public record ConfirmMutual(String contractId, String actorId, UUID idempotencyKey, Code code) {
    }

    /** breachCaseId may be null; when given it must be the case of the decision. */
    public record InitiateExecute(String contractId, String actorId, UUID idempotencyKey,
                                  String attributionDecisionId, String breachCaseId, Consent consent,
                                  Instant authTime) {
    }

    public record Execute(String contractId, String actorId, UUID idempotencyKey, String attributionDecisionId,
                          String breachCaseId, Code code) {
    }
}
