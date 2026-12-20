package com.agricontract.product.domain.model;

import com.agricontract.product.domain.event.CategoryApprovedEvent;
import com.agricontract.product.domain.event.CategoryRejectedEvent;
import com.agricontract.product.domain.event.DomainEvent;
import com.agricontract.product.domain.model.vo.CategoryId;
import com.agricontract.product.domain.model.vo.CategoryStatus;
import com.agricontract.product.domain.model.vo.Commodity;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.*;

class CategoryTest {

    private static final CategoryId CATEGORY_ID = new CategoryId("category-1");
    private static final String NAME = "Ca Phe";
    private static final String NORMALIZED_NAME = "ca phe";
    private static final String PROPOSED_BY = "seller-1";
    private static final String PROPOSED_BY_EMAIL = "seller@test.com";

    private Category pending() {
        return Category.propose(CATEGORY_ID, NAME, NORMALIZED_NAME, PROPOSED_BY, PROPOSED_BY_EMAIL);
    }

    @Test
    void propose_happyPath_statusPendingNoEvent() {
        Category category = pending();

        assertThat(category.getStatus()).isEqualTo(CategoryStatus.PENDING);
        assertThat(category.getName()).isEqualTo(NAME);
        assertThat(category.getNormalizedName()).isEqualTo(NORMALIZED_NAME);
        assertThat(category.getProposedBy()).isEqualTo(PROPOSED_BY);
        assertThat(category.pullDomainEvents()).isEmpty();
    }

