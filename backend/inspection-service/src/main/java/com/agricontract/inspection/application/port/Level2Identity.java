package com.agricontract.inspection.application.port;

import java.util.Set;

public interface Level2Identity {
    /** Read the current trusted security context on every invocation, including non-HTTP invocations. */
    Actor current();
    record Actor(String id, Set<String> roles) {
        public Actor { roles = Set.copyOf(roles); }
        public boolean hasRole(String role) { return roles.contains(role); }
    }
}
