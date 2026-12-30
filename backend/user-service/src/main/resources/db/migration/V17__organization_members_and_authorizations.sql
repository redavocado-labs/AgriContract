-- #837, user-service design §10.2-§10.4, §10.6 (D132): invitations, authorization letters with their reminders, and the
-- reputation lock per organization. Additive only.

-- ADMINISTER's own end. authorization_expires_at stays the end of SIGN: two letters may grant them with different
-- dates. NULL while ADMINISTER is held: given by the legal representative's invitation, which has no end.
ALTER TABLE organization_membership
    ADD COLUMN administer_expires_at DATETIME(6) NULL AFTER authorization_expires_at;
UPDATE organization_membership SET administer_expires_at = authorization_expires_at
 WHERE can_administer = TRUE AND legal_representative = FALSE;

-- Projection of reputation.locked / unlocked carrying organizationId; written only by the lock event consumer.
ALTER TABLE organization
    ADD COLUMN locked_until DATETIME(6) NULL,
    ADD COLUMN last_lock_revision BIGINT NOT NULL DEFAULT 0;

-- status PENDING past expires_at reads as EXPIRED; no job rewrites it. email is stored lower-case.
CREATE TABLE organization_invitation
(
    invitation_id      CHAR(36)     NOT NULL,
    organization_id    CHAR(36)     NOT NULL,
    email              VARCHAR(255) NOT NULL,
    can_trade          BOOLEAN      NOT NULL,
    can_administer     BOOLEAN      NOT NULL,
    status             VARCHAR(20)  NOT NULL,
    invited_by_user_id VARCHAR(255) NOT NULL,
    created_at         DATETIME(6)  NOT NULL,
    expires_at         DATETIME(6)  NOT NULL,
    decided_at         DATETIME(6)  NULL,

    PRIMARY KEY (invitation_id),
    INDEX idx_organization_invitation_organization (organization_id, created_at),
    INDEX idx_organization_invitation_email (email, created_at),
    CONSTRAINT chk_organization_invitation_status
        CHECK (status IN ('PENDING', 'ACCEPTED', 'DECLINED', 'CANCELLED'))
);

-- An authorization letter for one member. can_* is what the letter still grants: revoking one of two permissions
-- clears it here (the audit trail keeps the original). review_id and document_id are NULL for a letter approved with
-- an organization application, whose review and documents hang on the application.
CREATE TABLE organization_authorization
(
    authorization_id     CHAR(36)     NOT NULL,
    organization_id      CHAR(36)     NOT NULL,
    member_user_id       VARCHAR(255) NOT NULL,
    review_id            CHAR(36)     NULL,
    document_id          CHAR(36)     NULL,
    letter_number        VARCHAR(100) NULL,
    can_sign             BOOLEAN      NOT NULL,
    can_administer       BOOLEAN      NOT NULL,
    status               VARCHAR(20)  NOT NULL,
    expires_at           DATETIME(6)  NOT NULL,
    submitted_by_user_id VARCHAR(255) NOT NULL,
    submitted_at         DATETIME(6)  NOT NULL,
    revoked_at           DATETIME(6)  NULL,
    revoked_by           VARCHAR(40)  NULL,

    PRIMARY KEY (authorization_id),
    UNIQUE KEY uk_organization_authorization_review (review_id),
    INDEX idx_organization_authorization_organization (organization_id, submitted_at),
    INDEX idx_organization_authorization_member (member_user_id, status),
    INDEX idx_organization_authorization_end (status, expires_at),
    INDEX idx_organization_authorization_document (document_id),
    CONSTRAINT chk_organization_authorization_status
        CHECK (status IN ('IN_REVIEW', 'ACTIVE', 'EXPIRED', 'REVOKED', 'REJECTED'))
);

-- The letters approved with an application before this table existed.
INSERT INTO organization_authorization (authorization_id, organization_id, member_user_id, can_sign, can_administer,
                                        status, expires_at, submitted_by_user_id, submitted_at)
SELECT UUID(), organization_id, user_id, can_sign, can_administer, 'ACTIVE', authorization_expires_at, user_id, joined_at
  FROM organization_membership
 WHERE legal_representative = FALSE AND authorization_expires_at IS NOT NULL AND (can_sign OR can_administer);

-- One reminder per letter and stage (7 and 2 days before the end, design §10.4).
CREATE TABLE organization_authorization_reminder
(
    authorization_id CHAR(36)    NOT NULL,
    stage            VARCHAR(10) NOT NULL,
    sent_at          DATETIME(6) NOT NULL,

    PRIMARY KEY (authorization_id, stage)
);
