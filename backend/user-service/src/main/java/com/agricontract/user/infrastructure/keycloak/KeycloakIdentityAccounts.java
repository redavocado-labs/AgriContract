package com.agricontract.user.infrastructure.keycloak;

import com.agricontract.user.application.exception.IdentityAccountExistsException;
import com.agricontract.user.application.exception.IdentityProviderUnavailableException;
import com.agricontract.user.application.port.IdentityAccounts;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import java.time.Clock;
import java.net.URI;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

/**
 * Keycloak Admin REST API as the service account of client "user-service", which holds only realm-management
 * view-users and manage-users (D59). Those roles cannot list a role's members, so candidates are the unverified users,
 * each then checked for a BUYER or SELLER realm role. Nor can they read a realm role by name (view-realm), so a staff
 * role is taken from the account's available role mappings. Logs and exceptions never carry the token or the secret.
 */
@Component
@EnableConfigurationProperties(KeycloakProperties.class)
public class KeycloakIdentityAccounts implements IdentityAccounts {
    static final int CONNECT_TIMEOUT_MS = 1000;
    static final int READ_TIMEOUT_MS = 5000;
    static final int PAGE_SIZE = 100;
    private static final Set<String> SELF_REGISTERED_ROLES = Set.of("BUYER", "SELLER");
    private static final String UPDATE_PASSWORD = "UPDATE_PASSWORD";
    private static final String PASSWORD = "password";
    // Renew a little before expiry so a token never runs out between the check and the call.
    private static final long TOKEN_MARGIN_SECONDS = 30;

    private final RestClient restClient;
    private final KeycloakProperties properties;
    private final Clock clock;
    private String token;
    private Instant tokenExpiresAt = Instant.EPOCH;

    @Autowired
    public KeycloakIdentityAccounts(RestClient.Builder builder, KeycloakProperties properties, Clock clock) {
        this(builder.clone().baseUrl(properties.url()).requestFactory(timeouts()).build(), properties, clock);
    }

    KeycloakIdentityAccounts(RestClient restClient, KeycloakProperties properties, Clock clock) {
        this.restClient = restClient;
        this.properties = properties;
        this.clock = clock;
    }

    private static SimpleClientHttpRequestFactory timeouts() {
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(CONNECT_TIMEOUT_MS);
        requestFactory.setReadTimeout(READ_TIMEOUT_MS);
        return requestFactory;
    }

    @Override
    public List<String> unverifiedSelfRegisteredCreatedBefore(Instant cutoff) {
        List<String> due = new ArrayList<>();
        try {
            for (int first = 0; ; first += PAGE_SIZE) {
                int from = first;
                KeycloakUser[] page = authorized(bearer -> restClient.get()
                        .uri("/admin/realms/{realm}/users?emailVerified=false&briefRepresentation=false"
                                + "&first={first}&max={max}", properties.realm(), from, PAGE_SIZE)
                        .header("Authorization", bearer)
                        .retrieve()
                        .body(KeycloakUser[].class));
                if (page == null) {
                    break;
                }
                for (KeycloakUser user : page) {
                    if (user.isUnverifiedAndCreatedBefore(cutoff) && hasSelfRegisteredRole(user.id())) {
                        due.add(user.id());
                    }
                }
                if (page.length < PAGE_SIZE) {
                    break;
                }
            }
        } catch (RestClientException e) {
            throw unavailable("list unverified users", e);
        }
        return due;
    }

