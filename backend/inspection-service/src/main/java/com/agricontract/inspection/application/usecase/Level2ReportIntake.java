package com.agricontract.inspection.application.usecase;

import com.agricontract.inspection.application.dto.Email;
import com.agricontract.inspection.application.port.Level2IntakeStore;
import com.agricontract.inspection.application.port.Level2IntakeStore.*;
import com.agricontract.inspection.application.port.TransactionRunner;
import java.util.UUID;

/** File identity, frozen evidence and pending report commit together. No report event is emitted here. */
public final class Level2ReportIntake {
    public interface ReadyFiles { String hashReadyBytes(String fileId); }
    private final Level2IntakeStore store;
    private final ReadyFiles files;
    private final TransactionRunner transactions;
    public Level2ReportIntake(Level2IntakeStore store, ReadyFiles files, TransactionRunner transactions) {
        this.store = store; this.files = files; this.transactions = transactions;
    }
    public void attachment(String eventId, String fileId, Email email, String sourceJson) {
        // Do not commit the receipt independently of a caller's transaction or hold its locks during HTTP.
        transactions.requireNoTransaction();
        if (transactions.inReadOnlyTransaction(() -> store.fileClaimed(fileId))) return;
        String hash;
        try {
            hash = files.hashReadyBytes(fileId);
        } catch (RuntimeException failure) {
            // A concurrent delivery may have committed while this download was in flight.
            if (transactions.inReadOnlyTransaction(() -> store.fileClaimed(fileId))) return;
            throw failure;
        }
        transactions.inReadCommittedTransaction(() -> {
            if (!store.claimFile(fileId, eventId)) return;
            var candidates = new java.util.ArrayList<>(store.matchingCandidates("CASE_ID_CONFIRMED"));
            candidates.addAll(store.matchingCandidates("REPORT_UNDER_REVIEW"));
            var match = Level2EmailMatching.attachment(candidates,
                    email.senderDomain(), email.subject()).orElse(null);
            store.insertPending(UUID.randomUUID().toString(), fileId, hash, email, sourceJson, match);
        });
    }
    public void notice(String eventId, Email email, String snippet, String sourceJson) {
        transactions.inReadCommittedTransaction(() -> store.insertNotice(eventId, email, snippet, sourceJson));
    }
}
