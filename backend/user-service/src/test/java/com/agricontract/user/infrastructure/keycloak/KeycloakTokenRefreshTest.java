package com.agricontract.user.infrastructure.keycloak;

import com.agricontract.user.application.exception.IdentityProviderUnavailableException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.ExpectedCount.once;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

/** #993: a token Keycloak rejects before its local expiry is dropped, and the call is made once more with a new one. */
class KeycloakTokenRefreshTest {

    private static final String BASE = "http://keycloak.test";
    private static final String TOKEN_URL = BASE + "/realms/agricontract/protocol/openid-connect/token";
    private static final String USER_URL = BASE + "/admin/realms/agricontract/users/user-1";

    private MockRestServiceServer keycloak;
    private KeycloakIdentityAccounts accounts;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder().baseUrl(BASE);
        keycloak = MockRestServiceServer.bindTo(builder).build();
        accounts = new KeycloakIdentityAccounts(builder.build(),
                new KeycloakProperties(BASE, "agricontract", "user-service", "secret"),
                Clock.fixed(Instant.parse("2026-12-22T10:00:00Z"), ZoneOffset.UTC));
    }

    private void tokenIssued(String token) {
        keycloak.expect(once(), requestTo(TOKEN_URL)).andExpect(method(HttpMethod.POST))
                .andRespond(withSuccess("{\"access_token\":\"" + token + "\",\"expires_in\":300}",
                        MediaType.APPLICATION_JSON));
    }

    @Test
    void rejectedToken_isReplaced_andTheCallSucceeds() {
        tokenIssued("old");
        keycloak.expect(once(), requestTo(USER_URL)).andExpect(header("Authorization", "Bearer old"))
                .andRespond(withStatus(HttpStatus.UNAUTHORIZED));
        tokenIssued("new");
        keycloak.expect(once(), requestTo(USER_URL)).andExpect(header("Authorization", "Bearer new"))
                .andRespond(withStatus(HttpStatus.NO_CONTENT));
        // the next call keeps the new token: no third token request
        keycloak.expect(once(), requestTo(USER_URL)).andExpect(method(HttpMethod.PUT))
                .andExpect(header("Authorization", "Bearer new"))
                .andRespond(withStatus(HttpStatus.NO_CONTENT));

        assertThatCode(() -> accounts.delete("user-1")).doesNotThrowAnyException();
        assertThatCode(() -> accounts.markEmailVerified("user-1")).doesNotThrowAnyException();
        keycloak.verify();
    }

    @Test
    void rejectedTwice_isUnavailable_withoutAThirdTry() {
        tokenIssued("old");
        keycloak.expect(once(), requestTo(USER_URL)).andRespond(withStatus(HttpStatus.UNAUTHORIZED));
        tokenIssued("new");
        keycloak.expect(once(), requestTo(USER_URL)).andRespond(withStatus(HttpStatus.UNAUTHORIZED));

        assertThatThrownBy(() -> accounts.markEmailVerified("user-1"))
                .isInstanceOf(IdentityProviderUnavailableException.class)
                .hasMessageContaining("HTTP 401");
        keycloak.verify();
    }

    @Test
    void otherErrors_keepTheToken() {
        tokenIssued("only");
        keycloak.expect(once(), requestTo(USER_URL)).andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE));
        keycloak.expect(once(), requestTo(USER_URL)).andExpect(header("Authorization", "Bearer only"))
                .andRespond(withStatus(HttpStatus.NO_CONTENT));

        assertThatThrownBy(() -> accounts.markEmailVerified("user-1"))
                .isInstanceOf(IdentityProviderUnavailableException.class);
        assertThatCode(() -> accounts.markEmailVerified("user-1")).doesNotThrowAnyException();
        keycloak.verify();
    }

    @Test
    void deleteOfAnAccountAlreadyGone_afterARefresh_isDone() {
        tokenIssued("old");
        keycloak.expect(once(), requestTo(USER_URL)).andRespond(withStatus(HttpStatus.UNAUTHORIZED));
        tokenIssued("new");
        keycloak.expect(once(), requestTo(USER_URL)).andRespond(withStatus(HttpStatus.NOT_FOUND));

        assertThatCode(() -> accounts.delete("user-1")).doesNotThrowAnyException();
        keycloak.verify();
    }
}
