package com.agricontract.contract.domain.model.milestone;

import java.time.Instant;
import java.util.Objects;

/**
 * The buyer's flag on a milestone (D80, D82) and, once the seller contested, the contest. contestedAt, contestedBy and
 * breachCaseId are null until then. A flag is an allegation: it has no money or reputation consequence. note and
 * responseNote are the optional words of the buyer and of the seller (D186), shown to whoever reads the milestone.
 */
public record MilestoneFlag(FlagIssueType issueType, Instant flaggedAt, Instant contestedAt, ContestedBy contestedBy,
                            String breachCaseId, String note, String responseNote) {
    public static final int MAX_NOTE = 1000;

    public MilestoneFlag {
        Objects.requireNonNull(issueType, "issueType");
        Objects.requireNonNull(flaggedAt, "flaggedAt");
        requireNote(note);
        requireNote(responseNote);
    }

    /** A flag without the parties' notes. */
    public MilestoneFlag(FlagIssueType issueType, Instant flaggedAt, Instant contestedAt, ContestedBy contestedBy,
                         String breachCaseId) {
        this(issueType, flaggedAt, contestedAt, contestedBy, breachCaseId, null, null);
    }

    /** 400 unless the note is absent (null) or 1 to 1000 characters with something in it. */
    public static void requireNote(String note) {
        if (note != null && (note.isBlank() || note.codePointCount(0, note.length()) > MAX_NOTE)) {
            throw new IllegalArgumentException("note must be 1 to " + MAX_NOTE + " characters");
        }
    }

    public boolean contested() {
        return contestedAt != null;
    }
}
