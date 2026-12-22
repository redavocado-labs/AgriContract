package com.agricontract.user.infrastructure.persistence.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

@Entity
@Table(name = "organization_representative_change")
@Getter
@Setter
@NoArgsConstructor
public class RepresentativeChangeJpaEntity {

    @Id
    @Column(name = "change_id", nullable = false, length = 36, columnDefinition = "CHAR(36)")
    private String changeId;

    @Column(name = "review_id", nullable = false, length = 36, columnDefinition = "CHAR(36)")
    private String reviewId;

    @Column(name = "organization_id", nullable = false, length = 36, columnDefinition = "CHAR(36)")
    private String organizationId;

    @Column(name = "submitted_by_user_id", nullable = false)
    private String submittedByUserId;

    @Column(name = "new_representative_name", nullable = false, length = 200)
    private String newRepresentativeName;

    @Column(name = "new_representative_user_id")
    private String newRepresentativeUserId;

    @Column(name = "new_representative_contact", length = 200)
    private String newRepresentativeContact;

    @Column(name = "document_ids", nullable = false, columnDefinition = "JSON")
    private String documentIds;

    @Column(name = "submitted_at", nullable = false)
    private Instant submittedAt;
}
