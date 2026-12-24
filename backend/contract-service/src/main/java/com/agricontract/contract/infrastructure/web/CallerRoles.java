package com.agricontract.contract.infrastructure.web;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;

import java.util.Set;
import java.util.stream.Collectors;

/** The JWT roles without the ROLE_ prefix. It only translates; what a role may do is decided in application. */
final class CallerRoles {
    private static final String PREFIX = "ROLE_";

    private CallerRoles() {
    }

    static Set<String> of(Authentication caller) {
        return caller.getAuthorities().stream().map(GrantedAuthority::getAuthority)
                .filter(a -> a.startsWith(PREFIX)).map(a -> a.substring(PREFIX.length()))
                .collect(Collectors.toSet());
    }
}
