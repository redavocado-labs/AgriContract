package com.agricontract.inspection.infrastructure.security;

import com.agricontract.inspection.application.exception.Level2IntakeException;
import com.agricontract.inspection.application.port.Level2ReviewContracts;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

@Component
public class Level2Operator implements Level2ReviewContracts.Operator {
    @Override public String requireOperator() {
        var auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated() || auth instanceof AnonymousAuthenticationToken)
            throw new Level2IntakeException(401, "UNAUTHORIZED");
        if (auth.getAuthorities().stream().noneMatch(a -> a.getAuthority().equals("ROLE_OPERATOR")))
            throw new Level2IntakeException(403, "FORBIDDEN");
        try {
            if (!java.util.UUID.fromString(auth.getName()).toString().equals(auth.getName())) throw new IllegalArgumentException();
        } catch (IllegalArgumentException invalid) { throw new Level2IntakeException(403, "FORBIDDEN"); }
        return auth.getName();
    }
}
