package com.agricontract.product.application.usecase;

import com.agricontract.product.application.dto.CategoryDetail;
import com.agricontract.product.application.dto.ProposeCategoryRequest;
import com.agricontract.product.application.port.SellerOrganizationPort;
import com.agricontract.product.application.port.UserContactPort;
import com.agricontract.product.common.exception.CategoryNotFoundException;
import com.agricontract.product.common.exception.DuplicateCategoryException;
import com.agricontract.product.domain.model.vo.CategoryStatus;
import com.agricontract.product.domain.repository.CategoryRepository;
import com.agricontract.product.infrastructure.persistence.mapper.CategoryMapperImpl;
import com.agricontract.product.infrastructure.persistence.repository.CategoryRepositoryImpl;
import com.agricontract.product.testsupport.PlotFixtures;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.jackson.JacksonAutoConfiguration;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.mock.mockito.MockBean;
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
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

/** renameCategory, archiveCategory, unarchiveCategory on real MySQL (#901 Q4/Q5, D157). */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({CategoryRepositoryImpl.class, CategoryMapperImpl.class, JacksonAutoConfiguration.class,
        RenameCategoryUseCaseImpl.class, ArchiveCategoryUseCaseImpl.class, UnarchiveCategoryUseCaseImpl.class,
        ProposeCategoryUseCaseImpl.class})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Testcontainers(disabledWithoutDocker = true)
class CategoryModerationIntegrationTest {

    @Container
    @ServiceConnection
    static MySQLContainer<?> mysql = new MySQLContainer<>("mysql:8.0");

    @MockBean private UserContactPort userContactPort;
    @MockBean private SellerOrganizationPort organizationPort;
    @Autowired private RenameCategoryUseCase rename;
    @Autowired private ArchiveCategoryUseCase archive;
    @Autowired private UnarchiveCategoryUseCase unarchive;
    @Autowired private ProposeCategoryUseCase propose;
    @Autowired private CategoryRepository categoryRepository;
    @Autowired private JdbcTemplate jdbcTemplate;

    @BeforeEach
    void setUp() {
        PlotFixtures.deletePlotsAndListings(jdbcTemplate);
        jdbcTemplate.update("DELETE FROM products");
        jdbcTemplate.update("DELETE FROM product_domain_events");
        jdbcTemplate.update("DELETE FROM categories");
        when(userContactPort.getEmail(any())).thenReturn("seller@test.vn");
        insert("cat-1", "Ca phe Robusta", "APPROVED");
        insert("cat-2", "Tieu", "PENDING");
        insert("cat-3", "Dieu", "REJECTED");
        jdbcTemplate.update("""
                INSERT INTO products (product_id, name, unit, category_id, created_at, updated_at)
                VALUES ('p-1', 'Ca phe', 'kg', 'cat-1', UTC_TIMESTAMP(), UTC_TIMESTAMP())""");
    }

    private void insert(String id, String name, String status) {
        jdbcTemplate.update("""
                        INSERT INTO categories (category_id, name, normalized_name, status, proposed_by,
                            proposed_by_email, commodity, created_at, updated_at)
                        VALUES (?, ?, LOWER(?), ?, 'seller-1', 'seller1@test.vn', 'COFFEE', UTC_TIMESTAMP(),
                            UTC_TIMESTAMP())""",
                id, name, name, status);
    }

    @Test
    void archiveThenUnarchive_keepsTheIdAndItsProducts() {
        jdbcTemplate.update("UPDATE categories SET proposed_by_org_name = 'HTX Ea Tu' WHERE category_id = 'cat-1'");
        CategoryDetail archived = archive.execute("cat-1");
        assertThat(archived.proposedByOrgName()).isEqualTo("HTX Ea Tu");
        assertThat(archived.status()).isEqualTo(CategoryStatus.ARCHIVED);
        assertThat(archived.productCount()).isEqualTo(1);
        assertThat(categoryRepository.findAllApprovedOrderByName()).isEmpty();

        CategoryDetail back = unarchive.execute("cat-1");
        assertThat(back.categoryId()).isEqualTo("cat-1");
        assertThat(back.status()).isEqualTo(CategoryStatus.APPROVED);
        assertThat(back.productCount()).isEqualTo(1);
        assertThat(back.createdAt()).isNotNull();
        assertThat(categoryRepository.findAllApprovedOrderByName()).extracting(c -> c.getCategoryId().value())
                .containsExactly("cat-1");
    }

    @Test
    void archive_andUnarchive_wrongStatus_is409_unknown_is404() {
        assertThatThrownBy(() -> archive.execute("cat-2")).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> archive.execute("cat-3")).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> unarchive.execute("cat-1")).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> unarchive.execute("cat-2")).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> unarchive.execute("cat-3")).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> archive.execute("missing")).isInstanceOf(CategoryNotFoundException.class);
        assertThatThrownBy(() -> unarchive.execute("missing")).isInstanceOf(CategoryNotFoundException.class);
    }

    @Test
    void archivedName_staysTaken_forProposalsAndRenames() {
        archive.execute("cat-1");

        assertThatThrownBy(() -> propose.execute(new ProposeCategoryRequest(null, "Cà phê Robusta"), "seller-2"))
                .isInstanceOf(DuplicateCategoryException.class);
        assertThatThrownBy(() -> rename.execute("cat-2", "CA PHE ROBUSTA"))
                .isInstanceOf(DuplicateCategoryException.class);
    }

    @Test
    void rename_pendingOrApproved_keepsTheId_rejectedOrArchived_is409() {
        CategoryDetail renamed = rename.execute("cat-1", "Robusta Đắk Lắk");
        assertThat(renamed.categoryId()).isEqualTo("cat-1");
        assertThat(renamed.name()).isEqualTo("Robusta Đắk Lắk");
        assertThat(renamed.productCount()).isEqualTo(1);
        assertThat(rename.execute("cat-2", "Hat tieu").status()).isEqualTo(CategoryStatus.PENDING);
        // the category's own name, spelled differently, is no conflict
        assertThat(rename.execute("cat-2", "Hạt Tiêu").name()).isEqualTo("Hạt Tiêu");

        assertThatThrownBy(() -> rename.execute("cat-3", "Hat dieu")).isInstanceOf(IllegalStateException.class);
        archive.execute("cat-1");
        assertThatThrownBy(() -> rename.execute("cat-1", "Robusta")).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> rename.execute("cat-2", "Dieu")).isInstanceOf(DuplicateCategoryException.class);
        assertThatThrownBy(() -> rename.execute("missing", "X")).isInstanceOf(CategoryNotFoundException.class);
    }
}