    @Override
    public void markEmailVerified(String userId) {
        try {
            authorized(bearer -> restClient.put()
                    .uri("/admin/realms/{realm}/users/{id}", properties.realm(), userId)
                    .header("Authorization", bearer)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of("emailVerified", true))
                    .retrieve()
                    .toBodilessEntity());
        } catch (RestClientException e) {
            throw unavailable("mark email verified", e);
        }
    }

    // The password goes first: whoever knows it could otherwise sign in again right after the logout.
    @Override
    public void moveLogin(String userId, String newEmail) {
        requireEmailFree(userId, newEmail);
        removePassword(userId);
        logout(userId);
        changeEmail(userId, newEmail);
    }

    private void requireEmailFree(String userId, String email) {
        if (!otherHolders(email, userId).isEmpty()) {
            throw new IdentityAccountExistsException();
        }
    }

    private List<KeycloakUser> otherHolders(String email, String userId) {
        try {
            KeycloakUser[] holders = authorized(bearer -> restClient.get()
                    .uri("/admin/realms/{realm}/users?exact=true&briefRepresentation=false&email={email}",
                            properties.realm(), email)
                    .header("Authorization", bearer)
                    .retrieve()
                    .body(KeycloakUser[].class));
            return holders == null ? List.of()
                    : Arrays.stream(holders).filter(holder -> !userId.equals(holder.id())).toList();
        } catch (RestClientException e) {
            throw unavailable("look up the new email", e);
        }
    }

    // The same test as unverifiedSelfRegisteredCreatedBefore, for a cutoff that will come.
    @Override
    public EmailHolder otherHolderOf(String email, String userId) {
        List<KeycloakUser> holders = otherHolders(email, userId);
        if (holders.isEmpty()) {
            return EmailHolder.NONE;
        }
        try {
            return holders.stream().allMatch(holder -> holder.isUnverifiedAndCreatedBefore(Instant.MAX)
                    && hasSelfRegisteredRole(holder.id()))
                    ? EmailHolder.UNVERIFIED_SELF_REGISTERED : EmailHolder.PERMANENT;
        } catch (HttpClientErrorException.NotFound purgedMeanwhile) {
            return EmailHolder.NONE;
        } catch (RestClientException e) {
            throw unavailable("read the roles of the login with the new email", e);
        }
    }

    private void removePassword(String userId) {
        try {
            KeycloakCredential[] credentials = authorized(bearer -> restClient.get()
                    .uri("/admin/realms/{realm}/users/{id}/credentials", properties.realm(), userId)
                    .header("Authorization", bearer)
                    .retrieve()
                    .body(KeycloakCredential[].class));
            if (credentials == null) {
                return;
            }
            for (KeycloakCredential credential : credentials) {
                if (PASSWORD.equals(credential.type())) {
                    authorized(bearer -> restClient.delete()
                            .uri("/admin/realms/{realm}/users/{id}/credentials/{credentialId}", properties.realm(),
                                    userId, credential.id())
                            .header("Authorization", bearer)
                            .retrieve()
                            .toBodilessEntity());
                }
            }
        } catch (RestClientException e) {
            throw unavailable("remove the password", e);
        }
    }

    private void changeEmail(String userId, String newEmail) {
        try {
            authorized(bearer -> restClient.put()
                    .uri("/admin/realms/{realm}/users/{id}", properties.realm(), userId)
                    .header("Authorization", bearer)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of("email", newEmail, "emailVerified", true))
                    .retrieve()
                    .toBodilessEntity());
        } catch (HttpClientErrorException.Conflict exists) {
            throw new IdentityAccountExistsException();
        } catch (RestClientException e) {
            throw unavailable("change email", e);
        }
    }

    @Override
    public void delete(String userId) {
        try {
            authorized(bearer -> restClient.delete()
                    .uri("/admin/realms/{realm}/users/{id}", properties.realm(), userId)
                    .header("Authorization", bearer)
                    .retrieve()
                    .toBodilessEntity());
        } catch (HttpClientErrorException.NotFound alreadyGone) {
            // Deleted by an earlier run whose profile delete did not commit, or by an admin.
        } catch (RestClientException e) {
            throw unavailable("delete user", e);
        }
    }

    @Override
    public String createStaffAccount(String email, String displayName, String realmRole) {
        String userId;
        try {
            ResponseEntity<Void> created = restClient.post()
                    .uri("/admin/realms/{realm}/users", properties.realm())
                    .header("Authorization", bearer())
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of("username", email, "email", email, "emailVerified", true, "enabled", true,
                            "firstName", displayName, "requiredActions", List.of(UPDATE_PASSWORD)))
                    .retrieve()
                    .toBodilessEntity();
            userId = idFromLocation(created.getHeaders().getLocation());
        } catch (HttpClientErrorException.Conflict exists) {
            throw new IdentityAccountExistsException();
        } catch (RestClientException e) {
            throw unavailable("create staff user", e);
        }
        try {
            KeycloakRole role = availableRealmRole(userId, realmRole);
            restClient.post()
                    .uri("/admin/realms/{realm}/users/{id}/role-mappings/realm", properties.realm(), userId)
                    .header("Authorization", bearer())
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(List.of(role))
                    .retrieve()
                    .toBodilessEntity();
        } catch (RuntimeException e) {
            // No account without its role: remove the half-created login before failing.
            try {
                delete(userId);
            } catch (RuntimeException cleanupFailed) {
                // The original failure is the one to report.
            }
            throw e instanceof RestClientException rest ? unavailable("map staff role", rest) : e;
        }
        return userId;
    }

    @Override
    public void sendSetPasswordEmail(String userId) {
        try {
            restClient.put()
                    .uri("/admin/realms/{realm}/users/{id}/execute-actions-email", properties.realm(), userId)
                    .header("Authorization", bearer())
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(List.of(UPDATE_PASSWORD))
                    .retrieve()
                    .toBodilessEntity();
        } catch (RestClientException e) {
            throw unavailable("send set-password email", e);
        }
    }

    @Override
    public void disableAndLogout(String userId) {
        setEnabled(userId, false);
        logout(userId);
    }

    private void logout(String userId) {
        try {
            authorized(bearer -> restClient.post()
                    .uri("/admin/realms/{realm}/users/{id}/logout", properties.realm(), userId)
                    .header("Authorization", bearer)
                    .retrieve()
                    .toBodilessEntity());
        } catch (RestClientException e) {
            throw unavailable("log out user", e);
        }
    }

    @Override
    public void enable(String userId) {
        setEnabled(userId, true);
    }

    private void setEnabled(String userId, boolean enabled) {
        try {
            restClient.put()
                    .uri("/admin/realms/{realm}/users/{id}", properties.realm(), userId)
                    .header("Authorization", bearer())
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of("enabled", enabled))
                    .retrieve()
                    .toBodilessEntity();
        } catch (RestClientException e) {
            throw unavailable(enabled ? "enable user" : "disable user", e);
        }
    }

    private KeycloakRole availableRealmRole(String userId, String name) {
        KeycloakRole[] available = restClient.get()
                .uri("/admin/realms/{realm}/users/{id}/role-mappings/realm/available", properties.realm(), userId)
                .header("Authorization", bearer())
                .retrieve()
                .body(KeycloakRole[].class);
        if (available != null) {
            for (KeycloakRole role : available) {
                if (name.equals(role.name())) {
                    return role;
                }
            }
        }
        throw new IdentityProviderUnavailableException("Keycloak has no realm role " + name, null);
    }

    private static String idFromLocation(URI location) {
        String path = location == null ? null : location.getPath();
        if (path == null || path.lastIndexOf('/') < 0) {
            throw new IdentityProviderUnavailableException("Keycloak returned no location for the new user", null);
        }
        return path.substring(path.lastIndexOf('/') + 1);
    }

    // Direct realm roles: the registration provider (D47) maps BUYER or SELLER directly; staff never have them.
    private boolean hasSelfRegisteredRole(String userId) {
        KeycloakRole[] roles = authorized(bearer -> restClient.get()
                .uri("/admin/realms/{realm}/users/{id}/role-mappings/realm", properties.realm(), userId)
                .header("Authorization", bearer)
                .retrieve()
                .body(KeycloakRole[].class));
        if (roles == null) {
            return false;
        }
        for (KeycloakRole role : roles) {
            if (SELF_REGISTERED_ROLES.contains(role.name())) {
                return true;
            }
        }
        return false;
    }

    // #993: Keycloak can reject a token before its local expiry (keys rotated, secret or session revoked). A 401 drops
    // the cached token and the call is made once more with a new one; every call here is idempotent (GET, PUT of a
    // flag, DELETE, logout) and a 401 did nothing, so the repeat cannot do anything twice. A second 401 is a real
    // failure.
    private <T> T authorized(Function<String, T> call) {
        String bearer = bearer();
        try {
            return call.apply(bearer);
        } catch (HttpClientErrorException.Unauthorized rejected) {
            forget(bearer);
            return call.apply(bearer());
        }
    }

    // Only the rejected token: another thread may already have fetched a fresh one.
    private synchronized void forget(String rejectedBearer) {
        if (token != null && rejectedBearer.equals("Bearer " + token)) {
            token = null;
        }
    }

    private synchronized String bearer() {
        Instant now = Instant.now(clock);
        if (token == null || !now.isBefore(tokenExpiresAt)) {
            var form = new LinkedMultiValueMap<String, String>();
            form.add("grant_type", "client_credentials");
            form.add("client_id", properties.clientId());
            form.add("client_secret", properties.clientSecret());
            TokenResponse response = restClient.post()
                    .uri("/realms/{realm}/protocol/openid-connect/token", properties.realm())
                    .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                    .body(form)
                    .retrieve()
                    .body(TokenResponse.class);
            if (response == null || response.accessToken() == null) {
                throw new IdentityProviderUnavailableException("Keycloak returned no access token", null);
            }
            token = response.accessToken();
            tokenExpiresAt = now.plusSeconds(Math.max(0, response.expiresIn() - TOKEN_MARGIN_SECONDS));
        }
        return "Bearer " + token;
    }

    private static IdentityProviderUnavailableException unavailable(String action, RestClientException e) {
        String status = e instanceof RestClientResponseException http
                ? " (HTTP " + http.getStatusCode().value() + ")" : "";
        // Only the class and status: a Keycloak error body could echo request details.
        return new IdentityProviderUnavailableException("Keycloak could not " + action + status + ": "
                + e.getClass().getSimpleName(), null);
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record KeycloakUser(String id, Boolean emailVerified, Long createdTimestamp) {
        // An account without a creation time (imported seed) is never due.
        boolean isUnverifiedAndCreatedBefore(Instant cutoff) {
            return !Boolean.TRUE.equals(emailVerified) && createdTimestamp != null
                    && Instant.ofEpochMilli(createdTimestamp).isBefore(cutoff);
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record KeycloakCredential(String id, String type) {
    }

    // id and name are what a role mapping needs.
    @JsonIgnoreProperties(ignoreUnknown = true)
    record KeycloakRole(String id, String name) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record TokenResponse(@JsonProperty("access_token") String accessToken,
                         @JsonProperty("expires_in") long expiresIn) {
    }
}
