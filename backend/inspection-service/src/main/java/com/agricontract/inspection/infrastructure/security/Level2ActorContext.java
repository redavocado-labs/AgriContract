package com.agricontract.inspection.infrastructure.security;

import com.agricontract.inspection.application.usecase.InitiateLevel2Inspection.Actor;
import com.agricontract.inspection.application.usecase.InitiateLevel2Inspection.ActorContext;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

/** Reads only the authentication established by the gateway filter. */
public class Level2ActorContext implements ActorContext {
    @Override public Actor current() {
        var authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !authentication.isAuthenticated()
                || authentication instanceof AnonymousAuthenticationToken) return null;
        boolean arbitrator = authentication.getAuthorities().stream()
                .anyMatch(a -> "ROLE_ARBITRATOR".equals(a.getAuthority()));
        return new Actor(authentication.getName(), arbitrator);
    }
}
