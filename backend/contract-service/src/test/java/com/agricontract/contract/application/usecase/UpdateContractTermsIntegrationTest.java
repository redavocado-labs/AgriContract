package com.agricontract.contract.application.usecase;

import com.agricontract.contract.infrastructure.persistence.SpringTransactionRunner;
import static com.agricontract.contract.domain.model.terms.CoffeeTermsFixtures.goods;
import static com.agricontract.contract.domain.model.terms.CoffeeTermsFixtures.input;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.agricontract.contract.application.dto.CoffeeContractView;
import com.agricontract.contract.application.dto.UpdateContractTermsCommand;
import com.agricontract.contract.application.exception.IdempotencyKeyReusedException;
import com.agricontract.contract.domain.exception.ContractConflictException;
import com.agricontract.contract.domain.model.Contract;
import com.agricontract.contract.domain.model.terms.CanonicalTerms;
import com.agricontract.contract.domain.model.terms.ContractTemplateProfile;
import com.agricontract.contract.domain.model.terms.ContractTermsInput;
import com.agricontract.contract.domain.model.terms.ContractTermsRules;
import com.agricontract.contract.domain.model.terms.ContractTermsSnapshot;
import com.agricontract.contract.domain.model.terms.InvalidContractTermsException;
import com.agricontract.contract.domain.model.terms.TermsCanonicalizer;
import com.agricontract.contract.domain.model.terms.VndAmount;
import com.agricontract.contract.domain.model.vo.ContractId;
import com.agricontract.contract.domain.model.vo.ContractStatus;
import com.agricontract.contract.infrastructure.persistence.idempotency.JdbcIdempotencyStore;
import com.agricontract.contract.infrastructure.persistence.mapper.ContractMapper;
import com.agricontract.contract.infrastructure.persistence.repository.ContractRepositoryImpl;
import com.agricontract.contract.infrastructure.persistence.signature.JdbcSignatureRepository;
import com.agricontract.contract.infrastructure.terms.ContractTermsConfiguration;
import com.agricontract.contract.infrastructure.terms.JcsTermsCanonicalizer;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.autoconfigure.jackson.JacksonAutoConfiguration;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/** Real MySQL, real transactions (each command commits): idempotency, freeze and concurrent writers. */
@DataJpaTest(properties = "agricontract.eventing.outbox.enabled=false")
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@ImportAutoConfiguration({JacksonAutoConfiguration.class,
        com.agricontract.eventing.EventingAutoConfiguration.class})
@Import({com.agricontract.contract.infrastructure.persistence.history.JdbcTermsRevisionRepository.class, SpringTransactionRunner.class, UpdateContractTermsUseCase.class, JdbcIdempotencyStore.class, ContractRepositoryImpl.class, JdbcSignatureRepository.class,
        ContractMapper.class, JcsTermsCanonicalizer.class, ContractTermsConfiguration.class,
        com.agricontract.contract.infrastructure.config.BusinessCalendarConfiguration.class,
        com.agricontract.contract.infrastructure.messaging.OutboxContractEventPublisher.class,
        com.agricontract.contract.infrastructure.consent.ConsentConfiguration.class})
@Testcontainers
class UpdateContractTermsIntegrationTest {
    private static final String BUYER = "0b7e3b7a-1c1e-4c5e-9f0a-3d2b1a0c9e8f";
    private static final String SELLER = "5a4c3b2a-1f0e-4d9c-8b7a-6f5e4d3c2b1a";

