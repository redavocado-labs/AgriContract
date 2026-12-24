package com.agricontract.user.infrastructure.persistence.entity;

import com.agricontract.user.domain.model.vo.RepresentativeRequestType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

@Entity
@Table(name = "organization_representative_request")
@Getter
@Setter
@NoArgsConstructor
public class RepresentativeRequestJpaEntity {

    @Id
    @Column(name = "request_id", nullable = false, length = 36, columnDefinition = "CHAR(36)")
    private String requestId;

    @Column(name = "review_id", nullable = false, length = 36, columnDefinition = "CHAR(36)")
    private String reviewId;

    @Column(name = "tax_code", nullable = false, length = 14)
    private String taxCode;

    @Column(name = "organization_id", length = 36, columnDefinition = "CHAR(36)")
    private String organizationId;

    @Column(name = "representative_name", nullable = false, length = 200)
    private String representativeName;

    @Column(nullable = false, length = 200)
    private String contact;

    @Enumerated(EnumType.STRING)
    @Column(name = "request_type", nullable = false, length = 30)
    private RepresentativeRequestType requestType;

    @Column(name = "member_name", length = 200)
    private String memberName;

    @Column(name = "member_user_id")
    private String memberUserId;

    @Column(name = "document_ids", nullable = false, columnDefinition = "JSON")
    private String documentIds;

    @Column(name = "received_at", nullable = false)
    private Instant receivedAt;
}
