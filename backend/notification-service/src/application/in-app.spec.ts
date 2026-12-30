import {
  FakeEmailPort,
  InMemoryNotificationLogRepository,
  InMemoryPreferences,
  RecordingPush,
} from '../../test/support/fakes';
import { NotificationStatus } from '../domain/notification-log';
import { InMemoryInAppPushBroker } from '../infrastructure/push/in-app-push';
import { IN_APP_TYPES, emailGroupOf } from './in-app';
import { MyNotificationsUseCases } from './my-notifications.use-cases';
import { COMMAND_KINDS } from './notification-command-kinds';
import { NotificationSender } from './notification-sender';

const BUYER = '11111111-1111-4111-8111-111111111111';
const SELLER = '22222222-2222-4222-8222-222222222222';
const CONTRACT = '33333333-3333-4333-8333-333333333333';
const EVENT = '44444444-4444-4444-8444-444444444444';
const SOURCE = { eventId: EVENT, contractId: CONTRACT, milestoneId: null };

describe('in-app notifications and email preferences (design §11, D147)', () => {
  let logs: InMemoryNotificationLogRepository;
  let email: FakeEmailPort;
  let preferences: InMemoryPreferences;
  let push: RecordingPush;
  let sender: NotificationSender;

  beforeEach(() => {
    logs = new InMemoryNotificationLogRepository();
    email = new FakeEmailPort();
    preferences = new InMemoryPreferences();
    push = new RecordingPush();
    sender = new NotificationSender(logs, email, {
      inApp: { notifications: logs.inApp, preferences, push },
    });
  });

  const send = (
    kind: (typeof COMMAND_KINDS)[keyof typeof COMMAND_KINDS],
    userId: string | null = SELLER,
  ) => sender.send(SOURCE, kind, 'seller@example.test', 'S', 'B', userId);

  describe('allow list (§11.2)', () => {
    it('writes one row for an allowed type with the command ids, and pushes it to its recipient only', async () => {
      await send(COMMAND_KINDS.contractSignatureRecorded);

      expect(logs.inApp.rows).toEqual([
        expect.objectContaining({
          recipientUserId: SELLER,
          notificationType: 'CONTRACT_SIGNATURE_RECORDED',
          eventId: EVENT,
          contractId: CONTRACT,
          milestoneId: null,
          readAt: null,
        }),
      ]);
      expect(push.pushed).toEqual([
        {
          userId: SELLER,
          message: {
            kind: 'NOTIFICATION',
            notificationId: logs.inApp.rows[0].notificationId,
            type: 'CONTRACT_SIGNATURE_RECORDED',
            contractId: CONTRACT,
            milestoneId: null,
            createdAt: logs.inApp.rows[0].createdAt.toISOString(),
            unreadCount: 1,
          },
        },
      ]);
      expect(email.sent).toHaveLength(1);
    });

    it.each([
      ['an email-only type', COMMAND_KINDS.userLockChanged, SELLER],
      ['an operator alert', COMMAND_KINDS.escrowLegStuck, SELLER],
      ['a recipient without an account', COMMAND_KINDS.contractAnchor, null],
    ])(
      'writes no row for %s, and still sends the email',
      async (_c, kind, userId) => {
        await send(kind, userId);

        expect(logs.inApp.rows).toEqual([]);
        expect(push.pushed).toEqual([]);
        expect(email.sent).toHaveLength(1);
      },
    );

    it('shows a listing suspension on the bell, and its email cannot be switched off (D161)', async () => {
      await send(COMMAND_KINDS.listingModeration);

      expect(logs.inApp.rows).toHaveLength(1);
      expect(logs.inApp.rows[0].notificationType).toBe('LISTING_MODERATION');
      expect(emailGroupOf('LISTING_MODERATION')).toBeNull();
    });

    it('never shows an OTP on the bell', () => {
      expect([...IN_APP_TYPES].some((t) => t.includes('OTP'))).toBe(false);
    });
  });

  it("dates the row and its push at the command's occurredAt, not the consume time (§11.3)", async () => {
    // Consumed long after the fact, as after an outage.
    const occurredAt = '2026-12-01T03:05:00.250Z';
    await sender.send(
      { ...SOURCE, occurredAt },
      COMMAND_KINDS.contractSignatureRecorded,
      'seller@example.test',
      'S',
      'B',
      SELLER,
    );

    expect(logs.inApp.rows[0].createdAt.toISOString()).toBe(occurredAt);
    expect(push.pushed[0].message).toMatchObject({ createdAt: occurredAt });
  });

  it('dates the row at the consume time when the source has no occurredAt (Phase 1 flat events)', async () => {
    const before = Date.now();
    await send(COMMAND_KINDS.contractSignatureRecorded);

    expect(logs.inApp.rows[0].createdAt.getTime()).toBeGreaterThanOrEqual(
      before,
    );
  });

  it('dedups on replay: the same command again writes no second row and pushes nothing', async () => {
    await send(COMMAND_KINDS.contractActivated);
    await send(COMMAND_KINDS.contractActivated);

    expect(logs.inApp.rows).toHaveLength(1);
    expect(push.pushed).toHaveLength(1);
    expect(email.sent).toHaveLength(1);
  });

  it('writes the row even when the email fails, and the retry does not write or push again', async () => {
    email.failFor.add('seller@example.test');
    await expect(send(COMMAND_KINDS.contractOfferReceived)).rejects.toThrow();
    expect(logs.inApp.rows).toHaveLength(1);

    email.failFor.clear();
    await send(COMMAND_KINDS.contractOfferReceived);
    expect(logs.inApp.rows).toHaveLength(1);
    expect(push.pushed).toHaveLength(1);
    expect(email.sent).toHaveLength(1);
  });

  describe('email preferences (§11.4)', () => {
    const off = {
      contract: false,
      delivery: false,
      dispute: false,
      money: false,
    };

    it('skips an email of a switched-off group: SKIPPED_BY_PREFERENCE, bell still written, never sent later', async () => {
      await preferences.save(SELLER, { ...off, delivery: true });
      await send(COMMAND_KINDS.contractSignatureRecorded);

      expect(email.sent).toEqual([]);
      expect(
        logs.get({
          eventId: EVENT,
          recipientEmail: 'seller@example.test',
          notificationType: 'CONTRACT_SIGNATURE_RECORDED',
        })?.status,
      ).toBe(NotificationStatus.SKIPPED_BY_PREFERENCE);
      expect(logs.inApp.rows).toHaveLength(1);
      expect(push.pushed).toHaveLength(1);

      // Switched back on, then the command is redelivered: the decision stands.
      await preferences.save(SELLER, { ...off, contract: true });
      await send(COMMAND_KINDS.contractSignatureRecorded);
      expect(email.sent).toEqual([]);
      expect(logs.inApp.rows).toHaveLength(1);
    });

    it.each([
      ['a legal / evidence mail', COMMAND_KINDS.contractAnchor],
      ['a mail with a deadline', COMMAND_KINDS.mutualTerminationProposed],
      ['a mail outside the four groups', COMMAND_KINDS.userKycResult],
    ])('always sends %s, whatever the preferences', async (_c, kind) => {
      await preferences.save(SELLER, off);
      await send(kind);

      expect(email.sent).toHaveLength(1);
    });

    it('sends everything to a user who never saved preferences', async () => {
      await send(COMMAND_KINDS.contractActivated);
      expect(email.sent).toHaveLength(1);
    });

    it('maps the switchable types to the four groups of §11.4', () => {
      expect(emailGroupOf('CONTRACT_ACTIVATED')).toBe('contract');
      expect(emailGroupOf('MILESTONE_WEIGHED')).toBe('delivery');
      expect(emailGroupOf('LEVEL1_5_INSPECTOR_ASSIGNED')).toBe('dispute');
      expect(emailGroupOf('MILESTONE_FUNDING_FAILED')).toBe('money');
      for (const always of [
        'CONTRACT_ANCHOR',
        'CONTRACT_FINAL_PDF',
        'MILESTONE_ANCHOR',
        'OFFER_WITHDRAWN',
        'BREACH_NOTICE',
        'REMEDY_FINALIZED',
        'CONTRACT_MUTUAL_TERMINATION',
        'CONTRACT_MUTUAL_REPLACEMENT',
        'CONTRACT_TERMINATED_FOR_FORCE_MAJEURE',
        'CONTRACT_TERMINATED_FOR_ACTIVATION_FAILURE',
        'CONTRACT_TERMINATED_FOR_BREACH',
        'MUTUAL_TERMINATION_PROPOSED',
        'MUTUAL_REPLACEMENT_PROPOSED',
        'MILESTONE_FUNDING_CURE_DEADLINE',
        'MILESTONE_LEVEL2_OPTOUT_REQUESTED',
        'MILESTONE_BUYER_RECEIVE_REMINDER',
        'CONTRACT_ACTIVATION_FAILED',
        'ACTIVATION_CANCEL_REQUESTED',
      ]) {
        expect(emailGroupOf(always)).toBeNull();
      }
    });
  });

  describe('MyNotificationsUseCases (§11.4)', () => {
    let useCases: MyNotificationsUseCases;

    beforeEach(async () => {
      useCases = new MyNotificationsUseCases(logs.inApp, preferences, push);
      await send(COMMAND_KINDS.contractSignatureRecorded, SELLER);
      await sender.send(
        { eventId: EVENT, contractId: CONTRACT },
        COMMAND_KINDS.contractActivated,
        'buyer@example.test',
        'S',
        'B',
        BUYER,
      );
      push.pushed.length = 0;
    });

    it("lists only the caller's rows, with the unread count", async () => {
      const page = await useCases.list(SELLER, {});

      expect(page).toMatchObject({
        unreadCount: 1,
        page: 0,
        size: 20,
        totalElements: 1,
        totalPages: 1,
      });
      expect(page.content).toEqual([
        expect.objectContaining({
          type: 'CONTRACT_SIGNATURE_RECORDED',
          contractId: CONTRACT,
          readAt: null,
        }),
      ]);
    });

    it("marks only the caller's rows: another user's id is ignored; then pushes the new count to the caller", async () => {
      const buyerRow = logs.inApp.rows.find(
        (r) => r.recipientUserId === BUYER,
      )!;
      await useCases.markRead(SELLER, {
        notificationIds: [buyerRow.notificationId],
      });
      expect(buyerRow.readAt).toBeNull();
      expect(push.pushed).toEqual([
        { userId: SELLER, message: { kind: 'UNREAD_COUNT', unreadCount: 1 } },
      ]);

      await useCases.markRead(SELLER, {});
      expect((await useCases.list(SELLER, { unread: 'true' })).content).toEqual(
        [],
      );
      expect(await logs.inApp.unreadCount(BUYER)).toBe(1);
    });

    it.each([[{ page: '-1' }], [{ size: '101' }], [{ unread: 'yes' }]])(
      'refuses the query %j (400)',
      async (query) => {
        await expect(useCases.list(SELLER, query)).rejects.toMatchObject({
          name: 'InvalidRequestError',
        });
      },
    );

    it.each([
      [[]],
      [{ notificationIds: ['not-a-uuid'] }],
      [{ notificationIds: Array(101).fill(EVENT) }],
      [{ other: true }],
    ])('refuses the mark-read body %j (400)', async (body) => {
      await expect(useCases.markRead(SELLER, body)).rejects.toMatchObject({
        name: 'InvalidRequestError',
      });
    });

    it('reads and saves email preferences; all on by default', async () => {
      expect(await useCases.getPreferences(SELLER)).toEqual({
        email: { contract: true, delivery: true, dispute: true, money: true },
      });
      const email = {
        contract: false,
        delivery: true,
        dispute: true,
        money: false,
      };
      await expect(
        useCases.updatePreferences(SELLER, EVENT, { email }),
      ).resolves.toEqual({ email });
      expect(await useCases.getPreferences(SELLER)).toEqual({ email });
      expect(await useCases.getPreferences(BUYER)).toMatchObject({
        email: { contract: true },
      });
    });

    it.each([
      [
        'no Idempotency-Key',
        undefined,
        {
          email: { contract: true, delivery: true, dispute: true, money: true },
        },
      ],
      [
        'a missing group',
        EVENT,
        { email: { contract: true, delivery: true, dispute: true } },
      ],
      [
        'a non-boolean',
        EVENT,
        {
          email: { contract: 'no', delivery: true, dispute: true, money: true },
        },
      ],
      [
        'an extra property',
        EVENT,
        {
          email: { contract: true, delivery: true, dispute: true, money: true },
          inApp: false,
        },
      ],
    ])('refuses preferences with %s (400)', async (_c, key, body) => {
      await expect(
        useCases.updatePreferences(SELLER, key, body),
      ).rejects.toMatchObject({ name: 'InvalidRequestError' });
    });
  });

  describe('InMemoryInAppPushBroker (§11.5)', () => {
    it("pushes only to the recipient's open sockets, and stops after unsubscribe", () => {
      const broker = new InMemoryInAppPushBroker();
      const seller1: string[] = [];
      const seller2: string[] = [];
      const buyer: string[] = [];
      const off = broker.subscribe(SELLER, (d) => seller1.push(d));
      broker.subscribe(SELLER, (d) => seller2.push(d));
      broker.subscribe(BUYER, (d) => buyer.push(d));

      broker.push(SELLER, { kind: 'UNREAD_COUNT', unreadCount: 3 });
      off();
      broker.push(SELLER, { kind: 'UNREAD_COUNT', unreadCount: 2 });

      expect(seller1).toEqual(['{"kind":"UNREAD_COUNT","unreadCount":3}']);
      expect(seller2).toHaveLength(2);
      expect(buyer).toEqual([]);
    });
  });
});
