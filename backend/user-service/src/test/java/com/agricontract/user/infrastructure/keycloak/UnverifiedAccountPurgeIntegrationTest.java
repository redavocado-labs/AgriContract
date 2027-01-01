package com.agricontract.user.infrastructure.keycloak;


import com.agricontract.user.application.dto.EmailVerificationConfirmation;
import com.agricontract.user.application.dto.RegisterUserCommand;
import com.agricontract.user.application.exception.FileServiceUnavailableException;
import com.agricontract.user.application.port.IdentityAccounts;
import com.agricontract.user.application.port.IdentityAccounts.EmailHolder;
import com.agricontract.user.application.port.KycFileStore;
import com.agricontract.user.application.port.VerificationEmailSender;
import com.agricontract.user.application.usecase.CompleteDueAccountRecoveriesUseCase;
import com.agricontract.user.application.usecase.ConfirmEmailVerificationUseCase;
import com.agricontract.user.application.usecase.PurgeUnverifiedAccountsUseCase;
import com.agricontract.user.application.usecase.RegisterUserUseCase;
import com.agricontract.user.domain.model.vo.Role;
import com.agricontract.user.domain.model.vo.UserId;
import com.agricontract.user.domain.repository.UserProfileRepository;
import com.agricontract.user.testsupport.KycDocumentFixtures;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.agricontract.user.testsupport.VerifiedPhones;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.web.client.RestClient;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.images.builder.Transferable;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

