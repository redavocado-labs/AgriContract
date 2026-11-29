package com.agricontract.product.infrastructure.persistence.entity;

import com.agricontract.product.domain.model.vo.PlotReviewReason;
import com.agricontract.product.domain.model.vo.PlotReviewStatus;
import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.Set;

@Entity
@Table(name = "plot_review")
@Getter @Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class PlotReviewJpaEntity {

    @Id
    @Column(name = "review_id", nullable = false, length = 36, columnDefinition = "char(36)")
    private String reviewId;

    @Column(name = "registry_entry_id", nullable = false, updatable = false, length = 255)
    private String registryEntryId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private PlotReviewStatus status;

    @Column(name = "geometry_hash", nullable = false, updatable = false, length = 64, columnDefinition = "char(64)")
    private String geometryHash;

    // POINT only (D113); null for a POLYGON
    @Column(name = "area_hectares", updatable = false, precision = 10, scale = 4)
    private BigDecimal areaHectares;

    // UTC
    @Column(name = "opened_at", nullable = false, updatable = false)
    private LocalDateTime openedAt;

    @Version
    @Column(nullable = false)
    private long version;

    @Builder.Default
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "plot_review_reason", joinColumns = @JoinColumn(name = "review_id"))
    @Enumerated(EnumType.STRING)
    @Column(name = "reason", nullable = false, length = 20)
    private Set<PlotReviewReason> reasons = new HashSet<>();

    @Builder.Default
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "plot_review_overlap", joinColumns = @JoinColumn(name = "review_id"))
    private Set<Overlap> overlaps = new HashSet<>();

    @Embeddable
    @Getter @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    @EqualsAndHashCode
    public static class Overlap {
        @Column(name = "other_registry_entry_id", nullable = false, length = 255)
        private String otherRegistryEntryId;

        @Column(name = "overlap_percent", nullable = false, precision = 5, scale = 2)
        private BigDecimal overlapPercent;
    }
}
