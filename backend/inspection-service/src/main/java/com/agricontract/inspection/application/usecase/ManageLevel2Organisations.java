package com.agricontract.inspection.application.usecase;

import com.agricontract.inspection.application.dto.Level2Operations.*;
import com.agricontract.inspection.application.exception.Level2OperationException;
import com.agricontract.inspection.application.port.*;
import java.time.Clock;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import static com.agricontract.inspection.application.exception.Level2OperationException.Code.*;

/** ADMIN mutations and signing-time reads, scoped to the current trusted caller. */
public final class ManageLevel2Organisations {
    private static final Set<String> SOURCES = Set.of("BOA_VIAS", "IAF_CERTSEARCH", "ILAC");
    private final Level2OrganisationRepository organisations;
    private final Level2OrganisationIdempotency idempotency;
    private final Level2Identity identity;
    private final TransactionRunner transactions;
    private final Clock clock;
    public ManageLevel2Organisations(Level2OrganisationRepository organisations, Level2OrganisationIdempotency idempotency,
            Level2Identity identity, TransactionRunner transactions, Clock clock) {
        this.organisations = organisations; this.idempotency = idempotency; this.identity = identity;
        this.transactions = transactions; this.clock = clock;
    }
    public List<Organisation> list() {
        boolean admin = Level2Access.authenticated(identity).hasRole("ADMIN");
        return transactions.inReadOnlyTransaction(() -> organisations.list(admin).stream()
                .map(row -> admin ? row : row.redacted()).toList());
    }
    public ActiveOrganisation active(String name) {
        Level2Access.require(identity, "INTERNAL_LEVEL2_LOOKUP");
        if (name == null) throw failure(VALIDATION_ERROR);
        text(name.strip(), 255);
        return transactions.inReadOnlyTransaction(() -> {
            var row = organisations.findActive(name.strip()).orElseThrow(() -> failure(LEVEL2_ORG_NOT_ALLOWED));
            return new ActiveOrganisation(row.organisationId(), row.name());
        });
    }
    public Organisation create(String key, Create command) {
        var actor = Level2Access.require(identity, "ADMIN");
        if (command == null) throw failure(VALIDATION_ERROR);
        text(command.name(), 255); email(command.requestEmail()); text(command.certificateNumber(), 100);
        source(command.lookupSource()); note(command.note());
        return write(actor.id(), key, "create", command, () -> {
            var row = new Organisation(UUID.randomUUID().toString(), command.name().strip(), true,
                    command.requestEmail(), command.certificateNumber(), command.lookupSource(), command.note(), clock.instant());
            organisations.insert(row);
            return organisations.findForUpdate(row.organisationId()).orElseThrow(() -> failure(LEVEL2_ORG_NOT_FOUND));
        });
    }
    public Organisation update(String id, String key, Update command) {
        var actor = Level2Access.require(identity, "ADMIN");
        Level2Access.id(id);
        if (command == null || command.requestEmail() == null || command.certificateNumber() == null
                || command.lookupSource() == null || command.note() == null || command.active() == null
                || !(command.requestEmail().present() || command.certificateNumber().present() || command.lookupSource().present()
                     || command.note().present() || command.active().present())) throw failure(VALIDATION_ERROR);
        if (command.requestEmail().present()) email(command.requestEmail().value());
        if (command.certificateNumber().present()) text(command.certificateNumber().value(), 100);
        if (command.lookupSource().present()) source(command.lookupSource().value());
        if (command.note().present()) note(command.note().value());
        if (command.active().present() && command.active().value() == null) throw failure(VALIDATION_ERROR);
        return write(actor.id(), key, "update:" + id, command, () -> {
            var previous = organisations.findForUpdate(id).orElseThrow(() -> failure(LEVEL2_ORG_NOT_FOUND));
            var row = new Organisation(previous.organisationId(), previous.name(), command.active().or(previous.active()),
                    command.requestEmail().or(previous.requestEmail()), command.certificateNumber().or(previous.certificateNumber()),
                    command.lookupSource().or(previous.lookupSource()), command.note().or(previous.note()), previous.addedAt());
            organisations.update(row);
            return row;
        });
    }
    private Organisation write(String actor, String key, String operation, Write command, Supplier<Organisation> action) {
        if (key == null || key.isBlank() || key.length() > 255) throw failure(VALIDATION_ERROR);
        if (actor.length() > 255) throw failure(FORBIDDEN);
        return transactions.inTransaction(() -> {
            String hash = idempotency.fingerprint(operation, command);
            var claim = idempotency.claim(actor, key, hash);
            if (!hash.equals(claim.requestHash())) throw failure(IDEMPOTENCY_KEY_REUSED);
            if (claim.response() != null) return claim.response();
            var result = action.get();
            idempotency.complete(actor, key, result);
            return result;
        });
    }
    private static void text(String value, int max) {
        if (value == null || value.isBlank() || value.length() > max) throw failure(VALIDATION_ERROR);
    }
    private static void email(String value) {
        if (value == null || value.length() > 254 || !value.matches("^[A-Za-z0-9!#$%&'*+/=?^_`{|}~-]+(?:\\.[A-Za-z0-9!#$%&'*+/=?^_`{|}~-]+)*@"
                + "[A-Za-z0-9](?:[A-Za-z0-9-]*[A-Za-z0-9])?(?:\\.[A-Za-z0-9](?:[A-Za-z0-9-]*[A-Za-z0-9])?)+$")) throw failure(VALIDATION_ERROR);
    }
    private static void source(String value) { if (value == null || !SOURCES.contains(value)) throw failure(VALIDATION_ERROR); }
    private static void note(String value) { if (value != null && value.length() > 1000) throw failure(VALIDATION_ERROR); }
    private static Level2OperationException failure(Level2OperationException.Code code) { return new Level2OperationException(code); }
}
