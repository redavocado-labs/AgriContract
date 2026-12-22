package com.agricontract.gateway.infrastructure.security;

import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

import java.util.Arrays;
import java.util.List;

/** A websocket handshake authenticated by a redeemed ticket: the identity of the JWT the ticket was issued for. */
public class WebSocketTicketAuthentication extends AbstractAuthenticationToken {

    private final GatewayIdentity identity;

    public WebSocketTicketAuthentication(GatewayIdentity identity) {
        super(authorities(identity));
        this.identity = identity;
        setAuthenticated(true);
    }

    public GatewayIdentity identity() {
        return identity;
    }

    @Override
    public Object getCredentials() {
        return "";
    }

    @Override
    public Object getPrincipal() {
        return identity.userId();
    }

    private static List<GrantedAuthority> authorities(GatewayIdentity identity) {
        return Arrays.stream(identity.roles().split(","))
                .<GrantedAuthority>map(role -> new SimpleGrantedAuthority(KeycloakRealmRoleConverter.ROLE_PREFIX + role))
                .toList();
    }
}
