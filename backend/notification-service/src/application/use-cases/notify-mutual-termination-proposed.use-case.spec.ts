import {
  FakeEmailPort,
  InMemoryNotificationLogRepository,
} from '../../../test/support/fakes';
import {
  PROPOSAL_RECIPIENT,
  proposalCommand,
} from '../../../test/support/commands';
import type {
  MutualTerminationProposedRequestedCommand,
  NotificationRecipient,
} from '../commands';
import { NotificationStatus } from '../../domain/notification-log';
import { COMMAND_KINDS } from '../notification-command-kinds';
import { NotificationSender } from '../notification-sender';
import {
  NotifyMutualTerminationProposedUseCase,
  mutualTerminationProposedBody,
} from './notify-mutual-termination-proposed.use-case';

const KIND = COMMAND_KINDS.mutualTerminationProposed;

const CONTRACT_ID = proposalCommand().contractId;

const OPERATOR: NotificationRecipient = {
  userId: null,
  email: 'ops@proposal.test',
  role: 'OPERATOR',
};

function setup() {
  const logs = new InMemoryNotificationLogRepository();
  const email = new FakeEmailPort();
  const useCase = new NotifyMutualTerminationProposedUseCase(
    new NotificationSender(logs, email, {
      logger: { error: () => undefined },
    }),
  );
  return { logs, email, useCase };
}

const withRecipients = (
  recipients: NotificationRecipient[],
): MutualTerminationProposedRequestedCommand => ({
  ...proposalCommand(),
  recipients,
});

describe('NotifyMutualTerminationProposedUseCase', () => {
  it('emails the other party at the address of the command', async () => {
    const { email, useCase } = setup();

    await useCase.execute(proposalCommand());

    expect(email.sent.map((m) => m.to)).toEqual([PROPOSAL_RECIPIENT.email]);
    expect(email.sent[0].subject).toBe(
      `[AgriContract] Đề nghị chấm dứt hợp đồng ${CONTRACT_ID}`,
    );
    expect(email.sent[0].body).toBe(
      mutualTerminationProposedBody(proposalCommand(), PROPOSAL_RECIPIENT),
    );
  });

  it('records the row with its type, template version and the recipient id', async () => {
    const { logs, useCase } = setup();
    const command = proposalCommand();

    await useCase.execute(command);

    expect(
      logs.get({
        eventId: command.eventId,
        recipientEmail: PROPOSAL_RECIPIENT.email,
        notificationType: KIND.notificationType,
      }),
    ).toMatchObject({
      status: NotificationStatus.SENT,
      eventType: 'notification.mutual_termination_proposed_requested',
      notificationType: 'MUTUAL_TERMINATION_PROPOSED',
      templateVersion: 'mutual-termination-proposed/v3',
      recipientUserId: PROPOSAL_RECIPIENT.userId,
    });
  });

  it('a duplicate eventId sends once', async () => {
    const { email, useCase } = setup();

    await useCase.execute(proposalCommand());
    await useCase.execute(proposalCommand());

    expect(email.sent).toHaveLength(1);
  });

  it('a new proposal is a new command, and a new email', async () => {
    const { email, useCase } = setup();

    await useCase.execute(proposalCommand());
    await useCase.execute({
      ...proposalCommand(),
      eventId: '7f6e5d4c-3b2a-4190-8f7e-6d5c4b3a2f1e',
      proposalNumber: 2,
    });

    expect(email.sent).toHaveLength(2);
  });

  it('a failure rethrows and the redelivery sends only to who is not yet SENT', async () => {
    const { email, useCase } = setup();
    const command = withRecipients([PROPOSAL_RECIPIENT, OPERATOR]);
    email.failFor.add(OPERATOR.email);

    await expect(useCase.execute(command)).rejects.toThrow();
    expect(email.sent.map((m) => m.to)).toEqual([PROPOSAL_RECIPIENT.email]);

    email.failFor.clear();
    await useCase.execute(command);
    expect(email.sent.map((m) => m.to)).toEqual([
      PROPOSAL_RECIPIENT.email,
      OPERATOR.email,
    ]);
  });
});

