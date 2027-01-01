package com.agricontract.audit.infrastructure.web;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;

import java.security.Principal;
import java.util.Set;

/** The caller {@link GatewayIdentityFilter} accepted, as the servlet API: the shared DeadLetterController (#258) reads it there. */
class GatewayUserRequest extends HttpServletRequestWrapper {

    private final String userId;
    private final Set<String> roles;

    GatewayUserRequest(HttpServletRequest request, String userId, Set<String> roles) {
        super(request);
        this.userId = userId;
        this.roles = roles;
    }

    @Override
    public Principal getUserPrincipal() {
        return () -> userId;
    }

    @Override
    public String getRemoteUser() {
        return userId;
    }

    @Override
    public boolean isUserInRole(String role) {
        return roles.contains(role);
    }
}
