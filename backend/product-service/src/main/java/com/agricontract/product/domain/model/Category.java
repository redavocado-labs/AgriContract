package com.agricontract.product.domain.model;

import com.agricontract.product.domain.event.CategoryApprovedEvent;
import com.agricontract.product.domain.event.CategoryRejectedEvent;
import com.agricontract.product.domain.event.DomainEvent;
import com.agricontract.product.domain.model.vo.CategoryId;
import com.agricontract.product.domain.model.vo.CategoryStatus;
import com.agricontract.product.domain.model.vo.Commodity;
import lombok.Getter;

import java.util.ArrayList;
import java.util.List;

// Aggregate Root
// State machine: PENDING → APPROVED | REJECTED; APPROVED ⇄ ARCHIVED (D157)
@Getter
public class Category {

    private CategoryId categoryId;
    private String name;
    private String normalizedName;
    private CategoryStatus status;
    private String rejectionReason;
    private String proposedBy;
    private String proposedByEmail;
    // the proposer's organization name when the category was proposed (#836); null when unknown
    private String proposedByOrgName;
    // set by the Operator on approval; null for categories approved before V7 until assignCommodity() maps them
    private Commodity commodity;
    // #993: optimistic lock of the stored row, null until first saved. Two OPERATORs deciding the same PENDING
    // category at once: the second save fails instead of overwriting the first (and emailing a contradiction).
    private Long version;

    private final List<DomainEvent> domainEvents = new ArrayList<>();

    private Category() {
    }

    public static Category reconstruct(CategoryId categoryId, String name, String normalizedName,
                                        CategoryStatus status, String rejectionReason,
                                        String proposedBy, String proposedByEmail, Commodity commodity) {
        return reconstruct(categoryId, name, normalizedName, status, rejectionReason, proposedBy, proposedByEmail,
                commodity, null);
    }

    public static Category reconstruct(CategoryId categoryId, String name, String normalizedName,
                                        CategoryStatus status, String rejectionReason,
                                        String proposedBy, String proposedByEmail, Commodity commodity,
                                        Long version) {
        Category category = new Category();
        category.version = version;
        category.categoryId = categoryId;
        category.name = name;
        category.normalizedName = normalizedName;
        category.status = status;
        category.rejectionReason = rejectionReason;
        category.proposedBy = proposedBy;
        category.proposedByEmail = proposedByEmail;
        category.commodity = commodity;
        return category;
    }

    public static Category propose(CategoryId categoryId, String name, String normalizedName,
                                    String proposedBy, String proposedByEmail) {
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("Category name must not be blank");
        }
        if (normalizedName == null || normalizedName.isBlank()) {
            throw new IllegalArgumentException("Category normalizedName must not be blank");
        }
        Category category = new Category();
        category.categoryId = categoryId;
        category.name = name;
        category.normalizedName = normalizedName;
        category.status = CategoryStatus.PENDING;
        category.proposedBy = proposedBy;
        category.proposedByEmail = proposedByEmail;
        return category;
    }

    // The Operator maps the category to its commodity at approval (design §9): the single, one-time mapping point.
    public void approve(Commodity commodity) {
        if (this.status != CategoryStatus.PENDING) {
            throw new IllegalStateException("Category status must be PENDING");
        }
        requireCommodity(commodity);
        this.status = CategoryStatus.APPROVED;
        this.commodity = commodity;
        this.domainEvents.add(new CategoryApprovedEvent(this.categoryId.value(), this.name, this.proposedByEmail));
    }

    // Maps a category approved before V7 added the commodity column. Still one-time: a category that already has a
    // commodity cannot be remapped, since products and listings have snapshotted it.
    public void assignCommodity(Commodity commodity) {
        if (this.status != CategoryStatus.APPROVED) {
            throw new IllegalStateException("Category status must be APPROVED");
        }
        if (this.commodity != null) {
            throw new IllegalStateException("Category commodity is already assigned");
        }
        requireCommodity(commodity);
        this.commodity = commodity;
    }

    public void reject(String reason) {
        if (this.status != CategoryStatus.PENDING) {
            throw new IllegalStateException("Category status must be PENDING");
        }
        if (reason == null || reason.isBlank()) {
            throw new IllegalArgumentException("Rejection reason must not be blank");
        }
        this.status = CategoryStatus.REJECTED;
        this.rejectionReason = reason;
        this.domainEvents.add(new CategoryRejectedEvent(this.categoryId.value(), this.name, this.proposedByEmail, reason));
    }

    /**
     * Operator rename (renameCategory, #901 Q4): PENDING or APPROVED only. Products and listings keep the category
     * id; new contract snapshots read the current name. The caller checks the name against every other category.
     */
    public void rename(String name, String normalizedName) {
        if (this.status != CategoryStatus.PENDING && this.status != CategoryStatus.APPROVED) {
            throw new IllegalStateException("Category status must be PENDING or APPROVED to rename it");
        }
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("Category name must not be blank");
        }
        if (normalizedName == null || normalizedName.isBlank()) {
            throw new IllegalArgumentException("Category normalizedName must not be blank");
        }
        this.name = name;
        this.normalizedName = normalizedName;
    }

    /** archiveCategory (D157): APPROVED → ARCHIVED. The name stays taken, so unarchive can bring it back. */
    public void archive() {
        if (this.status != CategoryStatus.APPROVED) {
            throw new IllegalStateException("Category status must be APPROVED to archive it");
        }
        this.status = CategoryStatus.ARCHIVED;
    }

    /** unarchiveCategory (D157): ARCHIVED → APPROVED, same id, so its products and listings point at it again. */
    public void unarchive() {
        if (this.status != CategoryStatus.ARCHIVED) {
            throw new IllegalStateException("Category status must be ARCHIVED to unarchive it");
        }
        this.status = CategoryStatus.APPROVED;
    }

    // New products and listings need an approved coffee category (design §1, matrix 22).
    public boolean isApprovedCoffee() {
        return status == CategoryStatus.APPROVED && commodity == Commodity.COFFEE;
    }

    private static void requireCommodity(Commodity commodity) {
        if (commodity == null) {
            throw new IllegalArgumentException("Category commodity must not be null");
        }
    }

    public List<DomainEvent> pullDomainEvents() {
        List<DomainEvent> events = new ArrayList<>(this.domainEvents);
        this.domainEvents.clear();
        return events;
    }

    /** Copied once at propose, or when persistence rebuilds the category. */
    public void proposedByOrganization(String organizationName) {
        this.proposedByOrgName = organizationName;
    }
}
