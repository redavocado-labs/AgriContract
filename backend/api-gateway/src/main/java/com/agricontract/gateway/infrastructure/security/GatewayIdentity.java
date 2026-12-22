package com.agricontract.gateway.infrastructure.security;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.List;

/**
 * Who the caller is, as the gateway forwards it in X-User-*: the JWT subject, its application roles and the JWT
 * auth_time. Built once from a verified JWT; a websocket ticket carries the identity of the JWT it was issued for
 * (gateway design 2.1, D160).
 *
 * @param roles    application roles only, comma-separated (KeycloakRealmRoleConverter drops realm housekeeping roles)
 * @param authTime JWT auth_time in epoch seconds, or null when the token has none (password grant)
 */
public record GatewayIdentity(String userId, String roles, String authTime) {

    public static final String AUTH_TIME_CLAIM = "auth_time";

    public static GatewayIdentity of(JwtAuthenticationToken jwtAuth) {
        Jwt jwt = jwtAuth.getToken();
        String id = jwt.getSubject();
        if (id == null || id.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid token: Missing subject");
        }
        List<String> roleList = jwtAuth.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .filter(authority -> authority.startsWith(KeycloakRealmRoleConverter.ROLE_PREFIX))
                .map(authority -> authority.substring(KeycloakRealmRoleConverter.ROLE_PREFIX.length()))
                .toList();
        if (roleList.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Invalid token: No application role");
        }
        return new GatewayIdentity(id, String.join(",", roleList), authTimeEpochSeconds(jwt));
    }

    /**
     * JWT auth_time (when the user last entered the password) in epoch seconds, or null. Keycloak puts it in tokens
     * from the browser login (authorization code flow) but not in password-grant tokens; without it the header is
     * left out and a service that needs a fresh login (contract signing step-up) refuses.
     */
    private static String authTimeEpochSeconds(Jwt jwt) {
        Object authTime = jwt.getClaims().get(AUTH_TIME_CLAIM);
        if (authTime instanceof Instant instant) {
            return Long.toString(instant.getEpochSecond());
        }
        if (authTime instanceof Number number) {
            return Long.toString(number.longValue());
        }
        return null;
    }
}
