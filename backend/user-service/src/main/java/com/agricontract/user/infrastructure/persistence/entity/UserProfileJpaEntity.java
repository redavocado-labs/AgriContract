package com.agricontract.user.infrastructure.persistence.entity;

import com.agricontract.user.domain.model.vo.BusinessType;
import com.agricontract.user.domain.model.vo.Role;
import com.agricontract.user.domain.model.vo.VerificationStatus;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;

@Entity
@Table(name = "user_profiles")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class UserProfileJpaEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false, unique = true, length = 255)
    private String userId;

    @Column(name = "organization_name", nullable = false, length = 255)
    private String organizationName;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Role role;

    @Column(nullable = false, length = 255)
    private String email;

    @Column(length = 50)
    private String phone;

    @Column(columnDefinition = "TEXT")
    private String address;

    @Enumerated(EnumType.STRING)
    @Column(name = "verification_status", nullable = false, length = 20)
    private VerificationStatus verificationStatus;

    @Column(name = "authorization_expires_at")
    private Instant authorizationExpiresAt;

    @Column(name = "verified_by_actor_id", length = 255)
    private String verifiedByActorId;

    @Column(name = "verified_at")
    private Instant verifiedAt;

    @Column(name = "rejection_reason", columnDefinition = "TEXT")
    private String rejectionReason;

    // Never in Hibernate's UPDATE: a KYC save of a stale entity would otherwise clear a lock written since it was loaded.
    @Column(name = "locked_until", updatable = false)
    private Instant lockedUntil;

    // Unique: one proven owner per address (V11). NULL until the user confirms a code.
    @Column(name = "verified_email", length = 255)
    private String verifiedEmail;

    @Column(name = "email_verified_at")
    private Instant emailVerifiedAt;

    // Staff accounts only (V13, design §13): set while an ADMIN has the account locked.
    @Column(name = "staff_locked_at")
    private Instant staffLockedAt;

    // INSPECTOR only (V14, design §13): when an OPERATOR last entered the licence; NULL = not entered, not assignable.
    @Column(name = "inspector_licence_recorded_at")
    private Instant inspectorLicenceRecordedAt;

    // #911
    @Column(name = "full_name", length = 120)
    private String fullName;

    @Column(name = "tax_code", length = 14)
    private String taxCode;

    @Enumerated(EnumType.STRING)
    @Column(name = "business_type", length = 16)
    private BusinessType businessType;

    @Column(length = 100)
    private String province;

    @Column(length = 1000)
    private String about;

    @Column(name = "kyc_submitted_at", nullable = false)
    private Instant kycSubmittedAt;
    // Unique: one account per phone (V22, D141). NULL until the user confirms an SMS code.
    @Column(name = "verified_phone", length = 15)
    private String verifiedPhone;

    @Column(name = "phone_verified_at")
    private Instant phoneVerifiedAt;

    @Version
    @Column(nullable = false)
    private Long version;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    // A registration enters the KYC queue when it is stored.
    @PrePersist
    void enterKycQueue() {
        if (kycSubmittedAt == null) {
            kycSubmittedAt = Instant.now().truncatedTo(ChronoUnit.MICROS);
        }
    }
}
