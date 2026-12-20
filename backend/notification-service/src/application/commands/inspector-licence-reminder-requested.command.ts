import type { NotificationRecipient } from './notification-recipient';
import type { CommandEnvelope } from './command-envelope';

export const LICENCE_REMINDER_STAGES = ['DAYS_7', 'DAYS_2'] as const;
export type LicenceReminderStage = (typeof LICENCE_REMINDER_STAGES)[number];

/**
 * `notification.inspector_licence_reminder_requested`
 * (notification-commands.yaml `inspectorLicenceReminderRequested`, D141),
 * published by user-service (design §13): an INSPECTOR's licence expires in 7
 * or 2 days. The INSPECTOR and the OPERATORs are told, so the inspector pool
 * does not shrink unnoticed.
 */
export interface InspectorLicenceReminderRequestedCommand extends CommandEnvelope {
  inspectorUserId: string;
  stage: LicenceReminderStage;
  expiresAt: string;
  recipients: NotificationRecipient[];
}
