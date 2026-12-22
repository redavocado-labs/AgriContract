package com.agricontract.product.infrastructure.persistence.repository;

import com.agricontract.product.domain.model.Category;
import com.agricontract.product.domain.model.vo.CategoryId;
import com.agricontract.product.domain.model.vo.CategoryStatus;
import com.agricontract.product.domain.model.vo.Commodity;
import com.agricontract.product.domain.repository.CategoryListing;
import com.agricontract.product.domain.repository.PageQuery;
import com.agricontract.product.testsupport.PlotFixtures;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.TimeZone;
import com.agricontract.product.domain.repository.CategoryRepository;
import com.agricontract.product.infrastructure.persistence.mapper.CategoryMapperImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.jackson.JacksonAutoConfiguration;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** listApprovedCategories on real MySQL: APPROVED only, ordered by name, legacy commodity read back as null. */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({CategoryRepositoryImpl.class, CategoryMapperImpl.class, JacksonAutoConfiguration.class})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Testcontainers(disabledWithoutDocker = true)
class CategoryPersistenceTest {

    @Container
    @ServiceConnection
    static MySQLContainer<?> mysql = new MySQLContainer<>("mysql:8.0");

    @Autowired private CategoryRepository categoryRepository;
    @Autowired private JdbcTemplate jdbcTemplate;

    private void insert(String id, String name, String status, String commodity) {
        jdbcTemplate.update("""
                        INSERT INTO categories (category_id, name, normalized_name, status, proposed_by,
                            proposed_by_email, commodity, created_at, updated_at)
                        VALUES (?, ?, ?, ?, 'seller-1', 'seller1@test.vn', ?, UTC_TIMESTAMP(), UTC_TIMESTAMP())""",
                id, name, id, status, commodity);
    }

    // #901: who proposed it and when, for the category lists
    private void insert(String id, String name, String status, String proposedBy, String createdAt) {
        jdbcTemplate.update("""
                        INSERT INTO categories (category_id, name, normalized_name, status, proposed_by,
                            proposed_by_email, created_at, updated_at)
                        VALUES (?, ?, ?, ?, ?, 'p@test.vn', ?, ?)""",
                id, name, id, status, proposedBy, createdAt, createdAt);
    }

    private void product(String productId, String categoryId) {
        jdbcTemplate.update("""
                        INSERT INTO products (product_id, name, unit, category_id, created_at, updated_at)
                        VALUES (?, 'Ca phe', 'kg', ?, UTC_TIMESTAMP(), UTC_TIMESTAMP())""", productId, categoryId);
    }

    @BeforeEach
    void setUp() {
        PlotFixtures.deletePlotsAndListings(jdbcTemplate);
        jdbcTemplate.update("DELETE FROM products");
        jdbcTemplate.update("DELETE FROM categories");
    }

    @Test
    void approvedOnly_orderedByName_legacyCommodityNull() {
        insert("cat-3", "Tiêu", "APPROVED", null);
        insert("cat-1", "Cà phê", "APPROVED", "COFFEE");
        insert("cat-2", "Ca cao", "APPROVED", null);
        insert("cat-4", "Bơ", "PENDING", null);
        insert("cat-5", "Điều", "REJECTED", null);

        assertThat(categoryRepository.findAllApprovedOrderByName())
                .extracting(c -> c.getCategoryId().value() + ":" + c.getName() + ":" + c.getCommodity())
                .containsExactly("cat-2:Ca cao:null", "cat-1:Cà phê:COFFEE", "cat-3:Tiêu:null");
    }

    // #993: two OPERATORs load the same PENDING category; the second decision to save is refused (409 STATE_CONFLICT)
    // and writes nothing: the row keeps the first decision and only its event reaches the outbox.
    @Test
    void concurrentDecisions_onlyTheFirstSaveCommits() {
        jdbcTemplate.update("DELETE FROM product_domain_events");
        Category proposed = Category.propose(new CategoryId("cat-9"), "Hồ tiêu", "ho tieu", "seller-1", "seller1@test.vn");
        categoryRepository.save(proposed);
        Category first = categoryRepository.findById(new CategoryId("cat-9")).orElseThrow();
        Category second = categoryRepository.findById(new CategoryId("cat-9")).orElseThrow();

        first.approve(Commodity.COFFEE);
        categoryRepository.save(first);
        second.reject("Trùng danh mục");

        assertThatThrownBy(() -> categoryRepository.save(second))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("changed by another request");
        Category stored = categoryRepository.findById(new CategoryId("cat-9")).orElseThrow();
        assertThat(stored.getStatus()).isEqualTo(CategoryStatus.APPROVED);
        assertThat(stored.getRejectionReason()).isNull();
        assertThat(jdbcTemplate.queryForList("SELECT event_type FROM product_domain_events", String.class))
                .containsExactly("category.approved");
    }

