import type { CommandEnvelope } from './command-envelope';

/** What happened to an organisation's authority: the contract's `noticeType` enum. */
export const ORGANIZATION_NOTICE_TYPES = [
  'AUTHORITY_GRANTED',
  'AUTHORIZATION_EXPIRING_7_DAYS',
  'AUTHORIZATION_EXPIRING_2_DAYS',
  'AUTHORIZATION_EXPIRED',
  'CONTRACT_SIGNED_ON_BEHALF',
  'NO_SIGNER_LEFT',
  'MEMBER_REMOVED',
] as const;
export type OrganizationNoticeType = (typeof ORGANIZATION_NOTICE_TYPES)[number];

/** Who the notice is for: the contract's `recipientKind` enum. */
export const ORGANIZATION_RECIPIENT_KINDS = [
  'LEGAL_REPRESENTATIVE',
  'MEMBER',
  'ADMINISTRATOR',
] as const;
export type OrganizationRecipientKind =
  (typeof ORGANIZATION_RECIPIENT_KINDS)[number];

/** A member's permissions (user-service design §10.2). */
export const ORGANIZATION_PERMISSIONS = [
  'TRADE',
  'SIGN',
  'ADMINISTER',
] as const;
export type OrganizationPermission = (typeof ORGANIZATION_PERMISSIONS)[number];

/**
 * `notification.organization_authority_notice_requested`
 * (notification-commands.yaml `organizationAuthorityNoticeRequested`, D132),
 * published by user-service (design §10.4, §10.5): one notice to one person,
 * who may be a legal representative without an account. There is no user id
 * and no `payload.recipients`: the one address is `recipientContact`.
 *
 * Every field but the first five is optional in the contract and read as
 * null (or an empty list) when absent; the template leaves out what it was
 * not sent.
 */
export interface OrganizationAuthorityNoticeRequestedCommand extends CommandEnvelope {
  organizationId: string;
  organizationName: string;
  noticeType: OrganizationNoticeType;
  recipientKind: OrganizationRecipientKind;
  /** An email address, never a phone number (D149). */
  recipientContact: string;
  /** The member the notice is about. */
  memberName: string | null;
  permissions: OrganizationPermission[];
  /** When the authorization ends (or ended). */
  expiresAt: string | null;
  contractId: string | null;
  pendingSigningTasks: number | null;
  /** The single-use token of the "Không phải tôi ủy quyền / Thu hồi ngay" link. */
  revokeLinkToken: string | null;
}
