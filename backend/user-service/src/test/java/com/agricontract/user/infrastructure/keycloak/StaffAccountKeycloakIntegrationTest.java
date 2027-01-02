package com.agricontract.user.infrastructure.keycloak;

import com.agricontract.user.application.dto.CreateStaffAccountCommand;
import com.agricontract.user.application.dto.StaffAccountResponse;
import com.agricontract.user.application.dto.StaffLockCommand;
import com.agricontract.user.application.port.IdentityAccounts;
import com.agricontract.user.application.usecase.CreateStaffAccountUseCase;
import com.agricontract.user.application.usecase.LockStaffAccountUseCase;
import com.agricontract.user.domain.exception.EmailAlreadyClaimedException;
import com.agricontract.user.domain.model.UserProfile;
import com.agricontract.user.domain.model.vo.Role;
import com.agricontract.user.domain.model.vo.UserId;
import com.agricontract.user.domain.repository.UserProfileRepository;
import com.agricontract.user.application.exception.IdentityAccountExistsException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.containers.Network;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.images.builder.Transferable;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * D141 against the real realm file in a real Keycloak (SMTP to a MailHog container, as in docker-compose) and real
 * MySQL: the user-service service account, which holds only view-users and manage-users, can create a staff login
 * with exactly one realm role and no password, have Keycloak mail the set-password link, disable it with every live
 * session ended, and enable it again.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
@Testcontainers(disabledWithoutDocker = true)
class StaffAccountKeycloakIntegrationTest {

    private static final String SECRET = "test-user-service-secret";
    private static final Path REALM = Path.of("../infra/keycloak/agricontract-realm.json");
    private static final Network NETWORK = Network.newNetwork();
    private static final String ADMIN_A = "0e66c774-e2dd-42fb-9d4c-d8e4a2d20250";
    private static final String ADMIN_B = "7a1f3c52-9b4e-4d0a-8e6f-2c5b7d9e1a34";
    private static final List<String> APP_ROLES = List.of("SELLER", "BUYER", "ADMIN", "INSPECTOR", "OPERATOR",
            "ARBITRATOR");

    @Container
    @ServiceConnection
    static MySQLContainer<?> mysql = new MySQLContainer<>("mysql:8.0");

    // The realm's SMTP host is "mailhog" (docker-compose), so the alias makes Keycloak send there.
    @Container
    static GenericContainer<?> mailhog = new GenericContainer<>("mailhog/mailhog:v1.0.1")
            .withNetwork(NETWORK)
            .withNetworkAliases("mailhog")
            .withExposedPorts(8025)
            .waitingFor(Wait.forHttp("/api/v2/messages").forPort(8025));

    @Container
    static GenericContainer<?> keycloak = new GenericContainer<>("quay.io/keycloak/keycloak:24.0.4")
            .withNetwork(NETWORK)
            .withEnv("KEYCLOAK_ADMIN", "admin")
            .withEnv("KEYCLOAK_ADMIN_PASSWORD", "admin")
            .withEnv("KEYCLOAK_USER_SERVICE_SECRET", SECRET)
            .withCopyToContainer(Transferable.of(realmWithoutCustomListener()),
                    "/opt/keycloak/data/import/agricontract-realm.json")
            .withCommand("start-dev", "--import-realm")
            .withExposedPorts(8080)
            .dependsOn(mailhog)
            .waitingFor(Wait.forHttp("/realms/agricontract").forPort(8080)
                    .withStartupTimeout(Duration.ofMinutes(3)));

    @DynamicPropertySource
    static void keycloakProperties(DynamicPropertyRegistry registry) {
        registry.add("keycloak.url", StaffAccountKeycloakIntegrationTest::keycloakUrl);
        registry.add("keycloak.client-secret", () -> SECRET);
        registry.add("user.unverified-account.purge.enabled", () -> "false");
    }

    @Autowired private IdentityAccounts identityAccounts;
    @Autowired private CreateStaffAccountUseCase createUseCase;
    @Autowired private LockStaffAccountUseCase lockUseCase;
    @Autowired private UserProfileRepository profiles;
    @Autowired private JdbcTemplate jdbc;

