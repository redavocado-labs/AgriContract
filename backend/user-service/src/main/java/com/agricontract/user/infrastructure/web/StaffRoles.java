package com.agricontract.user.infrastructure.web;

import com.agricontract.user.domain.model.vo.Role;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;

import java.util.Arrays;
import java.util.Set;
import java.util.stream.Collectors;

// The actorRole of a read-audit entry (#155): application roles from the token, sorted, without Keycloak defaults
// such as default-roles-agricontract.
final class StaffRoles {
    private static final String ROLE_PREFIX = "ROLE_";
    private static final Set<String> APP_ROLES = Arrays.stream(Role.values()).map(Enum::name)
            .collect(Collectors.toSet());

    private StaffRoles() {
    }

    static String of(Authentication authentication) {
        return authentication.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .filter(authority -> authority.startsWith(ROLE_PREFIX))
                .map(authority -> authority.substring(ROLE_PREFIX.length()))
                .filter(APP_ROLES::contains)
                .sorted()
                .collect(Collectors.joining(","));
    }
}