describe('mutualTerminationProposedBody (mutual-termination-proposed/v3)', () => {
  it('tells the other party who proposed, what confirming means and until when', () => {
    expect(
      mutualTerminationProposedBody(proposalCommand(), PROPOSAL_RECIPIENT),
    ).toBe(
      [
        'Bên mua đề nghị chấm dứt hợp đồng trên AgriContract',
        `${CONTRACT_ID} theo thoả thuận.`,
        '',
        'Thời điểm đề nghị:',
        '01/12/2026 10:00:00 (giờ Việt Nam)',
        'Đây là lần đề nghị thứ 1 trong 3 lần bên mua được đề nghị với hợp đồng này.',
        '',
        'Nếu đề nghị được xác nhận, hợp đồng chấm dứt và không bên nào có lỗi:',
        '- tiền cọc còn lại của mỗi bên được trả lại cho bên đã nộp;',
        '- tiền đang phong tỏa của đợt chưa giao được hoàn lại cho bên mua;',
        '- các đợt đã tất toán giữ nguyên;',
        '- không áp dụng phạt và uy tín của hai bên không bị ảnh hưởng.',
        '',
        'Để đồng ý, hãy xác nhận đề nghị trên trang hợp đồng ở AgriContract',
        'trước:',
        '04/12/2026 10:00:00 (giờ Việt Nam)',
        'Nếu bạn không xác nhận trước thời điểm đó, đề nghị hết hiệu lực và hợp',
        'đồng tiếp tục như đã ký. Bạn không cần làm gì để từ chối.',
        '',
      ].join('\n'),
    );
  });

  it('names the seller and its proposal number when the seller proposed', () => {
    const body = mutualTerminationProposedBody(
      { ...proposalCommand(), proposedBy: 'SELLER', proposalNumber: 3 },
      { ...PROPOSAL_RECIPIENT, role: 'BUYER' },
    );

    expect(body).toContain('Bên bán đề nghị chấm dứt');
    expect(body).toContain(
      'Đây là lần đề nghị thứ 3 trong 3 lần bên bán được đề nghị với hợp đồng này.',
    );
    expect(body).toContain('Để đồng ý, hãy xác nhận đề nghị');
  });

  it.each<[string, NotificationRecipient]>([
    ['an OPERATOR', OPERATOR],
    ['the proposer itself', { ...PROPOSAL_RECIPIENT, role: 'BUYER' }],
  ])('gives %s the facts without the "you can" lines', (_case, recipient) => {
    const body = mutualTerminationProposedBody(proposalCommand(), recipient);

    expect(body).not.toContain('Để đồng ý');
    expect(body).not.toContain('Nếu bạn không xác nhận');
    expect(body).toContain(
      [
        'Bên kia có thể xác nhận đến:',
        '04/12/2026 10:00:00 (giờ Việt Nam)',
        'Nếu không được xác nhận trước thời điểm đó, đề nghị hết hiệu lực và',
        'hợp đồng tiếp tục như đã ký.',
        '',
      ].join('\n'),
    );
  });

  it('converts instants sent with an offset', () => {
    const body = mutualTerminationProposedBody(
      {
        ...proposalCommand(),
        proposedAt: '2026-12-01T10:00:00+07:00',
        expiresAt: '2026-12-04T10:00:00+07:00',
      },
      PROPOSAL_RECIPIENT,
    );

    expect(body).toContain('01/12/2026 10:00:00 (giờ Việt Nam)');
    expect(body).toContain('04/12/2026 10:00:00 (giờ Việt Nam)');
  });

  it('names no party at fault and no penalty', () => {
    const body = mutualTerminationProposedBody(
      proposalCommand(),
      PROPOSAL_RECIPIENT,
    );

    expect(body).not.toMatch(/vi phạm|mất tiền cọc|bên có lỗi/i);
  });

  it('keeps every line within 76 characters', () => {
    for (const recipient of [PROPOSAL_RECIPIENT, OPERATOR]) {
      const body = mutualTerminationProposedBody(
        { ...proposalCommand(), proposedBy: 'SELLER' },
        recipient,
      );
      for (const line of body.split('\n')) {
        expect(line.length).toBeLessThanOrEqual(76);
      }
    }
  });
});
