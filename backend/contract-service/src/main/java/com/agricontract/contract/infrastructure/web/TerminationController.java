package com.agricontract.contract.infrastructure.web;

import com.agricontract.contract.application.dto.TerminationCommands;
import com.agricontract.contract.application.exception.UnauthorizedContractActionException;
import com.agricontract.contract.application.usecase.ExecuteTerminationUseCase;
import com.agricontract.contract.application.usecase.MutualTerminationUseCases;
import com.agricontract.contract.infrastructure.config.GatewayAuthDetails;
import com.agricontract.contract.infrastructure.web.dto.ContractConsentInput;
import com.agricontract.contract.infrastructure.web.dto.InitiateSignResponse;
import com.agricontract.contract.infrastructure.web.dto.VerifyOtpAndSignRequest;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.ObjectReader;
import io.swagger.v3.oas.annotations.Operation;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.UUID;

/**
 * Contract termination by the parties (D105, D137, golden-flow-api termination/*). BUYER or SELLER only; every other
 * role is 403 here, before the use case. The two steps that end the contract take the code their initiate step mailed.
 */
@RestController
@RequestMapping(path = "/api/v1/contracts/{contractId}/termination")
public class TerminationController {
    private final MutualTerminationUseCases mutual;
    private final ExecuteTerminationUseCase breach;
    private final ObjectMapper json;

    public TerminationController(MutualTerminationUseCases mutual, ExecuteTerminationUseCase breach,
                                 ObjectMapper json) {
        this.mutual = mutual;
        this.breach = breach;
        this.json = json;
    }

    /** Records a proposal to end the contract by agreement and mails the other party; it lapses in 3 business days. */
    @PostMapping(path = "/mutual/propose", consumes = MediaType.APPLICATION_JSON_VALUE)
    @Operation(operationId = "proposeMutualTermination",
            summary = "Party: propose to end the contract by mutual agreement")
    public ResponseEntity<Void> proposeMutual(@PathVariable UUID contractId,
                                              @RequestHeader("Idempotency-Key") UUID idempotencyKey,
                                              @RequestBody String body, Authentication auth) {
        requireParty(auth);
        ContractConsentInput request = read(body, ContractConsentInput.class);
        mutual.propose(new TerminationCommands.ProposeMutual(contractId.toString(), auth.getName(), idempotencyKey,
                consent(request.consentStatementVersion(), request.presentedContentHash())));
        return ResponseEntity.noContent().build();
    }

    @PostMapping(path = "/mutual/confirm/initiate", consumes = MediaType.APPLICATION_JSON_VALUE)
    @Operation(operationId = "confirmMutualTerminationInitiate",
            summary = "Party: accept the other party's proposal (checkbox + fresh login + emailed code)")
    public ResponseEntity<InitiateSignResponse> initiateConfirmMutual(
            @PathVariable UUID contractId, @RequestHeader("Idempotency-Key") UUID idempotencyKey,
            @RequestBody String body, Authentication auth) {
        requireParty(auth);
        ContractConsentInput request = read(body, ContractConsentInput.class);
        return ResponseEntity.ok(InitiateSignResponse.from(mutual.initiateConfirm(
                new TerminationCommands.InitiateConfirmMutual(contractId.toString(), auth.getName(), idempotencyKey,
                        consent(request.consentStatementVersion(), request.presentedContentHash()),
                        authTime(auth)))));
    }

    /** The code of the other party: no-fault termination, money goes back, TERMINATED once escrow clears the lock. */
    @PostMapping(path = "/mutual/confirm", consumes = MediaType.APPLICATION_JSON_VALUE)
    @Operation(operationId = "confirmMutualTermination",
            summary = "Party: end the contract by agreement with the emailed code")
    public ResponseEntity<Void> confirmMutual(@PathVariable UUID contractId,
                                              @RequestHeader("Idempotency-Key") UUID idempotencyKey,
                                              @RequestBody String body, Authentication auth) {
        requireParty(auth);
        VerifyOtpAndSignRequest request = read(body, VerifyOtpAndSignRequest.class);
        mutual.confirm(new TerminationCommands.ConfirmMutual(contractId.toString(), auth.getName(), idempotencyKey,
                new TerminationCommands.Code(request.otpId(), request.otpCode(), authTime(auth))));
        return ResponseEntity.noContent().build();
    }