/**
 * D59 against the real realm file in a real Keycloak and real MySQL: the purge deletes only self-registered
 * accounts still unverified past the deadline, from Keycloak and user-service; it trusts user-service's record over
 * Keycloak's flag; a correct confirm sets the flag; the freed address can register again. The clock is moved
 * instead of waiting: Keycloak stamps accounts with the real time, the purge reads "now" from the test clock.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
@Testcontainers(disabledWithoutDocker = true)
class UnverifiedAccountPurgeIntegrationTest {

    private static final String SECRET = "test-user-service-secret";
    private static final Path REALM = Path.of("../infra/keycloak/agricontract-realm.json");
    private static final Duration MAX_AGE = Duration.ofHours(24);

    @Container
    @ServiceConnection
    static MySQLContainer<?> mysql = new MySQLContainer<>("mysql:8.0");

    // Plain Keycloak: the registration-role provider (D47) is not needed here, since roles are mapped through the
    // admin API, so its listener is dropped from the realm before import.
    @Container
    static GenericContainer<?> keycloak = new GenericContainer<>("quay.io/keycloak/keycloak:24.0.4")
            .withEnv("KEYCLOAK_ADMIN", "admin")
            .withEnv("KEYCLOAK_ADMIN_PASSWORD", "admin")
            .withEnv("KEYCLOAK_USER_SERVICE_SECRET", SECRET)
            .withCopyToContainer(Transferable.of(realmWithoutCustomListener()),
                    "/opt/keycloak/data/import/agricontract-realm.json")
            .withCommand("start-dev", "--import-realm")
            .withExposedPorts(8080)
            .waitingFor(Wait.forHttp("/realms/agricontract").forPort(8080)
                    .withStartupTimeout(Duration.ofMinutes(3)));

    @DynamicPropertySource
    static void keycloakProperties(DynamicPropertyRegistry registry) {
        registry.add("keycloak.url", UnverifiedAccountPurgeIntegrationTest::keycloakUrl);
        registry.add("keycloak.client-secret", () -> SECRET);
        registry.add("user.unverified-account.max-age", MAX_AGE::toString);
    }

    @TestConfiguration
    static class MovableClockConfig {
        @Bean
        @Primary
        MovableClock movableClock() {
            return new MovableClock();
        }
    }

    @MockBean private VerificationEmailSender sender;
    @MockBean private KycFileStore fileStore;

    @Autowired private PurgeUnverifiedAccountsUseCase purge;
    @Autowired private CompleteDueAccountRecoveriesUseCase completeDueRecoveries;
    @Autowired private IdentityAccounts identityAccounts;
    @Autowired private RegisterUserUseCase registerUseCase;
    @Autowired private ConfirmEmailVerificationUseCase confirmUseCase;
    @Autowired private UserProfileRepository profiles;
    @Autowired private JdbcTemplate jdbcTemplate;
    @Autowired private MovableClock clock;

    private final RestClient admin = RestClient.create();

    @BeforeEach
    void setUp() {
        clock.reset();
        jdbcTemplate.update("DELETE FROM email_verification_challenge");
        jdbcTemplate.update("DELETE FROM kyc_document");
        jdbcTemplate.update("DELETE FROM account_recovery_request");
        jdbcTemplate.update("DELETE FROM phone_verification_challenge");
        jdbcTemplate.update("DELETE FROM user_profiles");
    }

    @Test
    void unverifiedPastTheDeadline_isDeletedEverywhere_andTheAddressIsFreeAgain() {
        String email = uniqueEmail();
        String userId = createAccount(email, "BUYER", false);
        register(userId, email);

        clock.advance(Duration.ofHours(25));
        purge.execute();

        assertThat(accountExists(userId)).isFalse();
        assertThat(profiles.existsById(new UserId(userId))).isFalse();
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM email_verification_challenge WHERE user_id = ?", Integer.class, userId))
                .isZero();
        // Keycloak refuses a second account with the same email while the first exists.
        assertThat(createAccount(email, "BUYER", false)).isNotBlank();
    }

    @Test
    void kycDocumentsOfAnUnverifiedAccount_areDeletedWithTheirFiles() {
        String email = uniqueEmail();
        String userId = createAccount(email, "SELLER", false);
        register(userId, email);
        String license = KycDocumentFixtures.insertReadyBusinessLicense(jdbcTemplate, userId);
        String letter = KycDocumentFixtures.insertReadyAuthorizationLetter(jdbcTemplate, userId);
        String othersLicense = KycDocumentFixtures.insertReadyBusinessLicense(jdbcTemplate, "another-user");

        clock.advance(Duration.ofHours(25));
        purge.execute();

        verify(fileStore).delete(license);
        verify(fileStore).delete(letter);
        verify(fileStore, never()).delete(othersLicense);
        assertThat(documentRows(userId)).isZero();
        assertThat(documentRows("another-user")).isOne();
        assertThat(profiles.existsById(new UserId(userId))).isFalse();
        assertThat(accountExists(userId)).isFalse();
    }

    @Test
    void fileServiceDown_keepsTheAccount_andTheNextRunFinishes() {
        String email = uniqueEmail();
        String userId = createAccount(email, "SELLER", false);
        register(userId, email);
        String license = KycDocumentFixtures.insertReadyBusinessLicense(jdbcTemplate, userId);
        doThrow(new FileServiceUnavailableException("down")).when(fileStore).delete(license);

        clock.advance(Duration.ofHours(25));
        purge.execute();

        assertThat(accountExists(userId)).isTrue();
        assertThat(profiles.existsById(new UserId(userId))).isTrue();
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM kyc_document WHERE document_id = ? AND deleted_at IS NULL", Integer.class,
                license)).isOne();

        doNothing().when(fileStore).delete(license);
        purge.execute();

        assertThat(accountExists(userId)).isFalse();
        assertThat(profiles.existsById(new UserId(userId))).isFalse();
        assertThat(documentRows(userId)).isZero();
    }

    @Test
    void unverifiedBeforeTheDeadline_isKept() {
        String email = uniqueEmail();
        String userId = createAccount(email, "SELLER", false);
        register(userId, email);

        clock.advance(Duration.ofHours(23));
        purge.execute();

        assertThat(accountExists(userId)).isTrue();
        assertThat(profiles.existsById(new UserId(userId))).isTrue();
    }

    @Test
    void abandonedBeforeTheProfileForm_isDeletedFromKeycloak() {
        String userId = createAccount(uniqueEmail(), "BUYER", false);

        clock.advance(Duration.ofHours(25));
        purge.execute();

        assertThat(accountExists(userId)).isFalse();
    }

    @Test
    void verifiedHere_butKeycloakMissedIt_isKept_andKeycloakIsToldAgain() {
        String email = uniqueEmail();
        String userId = createAccount(email, "SELLER", false);
        String code = registerAndCaptureCode(userId, email);
        assertThat(confirmUseCase.execute(userId, code)).isInstanceOf(EmailVerificationConfirmation.Verified.class);
        assertThat(emailVerifiedInKeycloak(userId)).isTrue();
        setEmailVerified(userId, false); // as if Keycloak was down at confirm time

        clock.advance(Duration.ofHours(25));
        purge.execute();

        assertThat(accountExists(userId)).isTrue();
        assertThat(profiles.existsById(new UserId(userId))).isTrue();
        assertThat(emailVerifiedInKeycloak(userId)).isTrue();
    }

    @Test
    void verifiedInKeycloak_isKept() {
        String userId = createAccount(uniqueEmail(), "BUYER", true);

        clock.advance(Duration.ofHours(25));
        purge.execute();

        assertThat(accountExists(userId)).isTrue();
    }

    @Test
    void staffAndSeedAccounts_areNeverTouched() {
        String operator = createAccount(uniqueEmail(), "OPERATOR", false);
        String inspector = createAccount(uniqueEmail(), "INSPECTOR", false);

        clock.advance(Duration.ofDays(30));
        purge.execute();

        assertThat(accountExists(operator)).isTrue();
        assertThat(accountExists(inspector)).isTrue();
        // Seed users from the realm file, among them the service account itself (unverified, no creation time).
        for (String seed : List.of("buyer1", "seller1", "seller2", "service-account-user-service")) {
            assertThat(findByUsername(seed)).as(seed).isNotNull();
        }
    }

    // D187: a papers recovery whose new email sits on a login that never verified it.
    @Test
    void aDueRecovery_waitsForThePurgeOfTheUnverifiedLogin_thenCompletes() {
        String oldEmail = uniqueEmail();
        String newEmail = uniqueEmail();
        String owner = createAccount(oldEmail, "SELLER", false);
        confirmUseCase.execute(owner, registerAndCaptureCode(owner, oldEmail));
        String squatter = createAccount(newEmail, "BUYER", false);
        String requestId = UUID.randomUUID().toString();
        jdbcTemplate.update("INSERT INTO account_recovery_request (request_id, user_id, status,"
                + " account_email_or_phone, full_name, id_number, new_email, new_phone, id_document_file_id,"
                + " submitted_at, wait_until) VALUES (?, ?, 'WAITING', ?, 'Tran Thi Lan', '012345678901', ?,"
                + " '84987654321', 'file-1', '2026-01-01', '2026-01-02')", requestId, owner, oldEmail, newEmail);

        assertThat(completeDueRecoveries.execute()).isZero();
        assertThat(recoveryStatus(requestId)).isEqualTo("WAITING");
        assertThat(profiles.findById(new UserId(owner)).orElseThrow().getVerifiedEmail()).isEqualTo(oldEmail);

        clock.advance(Duration.ofHours(25));
        purge.execute();
        assertThat(accountExists(squatter)).isFalse();

        assertThat(completeDueRecoveries.execute()).isEqualTo(1);
        assertThat(recoveryStatus(requestId)).isEqualTo("COMPLETED");
        assertThat(profiles.findById(new UserId(owner)).orElseThrow().getVerifiedEmail()).isEqualTo(newEmail);
        assertThat(identityAccounts.otherHolderOf(newEmail, "nobody")).isEqualTo(EmailHolder.PERMANENT);
    }

    @Test
    void otherHolderOf_tellsALoginThePurgeDeletes_fromOneItKeeps() {
        String unverified = uniqueEmail();
        String verified = uniqueEmail();
        String staff = uniqueEmail();
        String unverifiedId = createAccount(unverified, "BUYER", false);
        createAccount(verified, "SELLER", true);
        createAccount(staff, "OPERATOR", false);

        assertThat(identityAccounts.otherHolderOf(uniqueEmail(), "nobody")).isEqualTo(EmailHolder.NONE);
        assertThat(identityAccounts.otherHolderOf(unverified, unverifiedId)).isEqualTo(EmailHolder.NONE);
        assertThat(identityAccounts.otherHolderOf(unverified, "nobody"))
                .isEqualTo(EmailHolder.UNVERIFIED_SELF_REGISTERED);
        assertThat(identityAccounts.otherHolderOf(verified, "nobody")).isEqualTo(EmailHolder.PERMANENT);
        assertThat(identityAccounts.otherHolderOf(staff, "nobody")).isEqualTo(EmailHolder.PERMANENT);
    }

    private String recoveryStatus(String requestId) {
        return jdbcTemplate.queryForObject("SELECT status FROM account_recovery_request WHERE request_id = ?",
                String.class, requestId);
    }

    @Test
    void keycloakDown_atConfirm_stillVerifies() {
        // Paused, Keycloak accepts the connection but never answers: the confirm gives up after the read timeout.
        String email = uniqueEmail();
        String userId = createAccount(email, "BUYER", false);
        String code = registerAndCaptureCode(userId, email);
        keycloak.getDockerClient().pauseContainerCmd(keycloak.getContainerId()).exec();
        try {
            assertThat(confirmUseCase.execute(userId, code))
                    .isInstanceOf(EmailVerificationConfirmation.Verified.class);
        } finally {
            keycloak.getDockerClient().unpauseContainerCmd(keycloak.getContainerId()).exec();
        }
        assertThat(emailVerifiedInKeycloak(userId)).isFalse();

        clock.advance(Duration.ofHours(25));
        purge.execute();

        assertThat(accountExists(userId)).isTrue();
        assertThat(emailVerifiedInKeycloak(userId)).isTrue();
    }

    // ── user-service side ───────────────────────────────────────────

    private void register(String userId, String email) {
        String phone = VerifiedPhones.verifiedBeforeRegister(jdbcTemplate, userId);
        registerUseCase.execute(new RegisterUserCommand(userId, "HTX Ca Phe", Role.SELLER, email, phone, null));
    }

    private int documentRows(String userId) {
        return jdbcTemplate.queryForObject("SELECT COUNT(*) FROM kyc_document WHERE user_id = ?", Integer.class,
                userId);
    }

    private String registerAndCaptureCode(String userId, String email) {
        clearInvocations(sender);
        register(userId, email);
        ArgumentCaptor<String> code = ArgumentCaptor.forClass(String.class);
        verify(sender).send(anyString(), eq(userId), anyString(), code.capture(), any());
        return code.getValue();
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
        JsonNode token = admin.post().uri(keycloakUrl() + "/realms/master/protocol/openid-connect/token")
                .contentType(MediaType.APPLICATION_FORM_URLENCODED).body(form).retrieve().body(JsonNode.class);
        return "Bearer " + token.get("access_token").asText();
    }

    private String usersUrl() {
        return keycloakUrl() + "/admin/realms/agricontract/users";
    }

    private String createAccount(String email, String role, boolean emailVerified) {
        String token = adminToken();
        var created = admin.post().uri(usersUrl()).header("Authorization", token)
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("username", email, "email", email, "enabled", true, "emailVerified", emailVerified))
                .retrieve().toBodilessEntity();
        String location = created.getHeaders().getLocation().toString();
        String userId = location.substring(location.lastIndexOf('/') + 1);
        JsonNode roleRepresentation = admin.get().uri(keycloakUrl() + "/admin/realms/agricontract/roles/" + role)
                .header("Authorization", token).retrieve().body(JsonNode.class);
        admin.post().uri(usersUrl() + "/" + userId + "/role-mappings/realm").header("Authorization", token)
                .contentType(MediaType.APPLICATION_JSON).body(List.of(roleRepresentation))
                .retrieve().toBodilessEntity();
        return userId;
    }

    private boolean accountExists(String userId) {
        return admin.get().uri(usersUrl() + "/" + userId).header("Authorization", adminToken())
                .exchange((request, response) -> response.getStatusCode().is2xxSuccessful());
    }

    private boolean emailVerifiedInKeycloak(String userId) {
        return admin.get().uri(usersUrl() + "/" + userId).header("Authorization", adminToken())
                .retrieve().body(JsonNode.class).get("emailVerified").asBoolean();
    }

    private void setEmailVerified(String userId, boolean verified) {
        admin.put().uri(usersUrl() + "/" + userId).header("Authorization", adminToken())
                .contentType(MediaType.APPLICATION_JSON).body(Map.of("emailVerified", verified))
                .retrieve().toBodilessEntity();
    }

    private JsonNode findByUsername(String username) {
        JsonNode found = admin.get().uri(usersUrl() + "?exact=true&username=" + username)
                .header("Authorization", adminToken()).retrieve().body(JsonNode.class);
        return found.isEmpty() ? null : found.get(0);
    }

    private static String uniqueEmail() {
        return "u-" + UUID.randomUUID() + "@example.test";
    }

    static class MovableClock extends Clock {
        private Duration offset = Duration.ZERO;

        void advance(Duration by) {
            offset = offset.plus(by);
        }

        void reset() {
            offset = Duration.ZERO;
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return Instant.now().plus(offset);
        }
    }
}