    @Test
    void propose_blankName_throws() {
        assertThatThrownBy(() -> Category.propose(CATEGORY_ID, " ", NORMALIZED_NAME, PROPOSED_BY, PROPOSED_BY_EMAIL))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void approve_fromPending_statusApprovedAndEventEmitted() {
        Category category = pending();

        category.approve(Commodity.COFFEE);

        assertThat(category.getStatus()).isEqualTo(CategoryStatus.APPROVED);
        assertThat(category.getCommodity()).isEqualTo(Commodity.COFFEE);
        assertThat(category.isApprovedCoffee()).isTrue();
        List<DomainEvent> events = category.pullDomainEvents();
        assertThat(events).hasSize(1);
        assertThat(events.get(0)).isInstanceOf(CategoryApprovedEvent.class);
        CategoryApprovedEvent event = (CategoryApprovedEvent) events.get(0);
        assertThat(event.getCategoryId()).isEqualTo(CATEGORY_ID.value());
        assertThat(event.getProposedByEmail()).isEqualTo(PROPOSED_BY_EMAIL);
    }

    @Test
    void approve_notPending_throws() {
        Category category = pending();
        category.approve(Commodity.COFFEE);

        assertThatThrownBy(() -> category.approve(Commodity.COFFEE)).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void approve_nullCommodity_throwsAndStaysPending() {
        Category category = pending();

        assertThatThrownBy(() -> category.approve(null)).isInstanceOf(IllegalArgumentException.class);

        assertThat(category.getStatus()).isEqualTo(CategoryStatus.PENDING);
        assertThat(category.pullDomainEvents()).isEmpty();
    }

    private Category approvedBeforeV7() {
        return Category.reconstruct(CATEGORY_ID, NAME, NORMALIZED_NAME, CategoryStatus.APPROVED, null,
                PROPOSED_BY, PROPOSED_BY_EMAIL, null);
    }

    @Test
    void assignCommodity_legacyApproved_becomesApprovedCoffeeWithoutEvent() {
        Category category = approvedBeforeV7();
        assertThat(category.isApprovedCoffee()).isFalse();

        category.assignCommodity(Commodity.COFFEE);

        assertThat(category.getCommodity()).isEqualTo(Commodity.COFFEE);
        assertThat(category.isApprovedCoffee()).isTrue();
        assertThat(category.pullDomainEvents()).isEmpty();
    }

    @Test
    void assignCommodity_alreadyAssigned_throws() {
        Category category = pending();
        category.approve(Commodity.COFFEE);

        assertThatThrownBy(() -> category.assignCommodity(Commodity.COFFEE)).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void assignCommodity_notApproved_throws() {
        Category category = pending();

        assertThatThrownBy(() -> category.assignCommodity(Commodity.COFFEE)).isInstanceOf(IllegalStateException.class);
        assertThat(category.getCommodity()).isNull();
    }

    @Test
    void assignCommodity_null_throws() {
        Category category = approvedBeforeV7();

        assertThatThrownBy(() -> category.assignCommodity(null)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void reject_fromPending_statusRejectedAndEventEmitted() {
        Category category = pending();

        category.reject("duplicate meaning");

        assertThat(category.getStatus()).isEqualTo(CategoryStatus.REJECTED);
        assertThat(category.getRejectionReason()).isEqualTo("duplicate meaning");
        List<DomainEvent> events = category.pullDomainEvents();
        assertThat(events).hasSize(1);
        assertThat(events.get(0)).isInstanceOf(CategoryRejectedEvent.class);
        CategoryRejectedEvent event = (CategoryRejectedEvent) events.get(0);
        assertThat(event.getRejectionReason()).isEqualTo("duplicate meaning");
    }

    @Test
    void reject_blankReason_throws() {
        Category category = pending();

        assertThatThrownBy(() -> category.reject(" ")).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void reject_notPending_throws() {
        Category category = pending();
        category.reject("bad name");

        assertThatThrownBy(() -> category.reject("again")).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void pullDomainEvents_clearsInternalList() {
        Category category = pending();
        category.approve(Commodity.COFFEE);

        category.pullDomainEvents();

        assertThat(category.pullDomainEvents()).isEmpty();
    }

    // ---------- rename / archive / unarchive (#901, D157) ----------

    private Category approved() {
        Category category = pending();
        category.approve(Commodity.COFFEE);
        category.pullDomainEvents();
        return category;
    }

    @Test
    void rename_pendingOrApproved_changesNameKeepsIdAndStatus() {
        Category pending = pending();
        pending.rename("Ca Phe Moi", "ca phe moi");
        assertThat(pending.getName()).isEqualTo("Ca Phe Moi");
        assertThat(pending.getNormalizedName()).isEqualTo("ca phe moi");
        assertThat(pending.getStatus()).isEqualTo(CategoryStatus.PENDING);

        Category approved = approved();
        approved.rename("Robusta", "robusta");
        assertThat(approved.getCategoryId()).isEqualTo(CATEGORY_ID);
        assertThat(approved.getStatus()).isEqualTo(CategoryStatus.APPROVED);
        assertThat(approved.pullDomainEvents()).isEmpty();
    }

    @Test
    void rename_rejectedOrArchived_isAStateConflict() {
        Category rejected = pending();
        rejected.reject("trung");
        assertThatThrownBy(() -> rejected.rename("X", "x")).isInstanceOf(IllegalStateException.class);

        Category archived = approved();
        archived.archive();
        assertThatThrownBy(() -> archived.rename("X", "x")).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> pending().rename(" ", "x")).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void archive_thenUnarchive_roundTrip() {
        Category category = approved();

        category.archive();
        assertThat(category.getStatus()).isEqualTo(CategoryStatus.ARCHIVED);
        assertThat(category.isApprovedCoffee()).isFalse();

        category.unarchive();
        assertThat(category.getStatus()).isEqualTo(CategoryStatus.APPROVED);
        assertThat(category.getCommodity()).isEqualTo(Commodity.COFFEE);
        assertThat(category.isApprovedCoffee()).isTrue();
    }

    @Test
    void archive_onlyFromApproved_unarchive_onlyFromArchived() {
        assertThatThrownBy(() -> pending().archive()).isInstanceOf(IllegalStateException.class);
        Category rejected = pending();
        rejected.reject("trung");
        assertThatThrownBy(rejected::archive).isInstanceOf(IllegalStateException.class);
        Category archived = approved();
        archived.archive();
        assertThatThrownBy(archived::archive).isInstanceOf(IllegalStateException.class);

        assertThatThrownBy(() -> approved().unarchive()).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> pending().unarchive()).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(rejected::unarchive).isInstanceOf(IllegalStateException.class);
    }
}