    @Test
    void noApprovedCategory_isEmpty() {
        insert("cat-4", "Bơ", "PENDING", null);

        assertThat(categoryRepository.findAllApprovedOrderByName()).isEmpty();
    }

    // listMyCategoryProposals (#901): only the caller's, any status, newest first, with createdAt and productCount
    @Test
    void proposedBy_newestFirst_withCreatedAtAndProductCount() {
        insert("cat-1", "Ca phe Robusta", "APPROVED", "seller-1", "2026-12-01 03:00:00");
        insert("cat-2", "Ca phe Arabica", "REJECTED", "seller-1", "2026-12-02 03:00:00");
        insert("cat-3", "Tieu", "PENDING", "seller-2", "2026-12-03 03:00:00");
        product("p-1", "cat-1");
        product("p-2", "cat-1");

        List<CategoryListing> mine = categoryRepository.findProposedBy("seller-1");

        assertThat(mine).extracting(l -> l.category().getCategoryId().value()).containsExactly("cat-2", "cat-1");
        assertThat(mine.get(0).createdAt()).isEqualTo(Instant.parse("2026-12-02T03:00:00Z"));
        assertThat(mine).extracting(CategoryListing::productCount).containsExactly(0L, 2L);
        assertThat(categoryRepository.findProposedBy("nobody")).isEmpty();
    }

    // created_at is written in UTC whatever the JVM zone is (review on #950: @CreationTimestamp used the JVM zone).
    // The zone stays set for the write and the read, as in a service that runs in that zone: the JDBC driver converts
    // with the JVM zone both ways, so changing it between the two would shift the value by itself.
    @Test
    void createdAt_isUtc_evenWhenTheJvmZoneIsNot() {
        TimeZone original = TimeZone.getDefault();
        Instant createdAt;
        try {
            TimeZone.setDefault(TimeZone.getTimeZone("Asia/Ho_Chi_Minh"));
            categoryRepository.save(Category.propose(new CategoryId("cat-tz"), "Ca phe", "ca phe",
                    "seller-tz", "tz@test.vn"));
            createdAt = categoryRepository.findProposedBy("seller-tz").get(0).createdAt();
        } finally {
            TimeZone.setDefault(original);
        }

        assertThat(Duration.between(createdAt, Instant.now()).abs()).isLessThan(Duration.ofSeconds(5));
    }

    // listCategoriesForReview (#901): PENDING oldest first, anything else by name; q contains, case-insensitive
    @Test
    void forReview_ordersAndFilters() {
        insert("cat-1", "Ca phe Robusta", "PENDING", "seller-1", "2026-12-03 03:00:00");
        insert("cat-2", "Ca cao", "PENDING", "seller-1", "2026-12-01 03:00:00");
        insert("cat-3", "Bo_sap", "APPROVED", "seller-2", "2026-12-02 03:00:00");
        insert("cat-4", "Tieu", "REJECTED", "seller-2", "2026-12-04 03:00:00");

        assertThat(ids(CategoryStatus.PENDING, null)).containsExactly("cat-2", "cat-1");
        assertThat(ids(null, null)).containsExactly("cat-3", "cat-2", "cat-1", "cat-4");
        assertThat(ids(null, "CA ")).containsExactly("cat-2", "cat-1");
        assertThat(ids(null, "o_s")).containsExactly("cat-3");
        assertThat(ids(null, "%")).isEmpty();
        assertThat(categoryRepository.countForReview(CategoryStatus.PENDING, null)).isEqualTo(2);
        assertThat(categoryRepository.countForReview(null, "ca")).isEqualTo(2);
        assertThat(categoryRepository.findForReview(null, null, PageQuery.of(1, 3)))
                .extracting(l -> l.category().getCategoryId().value()).containsExactly("cat-4");
    }

    private List<String> ids(CategoryStatus status, String q) {
        return categoryRepository.findForReview(status, q, PageQuery.of(0, 20)).stream()
                .map(l -> l.category().getCategoryId().value()).toList();
    }
}