    private final RestClient http = RestClient.create();

    @BeforeEach
    void setUp() {
        jdbc.update("DELETE FROM idempotency_record");
        jdbc.update("DELETE FROM event_outbox");
        jdbc.update("DELETE FROM user_profiles");
        profiles.save(UserProfile.createStaff(new UserId(ADMIN_A), "Quan tri A", Role.ADMIN, "admin-a@example.test",
                ADMIN_A, Instant.parse("2026-12-01T00:00:00Z")));
        profiles.save(UserProfile.createStaff(new UserId(ADMIN_B), "Quan tri B", Role.ADMIN, "admin-b@example.test",
                ADMIN_A, Instant.parse("2026-12-01T00:00:00Z")));
    }

    @Test
    void create_makesAPasswordlessLoginWithOneRole_andKeycloakMailsTheSetPasswordLink() {
        String email = uniqueEmail();

        StaffAccountResponse created = createUseCase.execute(new CreateStaffAccountCommand(ADMIN_A, UUID.randomUUID(),
                email, "Ban Van hanh", Role.OPERATOR));

        JsonNode user = user(created.userId());
        assertThat(user.get("enabled").asBoolean()).isTrue();
        assertThat(user.get("emailVerified").asBoolean()).isTrue();
        assertThat(user.get("username").asText()).isEqualTo(email);
        assertThat(user.get("firstName").asText()).isEqualTo("Ban Van hanh");
        assertThat(user.get("requiredActions")).extracting(JsonNode::asText).containsExactly("UPDATE_PASSWORD");
        assertThat(credentials(created.userId())).isEmpty();
        assertThat(appRoles(created.userId())).containsExactly("OPERATOR");
        assertThat(mailsTo(email)).isEqualTo(1);

        UserProfile profile = profiles.findById(new UserId(created.userId())).orElseThrow();
        assertThat(profile.getRole()).isEqualTo(Role.OPERATOR);
        assertThat(profile.verifiedContactEmail()).isEqualTo(email);
        assertThat(created.enabled()).isTrue();
        assertThat(created.createdAt()).isNotNull();
        assertThat(jdbc.queryForList("SELECT event_type FROM event_outbox WHERE aggregate_id = ? ORDER BY id",
                String.class, created.userId()))
                .containsExactly("user.staff_account_changed", "notification.staff_account_changed_requested");
    }

    @Test
    void create_emailKeycloakAlreadyHas_isAConflict_andNothingIsStored() {
        String email = uniqueEmail();
        createUseCase.execute(new CreateStaffAccountCommand(ADMIN_A, UUID.randomUUID(), email, "Giam dinh",
                Role.INSPECTOR));
        jdbc.update("DELETE FROM user_profiles WHERE email = ?", email); // only Keycloak still has it
        int outboxBefore = outboxCount();

        assertThatThrownBy(() -> createUseCase.execute(new CreateStaffAccountCommand(ADMIN_A, UUID.randomUUID(),
                email, "Giam dinh", Role.INSPECTOR))).isInstanceOf(IdentityAccountExistsException.class);

        assertThat(outboxCount()).isEqualTo(outboxBefore);
        assertThat(usersWithEmail(email)).isEqualTo(1);
    }

    @Test
    void create_emailAProfileAlreadyHas_isRefusedBeforeKeycloak() {
        assertThatThrownBy(() -> createUseCase.execute(new CreateStaffAccountCommand(ADMIN_A, UUID.randomUUID(),
                "admin-b@example.test", "Trung email", Role.ARBITRATOR)))
                .isInstanceOf(EmailAlreadyClaimedException.class);

        assertThat(usersWithEmail("admin-b@example.test")).isZero();
    }