    /** executeTerminationInitiate body: ContractConsentInput plus the decision; unknown fields are refused. */
    public record InitiateExecuteRequest(String consentStatementVersion, String presentedContentHash,
                                         UUID attributionDecisionId, UUID breachCaseId) {
        public InitiateExecuteRequest {
            new ContractConsentInput(consentStatementVersion, presentedContentHash);
            if (attributionDecisionId == null) {
                throw new IllegalArgumentException("attributionDecisionId is required");
            }
        }
    }

    @PostMapping(path = "/execute/initiate", consumes = MediaType.APPLICATION_JSON_VALUE)
    @Operation(operationId = "executeTerminationInitiate",
            summary = "Injured party: ask to terminate for breach (checkbox + fresh login + emailed code)")
    public ResponseEntity<InitiateSignResponse> initiateExecute(
            @PathVariable UUID contractId, @RequestHeader("Idempotency-Key") UUID idempotencyKey,
            @RequestBody String body, Authentication auth) {
        requireParty(auth);
        InitiateExecuteRequest request = read(body, InitiateExecuteRequest.class);
        return ResponseEntity.ok(InitiateSignResponse.from(breach.initiate(
                new TerminationCommands.InitiateExecute(contractId.toString(), auth.getName(), idempotencyKey,
                        request.attributionDecisionId().toString(), text(request.breachCaseId()),
                        consent(request.consentStatementVersion(), request.presentedContentHash()),
                        authTime(auth)))));
    }

    /** TerminationExecuteRequest; the code is kept out of toString. */
    public record ExecuteRequest(String terminationType, UUID attributionDecisionId, UUID breachCaseId, UUID otpId,
                                 String otpCode) {
        public ExecuteRequest {
            if (!"TERMINATION_FOR_BREACH".equals(terminationType) || attributionDecisionId == null) {
                throw new IllegalArgumentException("TERMINATION_FOR_BREACH and attributionDecisionId are required.");
            }
            new VerifyOtpAndSignRequest(otpId, otpCode);
        }

        @Override
        public String toString() {
            return "ExecuteRequest[attributionDecisionId=" + attributionDecisionId + ", otpId=" + otpId + "]";
        }
    }

    @PostMapping(path = "/execute", consumes = MediaType.APPLICATION_JSON_VALUE)
    @Operation(operationId = "executeTermination",
            summary = "Injured party: terminate based on a final fault decision with the emailed code")
    public ResponseEntity<Void> execute(@PathVariable UUID contractId, @RequestHeader("Idempotency-Key") UUID key,
                                        @RequestBody String body, Authentication auth) {
        requireParty(auth);
        ExecuteRequest request = read(body, ExecuteRequest.class);
        breach.execute(new TerminationCommands.Execute(contractId.toString(), auth.getName(), key,
                request.attributionDecisionId().toString(), text(request.breachCaseId()),
                new TerminationCommands.Code(request.otpId(), request.otpCode(), authTime(auth))));
        return ResponseEntity.noContent().build();
    }

    static void requireParty(Authentication auth) {
        boolean party = auth.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .anyMatch(role -> role.equals("ROLE_BUYER") || role.equals("ROLE_SELLER"));
        if (!party) {
            throw new UnauthorizedContractActionException("Only BUYER or SELLER can end a contract.");
        }
    }

    private static TerminationCommands.Consent consent(String version, String hash) {
        return new TerminationCommands.Consent(version, hash);
    }

    private static String text(UUID id) {
        return id == null ? null : id.toString();
    }

    private static Instant authTime(Authentication auth) {
        return auth.getDetails() instanceof GatewayAuthDetails details ? details.authTime() : null;
    }

    /** Unknown fields are refused. Never echoes the body: it may hold the code. */
    private <T> T read(String body, Class<T> type) {
        ObjectReader reader = json.readerFor(type).with(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES);
        try {
            return reader.readValue(body);
        } catch (JsonProcessingException unreadable) {
            if (unreadable.getCause() instanceof IllegalArgumentException invalid) {
                throw invalid;
            }
            throw new IllegalArgumentException("Body is not a valid " + type.getSimpleName() + ": "
                    + unreadable.getOriginalMessage(), unreadable);
        }
    }
}
