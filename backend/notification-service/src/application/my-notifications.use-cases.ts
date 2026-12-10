import {
  DEFAULT_EMAIL_PREFERENCES,
  EMAIL_GROUPS,
  type EmailPreferences,
} from './in-app';
import type {
  InAppNotificationRepository,
  InAppPushPort,
  NotificationPreferenceRepository,
} from './ports/in-app.port';

/** 400 VALIDATION_ERROR; `problems` name fields, never quote values. */
export class InvalidRequestError extends Error {
  constructor(readonly problems: string[]) {
    super(`Invalid request: ${problems.join('; ')}`);
    this.name = 'InvalidRequestError';
  }
}

/** NotificationPage of supplementary-services-api.yaml. */
export interface NotificationPage {
  unreadCount: number;
  content: Array<{
    notificationId: string;
    type: string;
    contractId: string | null;
    milestoneId: string | null;
    createdAt: string;
    readAt: string | null;
  }>;
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
}

export interface NotificationPreferencesView {
  email: EmailPreferences;
}

const UUID = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;
const MAX_MARK_IDS = 100;

/**
 * The caller's own notifications and email preferences (design §11.4):
 * listMyNotifications, markMyNotificationsRead, get/updateMyNotificationPreferences.
 * `userId` is the gateway identity; nothing here reads another user's rows.
 */
export class MyNotificationsUseCases {
  constructor(
    private readonly notifications: InAppNotificationRepository,
    private readonly preferences: NotificationPreferenceRepository,
    private readonly push: InAppPushPort,
  ) {}

  async list(
    userId: string,
    query: Record<string, unknown>,
  ): Promise<NotificationPage> {
    const problems: string[] = [];
    const unread = booleanParam(query.unread, 'unread', problems);
    const page = intParam(query.page, 'page', 0, 0, 10_000, problems);
    const size = intParam(query.size, 'size', 20, 1, 100, problems);
    if (problems.length > 0) throw new InvalidRequestError(problems);

    const [found, unreadCount] = await Promise.all([
      this.notifications.page(userId, unread, page, size),
      this.notifications.unreadCount(userId),
    ]);
    return {
      unreadCount,
      content: found.content.map((n) => ({
        notificationId: n.notificationId,
        type: n.notificationType,
        contractId: n.contractId,
        milestoneId: n.milestoneId,
        createdAt: n.createdAt.toISOString(),
        readAt: n.readAt?.toISOString() ?? null,
      })),
      page,
      size,
      totalElements: found.totalElements,
      totalPages: Math.ceil(found.totalElements / size),
    };
  }

  /** Ids of other users are ignored; then every open tab gets the new count. */
  async markRead(userId: string, body: unknown): Promise<void> {
    const ids = parseMarkRead(body);
    await this.notifications.markRead(userId, ids);
    const unreadCount = await this.notifications.unreadCount(userId);
    this.push.push(userId, { kind: 'UNREAD_COUNT', unreadCount });
  }

  async getPreferences(userId: string): Promise<NotificationPreferencesView> {
    return {
      email: (await this.preferences.find(userId)) ?? DEFAULT_EMAIL_PREFERENCES,
    };
  }

  /** A PUT: sending it again with the same body changes nothing more. */
  async updatePreferences(
    userId: string,
    idempotencyKey: unknown,
    body: unknown,
  ): Promise<NotificationPreferencesView> {
    const problems: string[] = [];
    if (typeof idempotencyKey !== 'string' || !UUID.test(idempotencyKey)) {
      problems.push('header Idempotency-Key must be a UUID');
    }
    const email = parsePreferences(body, problems);
    if (problems.length > 0) throw new InvalidRequestError(problems);
    await this.preferences.save(userId, email);
    return { email };
  }
}

function booleanParam(
  value: unknown,
  name: string,
  problems: string[],
): boolean {
  if (value === undefined) return false;
  if (value === 'true' || value === 'false') return value === 'true';
  problems.push(`query ${name} must be true or false`);
  return false;
}

function intParam(
  value: unknown,
  name: string,
  fallback: number,
  min: number,
  max: number,
  problems: string[],
): number {
  if (value === undefined) return fallback;
  const n =
    typeof value === 'string' && /^\d+$/.test(value) ? Number(value) : NaN;
  if (!(n >= min && n <= max)) {
    problems.push(`query ${name} must be an integer from ${min} to ${max}`);
    return fallback;
  }
  return n;
}

const isObject = (v: unknown): v is Record<string, unknown> =>
  typeof v === 'object' && v !== null && !Array.isArray(v);

/** `{notificationIds?: uuid[] (max 100)}`; absent = all. */
function parseMarkRead(body: unknown): string[] | null {
  if (!isObject(body))
    throw new InvalidRequestError(['body must be a JSON object']);
  const unknown = Object.keys(body).filter((k) => k !== 'notificationIds');
  if (unknown.length > 0) {
    throw new InvalidRequestError([`unknown property "${unknown[0]}"`]);
  }
  const ids = body.notificationIds;
  if (ids === undefined) return null;
  if (
    !Array.isArray(ids) ||
    ids.length > MAX_MARK_IDS ||
    !ids.every((id) => typeof id === 'string' && UUID.test(id))
  ) {
    throw new InvalidRequestError([
      `notificationIds must be an array of at most ${MAX_MARK_IDS} UUIDs`,
    ]);
  }
  return ids.map((id: string) => id.toLowerCase());
}

/** NotificationPreferences: `{email: {contract, delivery, dispute, money}}`, all booleans, nothing else. */
function parsePreferences(body: unknown, problems: string[]): EmailPreferences {
  const fail = (): EmailPreferences => {
    problems.push(
      'body must be {"email": {"contract", "delivery", "dispute", "money"}} with booleans only',
    );
    return DEFAULT_EMAIL_PREFERENCES;
  };
  if (!isObject(body) || Object.keys(body).some((k) => k !== 'email')) {
    return fail();
  }
  const email = body.email;
  if (
    !isObject(email) ||
    Object.keys(email).length !== EMAIL_GROUPS.length ||
    !EMAIL_GROUPS.every((g) => typeof email[g] === 'boolean')
  ) {
    return fail();
  }
  return {
    contract: email.contract as boolean,
    delivery: email.delivery as boolean,
    dispute: email.dispute as boolean,
    money: email.money as boolean,
  };
}
