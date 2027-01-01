package com.agricontract.contract.application.dto;

import com.agricontract.contract.domain.model.consent.SignerRole;
import com.agricontract.contract.domain.model.terms.VndAmount;

import java.time.Instant;
import java.util.List;

/** What the read operations of one contract return (#1052). */
public final class ContractReadViews {
    private ContractReadViews() {
    }

    /** ContractFileRow.kind. Only MILESTONE_EVIDENCE has a source now: contract documents come with #235. */
    public enum FileKind {
        CONTRACT_DOCUMENT,
        MILESTONE_EVIDENCE,
        INSPECTION_REPORT
    }

    /** In the order things happen, so that entries with the same time read naturally. */
    public enum TimelineType {
        OFFERED, TERMS_REVISED, SIGNED, DEPOSIT_LOCK_FAILED, DEPOSIT_LOCKED, ACTIVATED, FUNDING_FAILED,
        MILESTONE_FUNDED, WEIGHED, RECEIVED, CONFIRMED, FLAGGED, RESPONDED, INSPECTION_ASSIGNED, REPORT_CONFIRMED,
        DECIDED, CONTESTED, FINALIZED, FORCE_MAJEURE_CLAIMED, FORCE_MAJEURE_DECIDED, SETTLED, TERMINATION_PROPOSED,
        REPLACEMENT_PROPOSED, TERMINATED, SUPERSEDED, WITHDRAWN
    }

    public enum TimelineActor {
        BUYER, SELLER, SYSTEM, INSPECTOR, ARBITRATOR, OPERATOR;

        public static TimelineActor of(SignerRole party) {
            return party == null ? SYSTEM : valueOf(party.name());
        }
    }

    /** milestoneIndex and amount are null when the entry has none. */
    public record TimelineEntry(Instant at, TimelineType type, TimelineActor actor, Integer milestoneIndex,
                                VndAmount amount) {
    }

    /** field is a JSON Pointer into the terms; from null: added, to null: removed. */
    public record TermsChange(String field, String from, String to) {
    }

    public record TermsRevisionView(Instant revisedAt, SignerRole revisedBy, List<TermsChange> changes) {
    }

    /** phone and address are null when user-service has none. */
    public record CounterpartyContact(String organizationName, String phone, String address) {
        /** The phone and the address never reach a log line. */
        @Override
        public String toString() {
            return "CounterpartyContact[organizationName=" + organizationName + "]";
        }
    }
}
