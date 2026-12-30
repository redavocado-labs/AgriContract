package com.agricontract.product.infrastructure.persistence.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.Instant;
import java.time.LocalDateTime;

@Entity
@Table(name = "products")
@Getter @Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ProductJpaEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "product_id", nullable = false, unique = true, length = 255)
    private String productId;

    @Column(nullable = false, length = 255)
    private String name;

    @Column(nullable = false, length = 50)
    private String unit;

    @Column(name = "category_id", length = 255)
    private String categoryId;

    @Column(columnDefinition = "JSON", nullable = false)
    private String images;

    @Column(name = "crop_year")
    private Integer cropYear;

    @Column(name = "harvest_season", length = 100)
    private String harvestSeason;

    // JSON array of strings; null = not declared
    @Column(columnDefinition = "JSON")
    private String certifications;

    // owner (V23), set on insert and never updated; both null on older rows
    @Column(name = "seller_organization_id", length = 36, updatable = false)
    private String sellerOrganizationId;

    @Column(name = "created_by", length = 255, updatable = false)
    private String createdBy;

    // archiveProduct (V27); null = in use
    @Column(name = "archived_at")
    private Instant archivedAt;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at")
    private LocalDateTime updatedAt;
}