    @Test
    void lock_disablesTheLoginAndEndsEverySession_unlockEnablesItAgain() {
        String email = uniqueEmail();
        String userId = createUseCase.execute(new CreateStaffAccountCommand(ADMIN_A, UUID.randomUUID(), email,
                "Ban Trong tai", Role.ARBITRATOR)).userId();
        setPassword(userId, "Staff-Passw0rd!");
        JsonNode tokens = passwordGrant(email, "Staff-Passw0rd!");
        assertThat(tokens.has("refresh_token")).isTrue();
        assertThat(sessions(userId)).isEqualTo(1);

        StaffAccountResponse locked = lockUseCase.lock(new StaffLockCommand(ADMIN_A, UUID.randomUUID(), userId,
                "Left the company on 19/12"));

        assertThat(locked.enabled()).isFalse();
        assertThat(user(userId).get("enabled").asBoolean()).isFalse();
        assertThat(sessions(userId)).isZero();
        assertThat(refreshStatus(tokens.get("refresh_token").asText())).isEqualTo(400);

        StaffAccountResponse unlocked = lockUseCase.unlock(new StaffLockCommand(ADMIN_A, UUID.randomUUID(), userId,
                "Locked the wrong account"));

        assertThat(unlocked.enabled()).isTrue();
        assertThat(user(userId).get("enabled").asBoolean()).isTrue();
        assertThat(passwordGrant(email, "Staff-Passw0rd!").has("access_token")).isTrue();
    }

    // Account recovery (#876, D183): the login follows the new email, the old password and sessions end, the id stays.
    @Test
    void moveLogin_removesThePasswordAndSessions_andATakenEmailChangesNothing() {
        String oldEmail = uniqueEmail();
        String newEmail = uniqueEmail();
        String userId = createUseCase.execute(new CreateStaffAccountCommand(ADMIN_A, UUID.randomUUID(), oldEmail,
                "Doi email", Role.ARBITRATOR)).userId();
        String taken = uniqueEmail();
        createUseCase.execute(new CreateStaffAccountCommand(ADMIN_A, UUID.randomUUID(), taken, "Nguoi khac",
                Role.ARBITRATOR));
        setPassword(userId, "Staff-Passw0rd!");
        JsonNode tokens = passwordGrant(oldEmail, "Staff-Passw0rd!");

        assertThatThrownBy(() -> identityAccounts.moveLogin(userId, taken))
                .isInstanceOf(IdentityAccountExistsException.class);
        assertThat(sessions(userId)).isEqualTo(1);
        assertThat(credentials(userId)).hasSize(1);

        identityAccounts.moveLogin(userId, newEmail);
        identityAccounts.moveLogin(userId, newEmail);

        assertThat(user(userId).get("email").asText()).isEqualTo(newEmail);
        assertThat(user(userId).get("emailVerified").asBoolean()).isTrue();
        assertThat(credentials(userId)).isEmpty();
        assertThat(sessions(userId)).isZero();
        assertThat(refreshStatus(tokens.get("refresh_token").asText())).isEqualTo(400);
        for (String login : List.of(oldEmail, newEmail)) {
            assertThatThrownBy(() -> passwordGrant(login, "Staff-Passw0rd!"))
                    .isInstanceOf(HttpClientErrorException.class);
        }
        // What forgot-password ends with: a new password works at the new email.
        setPassword(userId, "New-Passw0rd!");
        assertThat(passwordGrant(newEmail, "New-Passw0rd!").has("access_token")).isTrue();
    }

    // ── Keycloak side, through the master admin ─────────────────────

    private static String keycloakUrl() {
        return "http://" + keycloak.getHost() + ":" + keycloak.getMappedPort(8080);
    }

    private static String realmWithoutCustomListener() {
        try {
            ObjectMapper json = new ObjectMapper();
            ObjectNode realm = (ObjectNode) json.readTree(Files.readString(REALM));
            ArrayNode listeners = json.createArrayNode();
            realm.withArray("eventsListeners").forEach(listener -> {
                if (!listener.asText().equals("agricontract-registration-role")) {
                    listeners.add(listener);
                }
            });
            realm.set("eventsListeners", listeners);
            return json.writeValueAsString(realm);
        } catch (IOException e) {
            throw new IllegalStateException("Cannot read the realm file " + REALM.toAbsolutePath(), e);
        }
    }

