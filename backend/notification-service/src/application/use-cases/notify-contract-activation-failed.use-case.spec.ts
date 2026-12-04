import {
  FakeEmailPort,
  InMemoryNotificationLogRepository,
} from '../../../test/support/fakes';
import {
  ACTIVATION_FAILED_RECIPIENTS,
  activationFailedCommand,
} from '../../../test/support/commands';
import { NotificationStatus } from '../../domain/notification-log';
import { COMMAND_KINDS } from '../notification-command-kinds';
import { NotificationSender } from '../notification-sender';
import {
  NotifyContractActivationFailedUseCase,
  activationFailedBody,
} from './notify-contract-activation-failed.use-case';

const KIND = COMMAND_KINDS.contractActivationFailed;
const [BUYER, SELLER] = ACTIVATION_FAILED_RECIPIENTS;

function setup() {
  const logs = new InMemoryNotificationLogRepository();
  const email = new FakeEmailPort();
  const useCase = new NotifyContractActivationFailedUseCase(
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

describe('NotifyContractActivationFailedUseCase', () => {
  it('emails both parties, with the contract in the subject', async () => {
    const { email, useCase } = setup();
    const command = activationFailedCommand();

    await useCase.execute(command);

    expect(email.sent.map((m) => m.to)).toEqual([BUYER.email, SELLER.email]);
    for (const mail of email.sent) {
      expect(mail.subject).toBe(
        `[AgriContract] Chưa phong tỏa được tiền cọc của hợp đồng ${command.contractId}`,
      );
    }
  });

  it('records one row per party with its type, template version and platform id', async () => {
    const { logs, useCase } = setup();
    const command = activationFailedCommand();

    await useCase.execute(command);

    for (const party of [BUYER, SELLER]) {
      expect(logs.get(keyOf(command.eventId, party.email))).toMatchObject({
        status: NotificationStatus.SENT,
        eventType: 'notification.contract_activation_failed_requested',
        notificationType: 'CONTRACT_ACTIVATION_FAILED',
        templateVersion: 'contract-activation-failed/v2',
        recipientUserId: party.userId,
      });
    }
  });

  it('a redelivery of the same command sends nothing twice', async () => {
    const { email, useCase } = setup();

    await useCase.execute(activationFailedCommand());
    await useCase.execute(activationFailedCommand());

    expect(email.sent).toHaveLength(2);
  });

  it('a later report of the same contract is a new event and is mailed again', async () => {
    const { email, useCase } = setup();

    await useCase.execute(activationFailedCommand());
    await useCase.execute({
      ...activationFailedCommand(),
      eventId: '0f1e2d3c-4b5a-4968-8776-5a4b3c2d1e0f',
    });

    expect(email.sent).toHaveLength(4);
  });

  it('a failure for the seller rethrows; the redelivery sends only the seller', async () => {
    const { email, useCase } = setup();
    email.failFor.add(SELLER.email);

    await expect(useCase.execute(activationFailedCommand())).rejects.toThrow();
    expect(email.sent.map((m) => m.to)).toEqual([BUYER.email]);

    email.failFor.clear();
    await useCase.execute(activationFailedCommand());
    expect(email.sent.map((m) => m.to)).toEqual([BUYER.email, SELLER.email]);
  });
});

describe('activationFailedBody (contract-activation-failed/v2)', () => {
  const command = activationFailedCommand();

  it('tells a party which deposit failed, that nobody is penalised, and what can happen next', () => {
    expect(activationFailedBody(command, BUYER)).toBe(
      [
        'Chưa phong tỏa được tiền cọc của hợp đồng',
        command.contractId,
        'Hợp đồng đã ký nhưng chưa bắt đầu thực hiện.',
        '',
        'Chưa phong tỏa: tiền cọc của bên mua.',
        'Tiền cọc bên mua: chưa phong tỏa, phong tỏa không thành.',
        'Tiền cọc bên bán: đã phong tỏa.',
        '',
        'Không bên nào vi phạm hợp đồng, nên không bên nào bị phạt: không mất',
        'tiền cọc và điểm uy tín không thay đổi.',
        '',
        'Các bước tiếp theo có thể xảy ra:',
        '',
        '- Nhân viên vận hành AgriContract có thể phong tỏa lại tiền cọc. Nếu',
        '  phong tỏa được, hợp đồng bắt đầu thực hiện như đã ký và mọi yêu cầu',
        '  huỷ hết hiệu lực.',
        '',
        '- Bạn có thể yêu cầu huỷ hợp đồng trên AgriContract. Khi cả hai',
        '  bên đã yêu cầu, tiền cọc đã phong tỏa (nếu có) được hoàn lại ngay.',
        '  Kể từ thời điểm dưới đây, chỉ cần yêu cầu của một bên:',
        '  14/11/2026 00:00:00 (giờ Việt Nam)',
        '',
      ].join('\n'),
    );
  });

  it('gives the seller the same text', () => {
    expect(activationFailedBody(command, SELLER)).toBe(
      activationFailedBody(command, BUYER),
    );
  });

  it.each([
    ['SELLER', 'Chưa phong tỏa: tiền cọc của bên bán.'],
    ['BOTH', 'Chưa phong tỏa: tiền cọc của cả hai bên.'],
  ] as const)(
    'names the failed deposit for failedLeg %s',
    (failedLeg, line) => {
      expect(activationFailedBody({ ...command, failedLeg }, BUYER)).toContain(
        `\n${line}\n`,
      );
    },
  );

  it('says when the contract has no seller deposit', () => {
    expect(
      activationFailedBody(
        { ...command, sellerDepositState: 'NOT_REQUIRED' },
        BUYER,
      ),
    ).toContain('\nTiền cọc bên bán: không có, hợp đồng này không yêu cầu.\n');
  });

  it.each([
    [
      'a state code it has no words for, as sent',
      'RETURNED',
      'báo là RETURNED',
    ],
    ['an empty state as not reported', '', 'không có thông tin'],
    [
      'free text as not reported, never quoted',
      'bank said: no funds',
      'không có thông tin',
    ],
  ])('shows %s', (_case, state, words) => {
    const body = activationFailedBody(
      { ...command, buyerDepositState: state },
      BUYER,
    );

    expect(body).toContain(`\nTiền cọc bên mua: ${words}.\n`);
    if (state !== '') expect(body.includes(state)).toBe(state === 'RETURNED');
  });

  it('gives a recipient who is not a party "each party can" instead of "you can"', () => {
    const body = activationFailedBody(command, {
      userId: null,
      email: 'ops@activation.test',
      role: 'OPERATOR',
    });

    expect(body).not.toContain('Bạn có thể');
    expect(body).toContain('- Mỗi bên có thể yêu cầu huỷ hợp đồng. Khi cả hai');
    expect(body).toContain('14/11/2026 00:00:00 (giờ Việt Nam)');
  });

  it('lists only the next steps the command names', () => {
    const retryOnly = activationFailedBody(
      { ...command, nextActions: ['RETRY_DEPOSIT_LOCK'] },
      BUYER,
    );
    expect(retryOnly).toContain('có thể phong tỏa lại tiền cọc');
    expect(retryOnly).not.toContain('yêu cầu huỷ hợp đồng');
    expect(retryOnly).not.toContain('giờ Việt Nam');

    const cancelOnly = activationFailedBody(
      { ...command, nextActions: ['REQUEST_ACTIVATION_CANCEL'] },
      BUYER,
    );
    expect(cancelOnly).not.toContain('có thể phong tỏa lại tiền cọc');
    expect(cancelOnly).toContain('Bạn có thể yêu cầu huỷ');

    const none = activationFailedBody({ ...command, nextActions: [] }, BUYER);
    expect(none).not.toContain('Các bước tiếp theo');
    expect(none).toMatch(/điểm uy tín không thay đổi\.\n$/);
  });

  it('converts an instant sent with an offset', () => {
    expect(
      activationFailedBody(
        { ...command, oneSidedCancelAllowedFrom: '2026-11-14T00:00:00+07:00' },
        BUYER,
      ),
    ).toContain('14/11/2026 00:00:00 (giờ Việt Nam)');
  });

  it.each(['BUYER', 'SELLER', 'BOTH'] as const)(
    'keeps every line within 76 characters for failedLeg %s, party or not',
    (failedLeg) => {
      for (const role of ['BUYER', 'OPERATOR'] as const) {
        const body = activationFailedBody(
          {
            ...command,
            failedLeg,
            buyerDepositState: 'NOT_REQUIRED',
            sellerDepositState: `X${'_'.repeat(39)}`,
          },
          { ...BUYER, role },
        );
        for (const line of body.split('\n')) {
          expect(line.length).toBeLessThanOrEqual(76);
        }
      }
    },
  );
});