    @Container
    static final MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:8.0.42");

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", MYSQL::getJdbcUrl);
        registry.add("spring.datasource.username", () -> "root");
        registry.add("spring.datasource.password", MYSQL::getPassword);
        registry.add("spring.jpa.hibernate.ddl-auto", () -> "validate");
    }

    @Autowired UpdateContractTermsUseCase useCase;
    @Autowired ContractRepositoryImpl contracts;
    @Autowired TermsCanonicalizer canonicalizer;
    @Autowired ContractTermsRules rules;
    @Autowired ContractTemplateProfile template;
    @Autowired com.agricontract.calendar.VietnamBusinessDays calendar;
    @Autowired JdbcTemplate jdbc;
    @Autowired PlatformTransactionManager transactionManager;

    @Test
    void revisionIsStoredWithANewFingerprint() {
        String id = offer();
        String before = hashOf(id);

        CoffeeContractView view = useCase.execute(command(id, SELLER, UUID.randomUUID(), withPrice("96000.00")));

        assertThat(view.status()).isEqualTo(ContractStatus.NEGOTIATING);
        assertThat(view.signedContentHash()).isNotEqualTo(before).isEqualTo(hashOf(id));
        assertThat(view.termsJson()).contains("\"agreedPrice\":\"96000.00\"");
        assertThat(view.reservedQuantity()).isEqualByComparingTo("2500.5");
    }

    /** D139: a terms change restarts the validity the buyer chose; a replay of it does not. */
    @Test
    void aTermsChange_restartsTheOffersValidity() {
        String id = offer();
        jdbc.update("UPDATE contracts SET offer_validity_business_days = 2, offer_expires_at = NULL"
                + " WHERE contract_id = ?", id);
        UUID key = UUID.randomUUID();
        java.time.Instant before = java.time.Instant.now();

        CoffeeContractView view = useCase.execute(command(id, SELLER, key, withPrice("96000.00")));

        assertThat(view.offerExpiresAt()).isIn(calendar.deadline(before, 2),
                calendar.deadline(java.time.Instant.now(), 2));
        assertThat(useCase.execute(command(id, SELLER, key, withPrice("96000.00"))).offerExpiresAt())
                .isEqualTo(view.offerExpiresAt());
    }

    /** #909: each saved change tells the other party and the conversation, once; a replay and a refusal do not. */
    @Test
    void aTermsChange_isAnnouncedOnce_toTheOtherParty() throws Exception {
        String id = offer();
        UUID key = UUID.randomUUID();
        useCase.execute(command(id, SELLER, key, withPrice("96000.00")));
        useCase.execute(command(id, SELLER, key, withPrice("96000.00")));
        assertThatThrownBy(() -> useCase.execute(command(id, SELLER, UUID.randomUUID(), withPrice("120000.00"))))
                .isInstanceOf(InvalidContractTermsException.class);
        useCase.execute(command(id, BUYER, UUID.randomUUID(), withPrice("95000.00")));

        var events = outbox(id, "contract.terms_revised");
        assertThat(events).hasSize(2);
        var notices = outbox(id, "notification.contract_offer_received_requested");
        assertThat(notices).hasSize(2);
        for (int i = 0; i < 2; i++) {
            com.agricontract.contract.infrastructure.contract.FrozenSchemas.assertEvent("contractTermsRevised",
                    events.get(i));
            com.agricontract.contract.infrastructure.contract.FrozenSchemas.assertCommand(
                    "contractOfferReceivedRequested", notices.get(i));
            assertThat(notices.get(i).at("/payload/reason").asText()).isEqualTo("TERMS_REVISED");
        }
        assertThat(events).extracting(e -> e.at("/payload/termsVersion").asInt()).containsExactly(2, 3);
        assertThat(events).extracting(e -> e.at("/payload/revisedBy").asText()).containsExactly(SELLER, BUYER);
        assertThat(notices.get(0).at("/payload/recipients").findValuesAsText("role")).containsExactly("BUYER");
        assertThat(notices.get(1).at("/payload/recipients").findValuesAsText("role")).containsExactly("SELLER");
        assertThat(notices.get(1).at("/payload/signedContentHash").asText()).isEqualTo(hashOf(id));
    }

    private java.util.List<com.fasterxml.jackson.databind.JsonNode> outbox(String id, String type) throws Exception {
        var rows = new java.util.ArrayList<com.fasterxml.jackson.databind.JsonNode>();
        for (String json : jdbc.queryForList("SELECT envelope FROM event_outbox WHERE event_type = ?"
                + " AND aggregate_id = ? ORDER BY id", String.class, type, id)) {
            rows.add(new com.fasterxml.jackson.databind.ObjectMapper().readTree(json));
        }
        return rows;
    }

    /** The lost-response case: the retry must not undo the other party's later change. */
    @Test
    void retryWithTheSameKeyDoesNotApplyTheChangeAgain() {
        String id = offer();
        UUID sellerKey = UUID.randomUUID();
        useCase.execute(command(id, SELLER, sellerKey, withPrice("96000.00")));
        useCase.execute(command(id, BUYER, UUID.randomUUID(), withPrice("95000.00")));

        CoffeeContractView replay = useCase.execute(command(id, SELLER, sellerKey, withPrice("96000.00")));

        assertThat(replay.termsJson()).contains("\"agreedPrice\":\"95000.00\"");
        assertThat(jdbc.queryForObject("SELECT agreed_price FROM contracts WHERE contract_id = ?", String.class, id))
                .isEqualTo("95000.00");
    }

    @Test
    void sameKeyForADifferentRequestIsRefused() {
        String id = offer();
        UUID key = UUID.randomUUID();
        useCase.execute(command(id, SELLER, key, withPrice("96000.00")));

        assertThatThrownBy(() -> useCase.execute(command(id, SELLER, key, withPrice("97000.00"))))
                .isInstanceOf(IdempotencyKeyReusedException.class);
    }

    @Test
    void keysAreScopedPerActor() {
        String id = offer();
        UUID shared = UUID.randomUUID();
        useCase.execute(command(id, SELLER, shared, withPrice("96000.00")));

        CoffeeContractView buyerView = useCase.execute(command(id, BUYER, shared, withPrice("97000.00")));
        assertThat(buyerView.termsJson()).contains("\"agreedPrice\":\"97000.00\"");
    }

    @Test
    void aRejectedRequestDoesNotConsumeTheKey() {
        String id = offer();
        UUID key = UUID.randomUUID();

        assertThatThrownBy(() -> useCase.execute(command(id, SELLER, key, withPrice("120000.00"))))
                .isInstanceOf(InvalidContractTermsException.class)
                .hasMessageContaining("priceBand");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM idempotency_record WHERE idempotency_key = ?",
                Integer.class, key.toString())).isZero();

        CoffeeContractView fixed = useCase.execute(command(id, SELLER, key, withPrice("96000.00")));
        assertThat(fixed.termsJson()).contains("\"agreedPrice\":\"96000.00\"");
    }

    @Test
    void termsAreFrozenAfterTheFirstSignature() {
        String id = offer();
        signAsBuyer(id);

        assertThatThrownBy(() -> useCase.execute(command(id, SELLER, UUID.randomUUID(), withPrice("96000.00"))))
                .isInstanceOf(ContractConflictException.class)
                .hasMessageContaining("frozen");
    }

    /** Two writers load the same version; the second save must fail instead of silently overwriting the first. */
    @Test
    void concurrentWriterIsRejectedByTheVersion() {
        String id = offer();
        Contract sellerCopy = contracts.findById(new ContractId(id)).orElseThrow();
        Contract buyerCopy = contracts.findById(new ContractId(id)).orElseThrow();

        sellerCopy.reviseCoffeeTerms(SELLER, canonical(withPrice("96000.00")));
        contracts.save(sellerCopy);
        buyerCopy.reviseCoffeeTerms(BUYER, canonical(withPrice("97000.00")));

        assertThatThrownBy(() -> contracts.save(buyerCopy)).isInstanceOf(OptimisticLockingFailureException.class);
        assertThat(jdbc.queryForObject("SELECT agreed_price FROM contracts WHERE contract_id = ?", String.class, id))
                .isEqualTo("96000.00");
    }

    /**
     * #983: the first signature inserts a signature row under the contract row lock without bumping the version. A
     * PATCH that runs while the signer holds the lock must wait and then see that signature, not commit new terms
     * next to a signature on the old hash.
     */
    @Test
    void patchWaitingOnASignerSeesTheSignatureAndIsRefused() throws Exception {
        String id = offer();
        String signedHash = hashOf(id);
        CountDownLatch signerHoldsLock = new CountDownLatch(1);
        CountDownLatch releaseSigner = new CountDownLatch(1);

        CompletableFuture<Void> signer = CompletableFuture.runAsync(() ->
                new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
                    contracts.findByIdForUpdate(new ContractId(id)).orElseThrow();
                    insertBuyerSignature(id, signedHash);
                    signerHoldsLock.countDown();
                    await(releaseSigner);
                }));
        assertThat(signerHoldsLock.await(10, TimeUnit.SECONDS)).isTrue();

        CompletableFuture<CoffeeContractView> patch = CompletableFuture.supplyAsync(() ->
                useCase.execute(command(id, SELLER, UUID.randomUUID(), withPrice("96000.00"))));
        // Give the PATCH time to reach the database while the signature is still uncommitted.
        Thread.sleep(500);
        assertThat(patch).isNotDone();
        releaseSigner.countDown();
        signer.get(10, TimeUnit.SECONDS);

        assertThatThrownBy(() -> patch.get(10, TimeUnit.SECONDS))
                .hasCauseInstanceOf(ContractConflictException.class)
                .hasMessageContaining("frozen");
        assertThat(hashOf(id)).isEqualTo(signedHash);
    }

    private static void await(CountDownLatch latch) {
        try {
            if (!latch.await(10, TimeUnit.SECONDS)) {
                throw new IllegalStateException("latch timed out");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }

    private String offer() {
        String id = UUID.randomUUID().toString();
        contracts.save(Contract.offerCoffee(new ContractId(id), goods().listingId().toString(), BUYER, SELLER,
                "HTX Mua", "HTX Bán", "buyer@example.com", "seller@example.com", canonical(input())));
        return id;
    }

    private CanonicalTerms canonical(ContractTermsInput input) {
        return CanonicalTerms.of(ContractTermsSnapshot.assemble(input, goods(), template, rules), canonicalizer);
    }

    private String hashOf(String id) {
        return jdbc.queryForObject("SELECT signed_content_hash FROM contracts WHERE contract_id = ?", String.class, id);
    }

    private static UpdateContractTermsCommand command(String id, String actor, UUID key, ContractTermsInput terms) {
        return new UpdateContractTermsCommand(id, actor, key, terms);
    }

    private static ContractTermsInput withPrice(String price) {
        ContractTermsInput t = input();
        return new ContractTermsInput(VndAmount.parse(price), t.currency(), t.milestoneSchedule(), t.qualityTerms(),
                t.deliveryTerms(), t.inspectionTerms(), t.priceBand(), t.priceAdjustmentRule(), t.toleranceRate(),
                t.shortfallPenaltyThreshold(), t.buyerPenaltyRate(), t.sellerPenaltyRate(),
                t.forceMajeureReportWindowDays(), t.buyerConfirmWindowDays(), t.buyerDepositRate(),
                t.disputeFloorReleaseRate(), t.sellerDepositRate(), t.level2InspectorOrg(), t.legalProfile(), t.fundingLeadBusinessDays());
    }

    /** A buyer signature row as #97 writes it (consent + verified challenge + signature), straight in SQL. */
    private void signAsBuyer(String contractId) {
        insertBuyerSignature(contractId,
                contracts.findById(new ContractId(contractId)).orElseThrow().getCoffeeTerms().signedContentHash());
    }

    private void insertBuyerSignature(String contractId, String hash) {
        String consentId = UUID.randomUUID().toString();
        String otpId = UUID.randomUUID().toString();
        jdbc.update("INSERT INTO consent_evidence (consent_id, action_type, subject_type, subject_id, actor_user_id,"
                + " actor_role, statement_code, statement_version, statement_hash, presented_content_hash,"
                + " consented_at) VALUES (?, 'SIGN_CONTRACT', 'CONTRACT', ?, ?, 'BUYER', 'SIGN_CONTRACT_AS_BUYER',"
                + " '1.0', ?, ?, NOW(6))", consentId, contractId, BUYER, "c".repeat(64), hash);
        jdbc.update("INSERT INTO signature_otp (otp_id, consent_id, contract_id, signer_role, user_id, auth_time,"
                + " signed_content_hash, otp_hash, sent_at, expires_at, verified_at) VALUES (?, ?, ?, 'BUYER', ?,"
                + " NOW(6), ?, ?, NOW(6), NOW(6) + INTERVAL 5 MINUTE, NOW(6))",
                otpId, consentId, contractId, BUYER, hash, "e".repeat(64));
        jdbc.update("INSERT INTO signature (signature_id, contract_id, signer_role, signer_user_id, otp_id,"
                + " consent_id, auth_time, signed_at, signed_content_hash) VALUES (?, ?, 'BUYER', ?, ?, ?, NOW(6),"
                + " NOW(6), ?)", UUID.randomUUID().toString(), contractId, BUYER, otpId, consentId, hash);
    }
}
