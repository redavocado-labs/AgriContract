package com.agricontract.user.infrastructure.persistence.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.time.Instant;

@Entity
@Table(name = "kyc_resubmission")
@Getter
@NoArgsConstructor
@AllArgsConstructor
public class KycResubmissionJpaEntity {

    @EmbeddedId
    private Key id;

    @Column(name = "resubmitted_at", nullable = false)
    private Instant resubmittedAt;

    @Embeddable
    @Getter
    @NoArgsConstructor
    @AllArgsConstructor
    @EqualsAndHashCode
    public static class Key implements Serializable {
        @Column(name = "user_id", nullable = false, length = 255)
        private String userId;

        @Column(name = "idempotency_key", nullable = false, length = 255)
        private String idempotencyKey;
    }
}
