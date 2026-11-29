package com.agricontract.product.infrastructure.persistence.entity;

import com.agricontract.product.domain.model.vo.PlotReviewDecisionType;
import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;

// Append-only: one row per Operator decision, never updated or deleted.
@Entity
@Table(name = "plot_review_decision")
@Getter @Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class PlotReviewDecisionJpaEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "decision_id")
    private Long decisionId;

    @Column(name = "review_id", nullable = false, updatable = false, length = 36)
    private String reviewId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false, length = 20)
    private PlotReviewDecisionType decision;

    @Column(nullable = false, updatable = false, length = 1000)
    private String note;

    @Column(name = "operator_id", nullable = false, updatable = false, length = 255)
    private String operatorId;

    @Column(name = "idempotency_key", nullable = false, updatable = false, length = 255)
    private String idempotencyKey;

    @Column(name = "request_fingerprint", nullable = false, updatable = false, length = 64,
            columnDefinition = "char(64)")
    private String requestFingerprint;

    // UTC
    @Column(name = "decided_at", nullable = false, updatable = false)
    private LocalDateTime decidedAt;
}