    private String adminToken() {
        var form = new LinkedMultiValueMap<String, String>();
        form.add("grant_type", "password");
        form.add("client_id", "admin-cli");
        form.add("username", "admin");
        form.add("password", "admin");
        JsonNode token = http.post().uri(keycloakUrl() + "/realms/master/protocol/openid-connect/token")
                .contentType(MediaType.APPLICATION_FORM_URLENCODED).body(form).retrieve().body(JsonNode.class);
        return "Bearer " + token.get("access_token").asText();
    }

    private String usersUrl() {
        return keycloakUrl() + "/admin/realms/agricontract/users";
    }

    private JsonNode user(String userId) {
        return http.get().uri(usersUrl() + "/" + userId).header("Authorization", adminToken())
                .retrieve().body(JsonNode.class);
    }

    private JsonNode credentials(String userId) {
        return http.get().uri(usersUrl() + "/" + userId + "/credentials").header("Authorization", adminToken())
                .retrieve().body(JsonNode.class);
    }

    private List<String> appRoles(String userId) {
        JsonNode roles = http.get().uri(usersUrl() + "/" + userId + "/role-mappings/realm")
                .header("Authorization", adminToken()).retrieve().body(JsonNode.class);
        List<String> names = new ArrayList<>();
        roles.forEach(role -> {
            if (APP_ROLES.contains(role.get("name").asText())) {
                names.add(role.get("name").asText());
            }
        });
        return names;
    }

    private int usersWithEmail(String email) {
        return http.get().uri(usersUrl() + "?exact=true&email={email}", email).header("Authorization", adminToken())
                .retrieve().body(JsonNode.class).size();
    }

    private int sessions(String userId) {
        return http.get().uri(usersUrl() + "/" + userId + "/sessions").header("Authorization", adminToken())
                .retrieve().body(JsonNode.class).size();
    }

    private void setPassword(String userId, String password) {
        String token = adminToken();
        http.put().uri(usersUrl() + "/" + userId + "/reset-password").header("Authorization", token)
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("type", "password", "value", password, "temporary", false))
                .retrieve().toBodilessEntity();
        http.put().uri(usersUrl() + "/" + userId).header("Authorization", token)
                .contentType(MediaType.APPLICATION_JSON).body(Map.of("requiredActions", List.of()))
                .retrieve().toBodilessEntity();
    }

    private JsonNode passwordGrant(String username, String password) {
        var form = new LinkedMultiValueMap<String, String>();
        form.add("grant_type", "password");
        form.add("client_id", "agricontract-frontend");
        form.add("username", username);
        form.add("password", password);
        return http.post().uri(keycloakUrl() + "/realms/agricontract/protocol/openid-connect/token")
                .contentType(MediaType.APPLICATION_FORM_URLENCODED).body(form).retrieve().body(JsonNode.class);
    }

    private int refreshStatus(String refreshToken) {
        var form = new LinkedMultiValueMap<String, String>();
        form.add("grant_type", "refresh_token");
        form.add("client_id", "agricontract-frontend");
        form.add("refresh_token", refreshToken);
        return http.post().uri(keycloakUrl() + "/realms/agricontract/protocol/openid-connect/token")
                .contentType(MediaType.APPLICATION_FORM_URLENCODED).body(form)
                .exchange((request, response) -> response.getStatusCode().value());
    }

    private int mailsTo(String email) {
        String url = "http://" + mailhog.getHost() + ":" + mailhog.getMappedPort(8025)
                + "/api/v2/search?kind=to&query={email}";
        return http.get().uri(url, email).retrieve().body(JsonNode.class).get("total").asInt();
    }

    private int outboxCount() {
        return jdbc.queryForObject("SELECT COUNT(*) FROM event_outbox", Integer.class);
    }

    private static String uniqueEmail() {
        return "staff-" + UUID.randomUUID() + "@example.test";
    }
}
