import type { OrganizationPermission } from './organization-authority-notice-requested.command';
import type { CommandEnvelope } from './command-envelope';

/** What an invitation grants: never SIGN (user-service design §10.6). */
export const INVITATION_PERMISSIONS = [
  'TRADE',
  'ADMINISTER',
] as const satisfies readonly OrganizationPermission[];
export type InvitationPermission = (typeof INVITATION_PERMISSIONS)[number];

/**
 * `notification.organization_invitation_requested`
 * (notification-commands.yaml `organizationInvitationRequested`, D132),
 * published by user-service (design §10.6): an organisation invites a person,
 * by their email, to join it. The person may have no account yet; they accept
 * after signing in with that address, before `expiresAt` (7 days).
 */
export interface OrganizationInvitationRequestedCommand extends CommandEnvelope {
  invitationId: string;
  organizationName: string;
  recipientEmail: string;
  permissions: InvitationPermission[];
  expiresAt: string;
}
