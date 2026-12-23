package com.agricontract.contract.infrastructure.persistence;

import com.agricontract.contract.domain.model.Contract;
import com.agricontract.contract.domain.model.consent.SignerRole;
import com.agricontract.contract.domain.model.terms.CanonicalTerms;
import com.agricontract.contract.domain.model.terms.ContractTemplateProfile;
import com.agricontract.contract.domain.model.terms.ContractTermsRules;
import com.agricontract.contract.domain.model.terms.ContractTermsSnapshot;
import com.agricontract.contract.domain.model.terms.TermsCanonicalizer;
import com.agricontract.contract.domain.model.vo.ContractStatus;
import com.agricontract.contract.domain.repository.ContractFilter;
import com.agricontract.contract.domain.repository.ContractSummary;
import com.agricontract.contract.domain.repository.PageQuery;
import com.agricontract.contract.infrastructure.persistence.mapper.ContractMapper;
import com.agricontract.contract.infrastructure.persistence.repository.ContractRepositoryImpl;
import com.agricontract.contract.infrastructure.persistence.signature.JdbcSignatureRepository;
import com.agricontract.contract.infrastructure.terms.ContractTermsConfiguration;
import com.agricontract.contract.infrastructure.terms.JcsTermsCanonicalizer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.autoconfigure.jackson.JacksonAutoConfiguration;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;

