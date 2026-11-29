package com.agricontract.inspection.application.usecase;

import com.agricontract.inspection.application.exception.Level2OperationException;
import com.agricontract.inspection.application.port.Level2Identity;
import com.agricontract.inspection.application.port.Level2Identity.Actor;
import java.util.UUID;
import static com.agricontract.inspection.application.exception.Level2OperationException.Code.*;

final class Level2Access {
    private Level2Access() { }
    static Actor authenticated(Level2Identity identity) {
        var actor = identity.current();
        if (actor == null || actor.id() == null || actor.id().isBlank()) throw new Level2OperationException(UNAUTHORIZED);
        return actor;
    }
    static Actor require(Level2Identity identity, String role) {
        var actor = authenticated(identity);
        if (!actor.hasRole(role)) throw new Level2OperationException(FORBIDDEN);
        return actor;
    }
    static void id(String value) {
        try {
            if (value == null || !UUID.fromString(value).toString().equalsIgnoreCase(value)) throw new IllegalArgumentException();
        } catch (IllegalArgumentException failure) { throw new Level2OperationException(VALIDATION_ERROR); }
    }
}
