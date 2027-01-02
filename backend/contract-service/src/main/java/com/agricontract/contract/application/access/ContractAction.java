package com.agricontract.contract.application.access;

import com.agricontract.contract.application.exception.UnauthorizedContractActionException;

import java.util.Set;

/**
 * Who may ask for what, by role, with no fallback (data-governance §5.4: ADMIN never acts for OPERATOR or ARBITRATOR).
 * It is separate from the use case that does the work because the API order is role (403), then the contract or case
 * (404, 403), then the body (400): the role is refused before the request body is even read. Whether the caller is a
 * party of that contract stays in each use case. Reads whose answer depends on the role (getContract, getBreachCase,
 * getMilestone, evidence bytes) take the roles themselves.
 */
public enum ContractAction {
    OFFER_CONTRACT("Only a BUYER can offer a contract.", "BUYER"),
    REVISE_TERMS("Only BUYER or SELLER can revise contract terms.", "BUYER", "SELLER"),
    WITHDRAW_OFFER("Only BUYER or SELLER can withdraw an offer.", "BUYER", "SELLER"),
    EXPORT_CONTRACTS("Only BUYER or SELLER can export contracts.", "BUYER", "SELLER"),
    SIGN_CONTRACT("Only BUYER or SELLER can sign a contract.", "BUYER", "SELLER"),
    RETRY_DEPOSIT_LOCK("Only OPERATOR can retry a deposit lock.", "OPERATOR"),
    CANCEL_ACTIVATION("Only BUYER or SELLER can cancel a contract.", "BUYER", "SELLER"),
    END_CONTRACT("Only BUYER or SELLER can end a contract.", "BUYER", "SELLER"),
    RETRY_REMEDY_LEGS("Only OPERATOR can retry remedy legs.", "OPERATOR"),
    RETRY_MILESTONE_FUNDING("Only OPERATOR can retry milestone funding.", "OPERATOR"),
    READ_FUNDING_FAILURES("Only OPERATOR can read the failed milestone funding queue.", "OPERATOR"),
    UPLOAD_EVIDENCE("Only BUYER or SELLER can upload milestone evidence.", "BUYER", "SELLER"),
    DECLARE_WEIGHT("Only the SELLER can declare the weight.", "SELLER"),
    RECORD_RECEIPT("Only the BUYER can record the receipt.", "BUYER"),
    CONFIRM_RECEIPT("Only the BUYER can confirm the receipt.", "BUYER"),
    FLAG_MILESTONE("Only the BUYER can flag a milestone.", "BUYER"),
    RESPOND_TO_FLAG("Only the SELLER can respond to a flag.", "SELLER"),
    END_DISPUTE("Only BUYER or SELLER can end a milestone dispute.", "BUYER", "SELLER"),
    REPORT_BREACH("Only the BUYER or the SELLER can report a breach.", "BUYER", "SELLER"),
    REVIEW_BREACH_CASE("Only an ARBITRATOR can review a breach case.", "ARBITRATOR"),
    RESOLVE_BREACH_CASE("Only an ARBITRATOR can resolve a breach case.", "ARBITRATOR"),
    CONTEST_DECISION("Only the BUYER or the SELLER can contest a breach decision.", "BUYER", "SELLER"),
    ADD_CONTEST_EVIDENCE("Only the BUYER or the SELLER can add contest evidence.", "BUYER", "SELLER"),
    READ_BREACH_QUEUE("Only an ARBITRATOR can read the breach case queue.", "ARBITRATOR"),
    CLAIM_FORCE_MAJEURE("Only the SELLER can claim force majeure.", "SELLER"),
    RESOLVE_FORCE_MAJEURE("Only an ARBITRATOR can decide a force majeure claim.", "ARBITRATOR"),
    READ_FORCE_MAJEURE_QUEUE("Only an ARBITRATOR can read the force majeure queue.", "ARBITRATOR"),
    READ_OWN_WORK("Only BUYER or SELLER has a work list.", "BUYER", "SELLER"),
    READ_CONTRACT_FILES("Only the parties or an ARBITRATOR can list a contract's files.", "BUYER", "SELLER",
            "ARBITRATOR"),
    READ_TIMELINE("Only the parties, an ARBITRATOR or an OPERATOR can read a contract's timeline.", "BUYER", "SELLER",
            "ARBITRATOR", "OPERATOR"),
    READ_TERMS_REVISIONS("Only BUYER or SELLER can read the terms revisions.", "BUYER", "SELLER"),
    READ_COUNTERPARTY_CONTACT("Only BUYER or SELLER can read the other party's contact.", "BUYER", "SELLER"),
    READ_CONTRACT_BREACH_CASES("Only the parties, an OPERATOR or an ARBITRATOR can list a contract's breach cases.",
            "BUYER", "SELLER", "OPERATOR", "ARBITRATOR");

    private final String refusal;
    private final Set<String> allowedRoles;

    ContractAction(String refusal, String... allowedRoles) {
        this.refusal = refusal;
        this.allowedRoles = Set.of(allowedRoles);
    }

    /** Refuses (403) a caller holding none of the allowed roles; roles come without the ROLE_ prefix. */
    public void requireAllowed(Set<String> callerRoles) {
        if (callerRoles.stream().noneMatch(allowedRoles::contains)) {
            throw new UnauthorizedContractActionException(refusal);
        }
    }
}
