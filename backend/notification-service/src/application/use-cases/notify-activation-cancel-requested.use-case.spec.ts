import {
  FakeEmailPort,
  InMemoryNotificationLogRepository,
} from '../../../test/support/fakes';
import {
  CANCEL_RECIPIENT,
  cancelCommand,
} from '../../../test/support/commands';
import { NotificationStatus } from '../../domain/notification-log';
import { COMMAND_KINDS } from '../notification-command-kinds';
import { NotificationSender } from '../notification-sender';
import {
  NotifyActivationCancelRequestedUseCase,
  activationCancelBody,
} from './notify-activation-cancel-requested.use-case';

const KIND = COMMAND_KINDS.activationCancelRequested;

function setup() {
  const logs = new InMemoryNotificationLogRepository();
  const email = new FakeEmailPort();
  const useCase = new NotifyActivationCancelRequestedUseCase(
    new NotificationSender(logs, email, {
      logger: { error: () => undefined },
    }),
  );
  return { logs, email, useCase };
}

const keyOf = (eventId: string, recipientEmail: string) => ({
  eventId,
  recipientEmail,
  notificationType: KIND.notificationType,
});

describe('NotifyActivationCancelRequestedUseCase', () => {
  it('emails the other party, with the contract in the subject', async () => {
    const { email, useCase } = setup();
    const command = cancelCommand();

    await useCase.execute(command);

    expect(email.sent.map((m) => m.to)).toEqual(['seller@cancel.test']);
    expect(email.sent[0].subject).toBe(
      `[AgriContract] Yêu cầu huỷ hợp đồng ${command.contractId}`,
    );
  });

  it('records the row with its type, template version and platform id', async () => {
    const { logs, useCase } = setup();
    const command = cancelCommand();

    await useCase.execute(command);

    expect(
      logs.get(keyOf(command.eventId, CANCEL_RECIPIENT.email)),
    ).toMatchObject({
      status: NotificationStatus.SENT,
      eventType: 'notification.activation_cancel_requested',
      notificationType: 'ACTIVATION_CANCEL_REQUESTED',
      templateVersion: 'activation-cancel-requested/v2',
      recipientUserId: CANCEL_RECIPIENT.userId,
    });
  });

  it('a redelivery of the same command sends nothing twice', async () => {
    const { email, useCase } = setup();

    await useCase.execute(cancelCommand());
    await useCase.execute(cancelCommand());

    expect(email.sent).toHaveLength(1);
  });

  it('a failure rethrows and the redelivery sends it', async () => {
    const { email, useCase } = setup();
    email.failFor.add(CANCEL_RECIPIENT.email);

    await expect(useCase.execute(cancelCommand())).rejects.toThrow();
    expect(email.sent).toHaveLength(0);

    email.failFor.clear();
    await useCase.execute(cancelCommand());
    expect(email.sent).toHaveLength(1);
  });
});

describe('activationCancelBody (activation-cancel-requested/v2)', () => {
  const command = cancelCommand();

  it('tells the other party who asked, what they can do, and from when silence is enough', () => {
    expect(activationCancelBody(command, CANCEL_RECIPIENT)).toBe(
      [
        'Bên mua đã yêu cầu huỷ hợp đồng',
        `${command.contractId}.`,
        '',
        'Hợp đồng đã ký nhưng chưa bắt đầu thực hiện, vì tiền cọc chưa phong tỏa',
        'được. Không bên nào vi phạm, nên không bên nào bị phạt.',
        '',
        'Nếu bạn cũng muốn huỷ, hãy gửi yêu cầu huỷ trên AgriContract: khi cả',
        'hai bên đã yêu cầu, tiền cọc được hoàn lại ngay.',
        '',
        'Nếu bạn không làm gì, chỉ riêng yêu cầu của bên mua là đủ kể từ:',
        '14/11/2026 10:00:00 (giờ Việt Nam)',
        'Nếu đến lúc đó bên mua không rút yêu cầu, hợp đồng bị huỷ',
        'và tiền cọc được hoàn lại mà bạn không cần làm gì thêm.',
        '',
        'Nếu tiền cọc được phong tỏa trước thời điểm đó, hợp đồng bắt đầu thực hiện',
        'như đã ký và mọi yêu cầu huỷ hết hiệu lực.',
        '',
      ].join('\n'),
    );
  });

  it('names the seller when the seller asked', () => {
    const body = activationCancelBody(
      { ...command, requestedByRole: 'SELLER' },
      { ...CANCEL_RECIPIENT, role: 'BUYER' },
    );

    expect(body).toMatch(/^Bên bán đã yêu cầu huỷ hợp đồng/);
    expect(body).toContain('chỉ riêng yêu cầu của bên bán là đủ kể từ:');
    expect(body).toContain('Nếu bạn cũng muốn huỷ');
  });

  it.each([
    ['an OPERATOR', 'OPERATOR'],
    ['the requesting party itself', 'BUYER'],
  ] as const)('gives %s the facts without "you can" lines', (_name, role) => {
    const body = activationCancelBody(command, {
      ...CANCEL_RECIPIENT,
      role,
    });

    expect(body).not.toContain('Nếu bạn cũng muốn huỷ');
    expect(body).not.toContain('Nếu bạn không làm gì');
    expect(body).toContain(
      'Nếu bên kia không cùng yêu cầu, chỉ riêng yêu cầu của bên mua',
    );
    expect(body).toContain('14/11/2026 10:00:00 (giờ Việt Nam)');
    expect(body).toContain('mọi yêu cầu huỷ hết hiệu lực.');
  });

  it('converts an instant sent with an offset', () => {
    expect(
      activationCancelBody(
        { ...command, oneSidedCancelAllowedFrom: '2026-11-14T10:00:00+07:00' },
        CANCEL_RECIPIENT,
      ),
    ).toContain('14/11/2026 10:00:00 (giờ Việt Nam)');
  });

  it.each(['BUYER', 'SELLER', 'OPERATOR'] as const)(
    'keeps every line within 76 characters for a %s recipient',
    (role) => {
      const body = activationCancelBody(
        { ...command, requestedByRole: role === 'BUYER' ? 'SELLER' : 'BUYER' },
        { ...CANCEL_RECIPIENT, role },
      );
      for (const line of body.split('\n')) {
        expect(line.length).toBeLessThanOrEqual(76);
      }
    },
  );
});
