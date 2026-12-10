import type { EmailPreferences, InAppNotification, InAppPush } from '../in-app';

export const IN_APP_NOTIFICATIONS = Symbol('IN_APP_NOTIFICATIONS');
export const NOTIFICATION_PREFERENCES = Symbol('NOTIFICATION_PREFERENCES');
export const IN_APP_PUSH = Symbol('IN_APP_PUSH');

export interface StoredInAppNotification extends InAppNotification {
  readAt: Date | null;
}

/** `in_app_notification`, always for one recipient: nobody reads another user's rows. */
export interface InAppNotificationRepository {
  /** Newest first. */
  page(
    userId: string,
    unreadOnly: boolean,
    page: number,
    size: number,
  ): Promise<{ content: StoredInAppNotification[]; totalElements: number }>;
  unreadCount(userId: string): Promise<number>;
  /** `ids` null: all. Ids of other users and rows already read are left alone. */
  markRead(userId: string, ids: string[] | null): Promise<void>;
}

/** `notification_preference`. */
export interface NotificationPreferenceRepository {
  /** Null when the user never saved any: every group on. */
  find(userId: string): Promise<EmailPreferences | null>;
  save(userId: string, preferences: EmailPreferences): Promise<void>;
}

/**
 * Pushes to every open socket of a user, after commit (§11.5). Best effort:
 * no socket, no push, no error.
 */
export interface InAppPushPort {
  push(userId: string, message: InAppPush): void;
}
