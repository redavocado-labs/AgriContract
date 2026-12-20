import {
  FakeEmailPort,
  InMemoryNotificationLogRepository,
  InMemoryPreferences,
  RecordingPush,
} from '../../../test/support/fakes';
import { NotificationSender } from '../notification-sender';
import {
  NotifyContractActivatedUseCase,
  NotifyContractOfferReceivedUseCase,
  NotifyContractSignatureRecordedUseCase,
} from './notify-contract-progress.use-case';

const CONTRACT = '3f1b9c7e-5d2a-4c8b-9e1f-7a6b5c4d3e2f';
const MILESTONE = '8c3d4e5f-6a7b-4c8d-8e9f-1a2b3c4d5e6f';
const HASH = 'b'.repeat(64);
const SELLER = {
  userId: 'seller-1',
  email: 'seller@example.test',
  role: 'SELLER',
} as const;
const BUYER = {
  userId: 'buyer-1',
  email: 'buyer@example.test',
  role: 'BUYER',
} as const;

describe('D147 contract commands: Vietnamese mails (D146) and the bell', () => {
  let logs: InMemoryNotificationLogRepository;
  let email: FakeEmailPort;
  let sender: NotificationSender;

  beforeEach(() => {
    logs = new InMemoryNotificationLogRepository();
    email = new FakeEmailPort();
    sender = new NotificationSender(logs, email, {
      inApp: {
        notifications: logs.inApp,
        preferences: new InMemoryPreferences(),
        push: new RecordingPush(),
      },
    });
  });

  it('NEW_OFFER and TERMS_REVISED are two kinds, two texts', async () => {
    const base = {
      eventId: 'e-1',
      occurredAt: '2026-12-11T03:00:00Z',
      contractId: CONTRACT,
      recipients: [SELLER],
      changedBy: 'BUYER' as const,
      changedAt: '2026-12-11T03:00:00Z',
      signedContentHash: HASH,
    };
    const useCase = new NotifyContractOfferReceivedUseCase(sender);
    await useCase.execute({ ...base, reason: 'NEW_OFFER' });
    await useCase.execute({ ...base, eventId: 'e-2', reason: 'TERMS_REVISED' });

    expect(email.sent.map((m) => m.subject)).toEqual([
      `[AgriContract] Đề nghị hợp đồng mới ${CONTRACT}`,
      `[AgriContract] Điều khoản hợp đồng ${CONTRACT} đã thay đổi`,
    ]);
    expect(email.sent[0].body).toContain(
      'Bên mua đã gửi cho bạn đề nghị hợp đồng',
    );
    expect(email.sent[0].body).toContain('11/12/2026 10:00:00 (giờ Việt Nam)');
    expect(email.sent[1].body).toContain('không còn dùng');
    expect(email.sent[1].body).toContain(HASH);
    expect(logs.inApp.rows.map((r) => r.notificationType)).toEqual([
      'CONTRACT_OFFER_RECEIVED',
      'CONTRACT_TERMS_REVISED',
    ]);
  });

  it('the first signature asks the other party to sign the same fingerprint', async () => {
    await new NotifyContractSignatureRecordedUseCase(sender).execute({
      eventId: 'e-3',
      occurredAt: '2026-12-11T03:00:00Z',
      contractId: CONTRACT,
      recipients: [BUYER],
      signedBy: 'SELLER',
      signedAt: '2026-12-11T03:00:00Z',
      signedContentHash: HASH,
    });

    expect(email.sent[0]).toMatchObject({
      to: 'buyer@example.test',
      subject: `[AgriContract] Đối tác đã ký hợp đồng ${CONTRACT}`,
    });
    expect(email.sent[0].body).toContain('Bên bán đã ký hợp đồng');
    expect(email.sent[0].body).toContain(HASH);
  });

  it('the activation goes to both parties, with the first milestone on the bell', async () => {
    await new NotifyContractActivatedUseCase(sender).execute({
      eventId: 'e-4',
      occurredAt: '2026-12-11T03:00:00Z',
      contractId: CONTRACT,
      recipients: [BUYER, SELLER],
      activatedAt: '2026-12-11T03:00:00Z',
      firstMilestoneId: MILESTONE,
    });

    expect(email.sent.map((m) => m.to)).toEqual([
      'buyer@example.test',
      'seller@example.test',
    ]);
    expect(email.sent[0].body).toContain('tiền cọc của hai bên đã được khoá');
    expect(email.sent[0].body).toContain(MILESTONE);
    expect(logs.inApp.rows).toEqual([
      expect.objectContaining({
        recipientUserId: 'buyer-1',
        contractId: CONTRACT,
        milestoneId: MILESTONE,
        // This use case builds its own source: it must keep occurredAt.
        createdAt: new Date('2026-12-11T03:00:00Z'),
      }),
      expect.objectContaining({
        recipientUserId: 'seller-1',
        contractId: CONTRACT,
        milestoneId: MILESTONE,
      }),
    ]);
  });
});
