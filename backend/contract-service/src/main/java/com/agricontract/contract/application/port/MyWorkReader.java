package com.agricontract.contract.application.port;

import com.agricontract.contract.application.dto.MyWorkViews;
import com.agricontract.contract.domain.model.consent.SignerRole;

import java.time.LocalDate;
import java.util.List;

/** Reads across every contract {@code userId} is a party of (#1051); never a row of somebody else's contract. */
public interface MyWorkReader {

    /**
     * Milestones of ACTIVE and SETTLED contracts, and the settled ones of contracts that ended another way, whose
     * funding date is in from..to or whose expected delivery date is not after {@code to}. The caller moves the
     * delivery date by its delay days and applies {@code from}. role null: either side.
     */
    List<MyWorkViews.StoredMilestone> milestones(String userId, SignerRole role, LocalDate from, LocalDate to);

    /** Flags, breach cases and force majeure claims, the open ones first, then the newest. open null: both. */
    MyWorkViews.Page<MyWorkViews.StoredDispute> disputes(String userId, Boolean open, int page, int size);

    /** ACTIVE contracts with at least one open dispute. */
    long contractsInDispute(String userId);

    /** Evidence files with a known type and size, newest first; text is in the product, the other party or the name. */
    MyWorkViews.Page<MyWorkViews.FileRow> files(String userId, String text, int page, int size);
}