import static com.agricontract.contract.domain.model.terms.CoffeeTermsFixtures.goods;
import static com.agricontract.contract.domain.model.terms.CoffeeTermsFixtures.input;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** The filters of listContracts and exportMyContracts on real MySQL (#856): both must pick the same contracts. */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@ImportAutoConfiguration(JacksonAutoConfiguration.class)
@Import({ContractRepositoryImpl.class, JdbcSignatureRepository.class, ContractMapper.class, JcsTermsCanonicalizer.class,
        ContractTermsConfiguration.class})
@Testcontainers
class ContractFilterIntegrationTest {

    @Container
    static final MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:8.0.42");

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", MYSQL::getJdbcUrl);
        registry.add("spring.datasource.username", () -> "root");
        registry.add("spring.datasource.password", MYSQL::getPassword);
        registry.add("spring.jpa.hibernate.ddl-auto", () -> "validate");
    }

    @Autowired ContractRepositoryImpl contracts;
    @Autowired JdbcTemplate jdbc;
    @Autowired TermsCanonicalizer canonicalizer;
    @Autowired ContractTermsRules rules;
    @Autowired ContractTemplateProfile template;

    private CanonicalTerms terms;

    /** "me" buys in c1 and c2, sells in c3; c4 is between two others. */
    @BeforeEach
    void rows() {
        terms = CanonicalTerms.of(ContractTermsSnapshot.assemble(input(), goods(), template, rules), canonicalizer);
        insert("c1", "me", "ann", "Robusta Đắk Lắk", "Tôi", "HTX Ánh Dương", "OFFERED", "2026-12-01T00:00:00Z");
        insert("c2", "me", "bob", "Arabica 100% chín", "Tôi", "Công ty Bình", "ACTIVE", "2026-12-02T00:00:00Z");
        insert("c3", "ann", "me", "Robusta Gia Lai", "HTX Ánh Dương", "Tôi", "NEGOTIATING", "2026-12-03T00:00:00Z");
        insert("c4", "ann", "bob", "Robusta Kon Tum", "HTX Ánh Dương", "Công ty Bình", "OFFERED", "2026-12-04T00:00:00Z");
    }

    @Test
    void aParticipantSeesOnlyTheirOwnContracts_onEitherSideOrOne_newestFirst() {
        assertThat(ids(filter(null, null, null, null, null, null, null))).containsExactly("c3", "c2", "c1");
        assertThat(ids(filter(SignerRole.BUYER, null, null, null, null, null, null))).containsExactly("c2", "c1");
        assertThat(ids(filter(SignerRole.SELLER, null, null, null, null, null, null))).containsExactly("c3");
    }

    @Test
    void textMatchesTheProductOrTheOtherParty_neverMyOwnName_andWildcardsAreText() {
        assertThat(ids(text("robusta"))).containsExactly("c3", "c1");
        assertThat(ids(text("ánh dương"))).containsExactly("c3", "c1");
        assertThat(ids(text("Tôi"))).isEmpty();
        assertThat(ids(text("100%"))).containsExactly("c2");
        assertThat(ids(text("%"))).containsExactly("c2");
        assertThat(ids(text("_"))).isEmpty();
        assertThat(ids(text("' OR '1'='1"))).isEmpty();
    }

    @Test
    void statusListingCounterpartyAndCreationTimeNarrowTheList() {
        assertThat(ids(filter(null, ContractStatus.ACTIVE, null, null, null, null, null))).containsExactly("c2");
        assertThat(ids(filter(null, null, "listing-c1", null, null, null, null))).containsExactly("c1");
        assertThat(ids(filter(null, null, null, "ann", null, null, null))).containsExactly("c3", "c1");
        assertThat(ids(filter(null, null, null, "me", null, null, null))).isEmpty();
        assertThat(ids(filter(null, null, null, null, "2026-12-02T00:00:00Z", "2026-12-03T00:00:00Z", null)))
                .as("from is included, to is not").containsExactly("c2");
    }

    @Test
    void needsMySignatureKeepsOpenOffersIHaveNotSignedOnTheCurrentTerms() {
        assertThat(ids(needsMySignature())).containsExactly("c3", "c1");

        sign("c1", "SELLER", "a");
        assertThat(ids(needsMySignature())).as("the other party's signature is not mine").containsExactly("c3", "c1");
        sign("c1", "BUYER", "a");
        assertThat(ids(needsMySignature())).containsExactly("c3");
        sign("c3", "SELLER", "b");
        assertThat(ids(needsMySignature())).as("signed on other terms").containsExactly("c3");
    }

    @Test
    void theSummaryCarriesTheColumnsOfTheExport() {
        ContractSummary row = contracts.findSummaries(text("Đắk Lắk")).getFirst();

        assertThat(row.createdAt()).isEqualTo(Instant.parse("2026-12-01T00:00:00Z"));
        assertThat(row.status()).isEqualTo(ContractStatus.OFFERED);
        assertThat(row.sellerOrgName()).isEqualTo("HTX Ánh Dương");
        assertThat(row.quantity()).isEqualByComparingTo("2500.5");
        assertThat(row.agreedPrice()).isEqualByComparingTo("95000.00");
        assertThat(row.deliveryDeadline()).hasToString("2027-01-31");
    }

    @Test
    void pagesFollowTheSortWithoutRepeatingARow_andAnUnknownSortIsRefused() {
        ContractFilter mine = filter(null, null, null, null, null, null, null);
        assertThat(contracts.find(mine, new PageQuery(0, 2, "createdAt", false))).extracting(this::id)
                .containsExactly("c1", "c2");
        assertThat(contracts.find(mine, new PageQuery(1, 2, "createdAt", false))).extracting(this::id)
                .containsExactly("c3");
        assertThatThrownBy(() -> contracts.find(mine, new PageQuery(0, 2, "buyerEmail", false)))
                .hasMessageContaining("sortBy must be one of [createdAt, updatedAt]");
    }

    /** What the list shows; the export and the total are checked against it every time. */
    private List<String> ids(ContractFilter filter) {
        List<String> listed = contracts.find(filter, PageQuery.of(0, 20)).stream().map(this::id).toList();
        assertThat(contracts.findSummaries(filter)).extracting(ContractSummary::contractId)
                .containsExactlyElementsOf(listed);
        assertThat(contracts.count(filter)).isEqualTo(listed.size());
        return listed;
    }

    private String id(Contract contract) {
        return contract.getContractId().value();
    }

    private static ContractFilter filter(SignerRole role, ContractStatus status, String listing, String counterparty,
                                         String from, String before, Boolean needsMySignature) {
        return new ContractFilter("me", role, status, null, listing, counterparty,
                from == null ? null : Instant.parse(from), before == null ? null : Instant.parse(before),
                needsMySignature);
    }

    private static ContractFilter text(String q) {
        return new ContractFilter("me", null, null, q, null, null, null, null, null);
    }

    private static ContractFilter needsMySignature() {
        return filter(null, null, null, null, null, null, true);
    }

    private void insert(String id, String buyer, String seller, String product, String buyerOrg, String sellerOrg,
                        String status, String createdAt) {
        jdbc.update("INSERT INTO contracts (contract_id, listing_id, buyer_id, seller_id, product_name, buyer_org_name,"
                        + " seller_org_name, buyer_email, seller_email, quantity, quantity_unit, agreed_price, currency,"
                        + " delivery_deadline, status, terms_snapshot, signed_content_hash, version, created_at)"
                        + " VALUES (?, ?, ?, ?, ?, ?, ?, 'b@x.test', 's@x.test', 2500.5, 'KG', 95000.00, 'VND',"
                        + " '2027-01-31', ?, ?, ?, 0, ?)",
                id, "listing-" + id, buyer, seller, product, buyerOrg, sellerOrg, status, terms.canonicalJson(),
                terms.signedContentHash(),
                LocalDateTime.ofInstant(Instant.parse(createdAt), ZoneId.systemDefault()));
    }

    /** "a" signs the current terms, anything else signs other terms. The OTP and consent rows are not under test. */
    private void sign(String contractId, String role, String signed) {
        jdbc.execute("SET FOREIGN_KEY_CHECKS = 0");
        jdbc.update("INSERT INTO signature (signature_id, contract_id, signer_role, signer_user_id, otp_id, consent_id,"
                        + " auth_time, signed_at, signed_content_hash) VALUES (UUID(), ?, ?, 'x', UUID(), UUID(),"
                        + " NOW(6), NOW(6), ?)", contractId, role,
                "a".equals(signed) ? terms.signedContentHash() : "0".repeat(64));
        jdbc.execute("SET FOREIGN_KEY_CHECKS = 1");
    }
}
