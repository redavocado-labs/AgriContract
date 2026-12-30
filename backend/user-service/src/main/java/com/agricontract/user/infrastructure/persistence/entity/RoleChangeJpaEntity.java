package com.agricontract.user.infrastructure.persistence.entity;

import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;

// Read-only: see RoleChange.
@Entity
@Table(name = "role_change_audit")
@Getter
@NoArgsConstructor
public class RoleChangeJpaEntity {

    @Id
    private Long id;

    @Column(name = "actor_id", nullable = false)
    private String actorId;

    @Column(name = "target_user_id", nullable = false)
    private String targetUserId;

    @Column(name = "old_role", nullable = false, length = 32)
    private String oldRole;

    @Column(name = "new_role", nullable = false, length = 32)
    private String newRole;

    @Column(nullable = false, length = 32)
    private String outcome;

    @Column(name = "changed_at", nullable = false)
    private Instant changedAt;
}
