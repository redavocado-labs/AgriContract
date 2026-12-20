package com.agricontract.product.infrastructure.persistence.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

// A buyer account's saved listing (V18, #901); unique per (user_id, listing_id).
@Entity
@Table(name = "saved_listings")
@Getter @Setter
@NoArgsConstructor
public class SavedListingJpaEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false, length = 255, updatable = false)
    private String userId;

    @Column(name = "listing_id", nullable = false, length = 255, updatable = false)
    private String listingId;

    // UTC
    @Column(name = "saved_at", nullable = false, updatable = false)
    private LocalDateTime savedAt;
}
