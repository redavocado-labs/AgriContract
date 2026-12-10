import {
  FakeEmailPort,
  InMemoryNotificationLogRepository,
} from '../../../test/support/fakes';
import {
  LEG_ALERT_BANK_COMMAND_ID,
  LEG_ALERT_CONTRACT_ID,
  LEG_ALERT_LEG_ID,
  OPERATOR_EMAIL,
  legAlertCommand,
} from '../../../test/support/commands';
import {
  ESCROW_LEG_ALERT_STAGES,
  ESCROW_LEG_STATUSES,
  type EscrowLegAlertRequestedCommand,
} from '../commands';
import { NotificationStatus } from '../../domain/notification-log';
import { COMMAND_KINDS } from '../notification-command-kinds';
import { OperatorEmailNotConfiguredError } from '../notification-errors';
import { NotificationSender } from '../notification-sender';
import {
  NotifyEscrowLegAlertUseCase,
  escrowLegAlertBody,
} from './notify-escrow-leg-alert.use-case';

function setup(operatorEmail: string | null = OPERATOR_EMAIL) {
  const logs = new InMemoryNotificationLogRepository();
  const email = new FakeEmailPort();
  const useCase = new NotifyEscrowLegAlertUseCase(
    new NotificationSender(logs, email, {
      logger: { error: () => undefined },
    }),
    operatorEmail,
  );
  return { logs, email, useCase };
}

/** The same leg, later: a new command, so a new eventId. */
const RESOLVED: EscrowLegAlertRequestedCommand = {
  ...legAlertCommand(),
  eventId: '5a6b7c8d-9e0f-4a1b-8c2d-4e5f6a7b8c9d',
  stage: 'RESOLVED',
  legStatus: 'LOCKED',
};
const RETURN_EXHAUSTED: EscrowLegAlertRequestedCommand = {
  ...legAlertCommand(),
  eventId: '6b7c8d9e-0f1a-4b2c-9d3e-5f6a7b8c9d0e',
  stage: 'RETURN_EXHAUSTED',
  legStatus: 'RETURN_FAILED',
  party: 'SELLER',
  since: '2026-11-21T09:30:00Z',
};

describe('NotifyEscrowLegAlertUseCase', () => {
  it.each([
    [
      'STUCK',
      legAlertCommand(),
      'Khoản tiền cọc ký quỹ chờ ngân hàng quá lâu',
      COMMAND_KINDS.escrowLegStuck,
    ],
    [
      'RESOLVED',
      RESOLVED,
      'Khoản tiền cọc ký quỹ bị treo đã có kết quả ngân hàng',
      COMMAND_KINDS.escrowLegResolved,
    ],
    [
      'RETURN_EXHAUSTED',
      RETURN_EXHAUSTED,
      'Hoàn tiền cọc ký quỹ thất bại, hết lượt gửi lại',
      COMMAND_KINDS.escrowLegReturnExhausted,
    ],
  ])(
    'mails %s to the operator address with its own template',
    async (_stage, command, subject, kind) => {
      const { logs, email, useCase } = setup();

      await useCase.execute(command);

      expect(email.sent.map((m) => m.to)).toEqual([OPERATOR_EMAIL]);
      expect(email.sent[0].subject).toBe(`[AgriContract] ${subject}`);
      expect(
        logs.get({
          eventId: command.eventId,
          recipientEmail: OPERATOR_EMAIL,
          notificationType: kind.notificationType,
        }),
      ).toMatchObject({
        status: NotificationStatus.SENT,
        eventType: 'notification.escrow_leg_alert_requested',
        notificationType: kind.notificationType,
        templateVersion: kind.templateVersion,
        // An operator address, not a platform account.
        recipientUserId: null,
      });
    },
  );

  it('STUCK then RESOLVED of one leg are two emails', async () => {
    const { email, useCase } = setup();

    await useCase.execute(legAlertCommand());
    await useCase.execute(RESOLVED);

    expect(email.sent).toHaveLength(2);
  });

  it('a redelivery of the same command sends nothing twice (dedup by eventId)', async () => {
    const { email, useCase } = setup();

    await useCase.execute(legAlertCommand());
    await useCase.execute(legAlertCommand());

    expect(email.sent).toHaveLength(1);
  });

  it('a failure rethrows and the redelivery sends it', async () => {
    const { email, useCase } = setup();
    email.failFor.add(OPERATOR_EMAIL);

    await expect(useCase.execute(legAlertCommand())).rejects.toThrow();
    expect(email.sent).toHaveLength(0);

    email.failFor.clear();
    await useCase.execute(legAlertCommand());
    expect(email.sent).toHaveLength(1);
  });

  it('without an operator address, fails naming OPERATOR_EMAIL and records nothing', async () => {
    const { logs, email, useCase } = setup(null);
    const command = legAlertCommand();

    const failure = useCase.execute(command);

    await expect(failure).rejects.toBeInstanceOf(
      OperatorEmailNotConfiguredError,
    );
    await expect(failure).rejects.toThrow(
      `Event ${command.eventId}: OPERATOR_EMAIL is not set`,
    );
    expect(email.sent).toEqual([]);
    expect(logs.size).toBe(0);
  });
});

describe('escrowLegAlertBody', () => {
  const GREP = [
    'Tìm mã lệnh ngân hàng trong log của bank-service:',
    '- có dòng bank_command_replay_mismatch: ngân hàng đã nhận một lệnh khác',
    '  cùng mã nhưng khác nội dung, và sẽ không trả lời lệnh này;',
    '- có dòng sổ cái cho lệnh: ngân hàng đã thực hiện, nhưng kết quả bị mất',
    '  trên đường về escrow-service;',
    '- không có gì: lệnh chưa tới ngân hàng; kiểm tra outbox của',
    '  escrow-service và các hàng đợi dead-letter.',
  ];

  it('STUCK (escrow-leg-stuck/v2): every detail of the leg and how to trace the bank command', () => {
    expect(escrowLegAlertBody(legAlertCommand())).toBe(
      [
        'Một khoản tiền cọc ký quỹ đã chờ ngân hàng lâu hơn dự kiến.',
        'escrow-service đã gửi lệnh tới ngân hàng và chưa có kết quả. Khoản',
        'này giữ nguyên cho đến khi có kết quả; bạn sẽ nhận thêm một email khi',
        'có kết quả.',
        '',
        `Hợp đồng:     ${LEG_ALERT_CONTRACT_ID}`,
        `Khoản (leg):  ${LEG_ALERT_LEG_ID}`,
        'Loại khoản:   DEPOSIT',
        'Bên:          BUYER',
        'Trạng thái:   REQUESTED (đã gửi lệnh phong tỏa, chưa có kết quả)',
        'Số tiền:      150.000.000,00 ₫',
        `Lệnh ngân hàng: ${LEG_ALERT_BANK_COMMAND_ID}`,
        'Chờ từ:',
        '21/11/2026 10:00:00 (giờ Việt Nam)',
        '',
        ...GREP,
        '',
      ].join('\n'),
    );
  });

  it('RESOLVED (escrow-leg-resolved/v2): the leg as it is now, no action', () => {
    expect(escrowLegAlertBody(RESOLVED)).toBe(
      [
        'Khoản tiền cọc ký quỹ đã báo bị treo nay đã có kết quả từ ngân hàng.',
        'Bạn không cần làm gì thêm với khoản này.',
        '',
        `Hợp đồng:     ${LEG_ALERT_CONTRACT_ID}`,
        `Khoản (leg):  ${LEG_ALERT_LEG_ID}`,
        'Loại khoản:   DEPOSIT',
        'Bên:          BUYER',
        'Trạng thái:   LOCKED (ngân hàng đã phong tỏa)',
        'Số tiền:      150.000.000,00 ₫',
        `Lệnh ngân hàng: ${LEG_ALERT_BANK_COMMAND_ID}`,
        'Chờ từ:',
        '21/11/2026 10:00:00 (giờ Việt Nam)',
        '',
      ].join('\n'),
    );
  });

  it('RETURN_EXHAUSTED (escrow-leg-return-exhausted/v2): not returned, since is the last failed return', () => {
    expect(escrowLegAlertBody(RETURN_EXHAUSTED)).toBe(
      [
        'Hoàn tiền cọc ký quỹ cho chủ sở hữu thất bại và đã hết lượt gửi lại:',
        'escrow-service sẽ không tự thử lại lần hoàn này. Tiền cọc chưa được',
        'hoàn.',
        '',
        `Hợp đồng:     ${LEG_ALERT_CONTRACT_ID}`,
        `Khoản (leg):  ${LEG_ALERT_LEG_ID}`,
        'Loại khoản:   DEPOSIT',
        'Bên:          SELLER',
        'Trạng thái:   RETURN_FAILED (hoàn không thành)',
        'Số tiền:      150.000.000,00 ₫',
        `Lệnh ngân hàng: ${LEG_ALERT_BANK_COMMAND_ID}`,
        'Lần hoàn thất bại gần nhất:',
        '21/11/2026 16:30:00 (giờ Việt Nam)',
        '',
        'Tìm mã lệnh ngân hàng trong log của bank-service để biết vì sao hoàn',
        'không thành.',
        '',
      ].join('\n'),
    );
  });

  it.each([
    ['0.00', '0,00 ₫'],
    ['999.50', '999,50 ₫'],
    ['1000.00', '1.000,00 ₫'],
    ['9999999999999999.99', '9.999.999.999.999.999,99 ₫'],
    ['1700000000.125', '1.700.000.000,125 ₫'],
    ['96000', '96.000,00 ₫'],
  ])('shows amount %s as %s, digit for digit', (amount, shown) => {
    expect(escrowLegAlertBody({ ...legAlertCommand(), amount })).toContain(
      `Số tiền:      ${shown}\n`,
    );
  });

  it.each(ESCROW_LEG_ALERT_STAGES)(
    'keeps every line of %s within 76 characters, whatever the status',
    (stage) => {
      for (const legStatus of ESCROW_LEG_STATUSES) {
        const body = escrowLegAlertBody({
          ...legAlertCommand(),
          stage,
          legStatus,
          amount: '9999999999999999.99',
        });
        for (const line of body.split('\n')) {
          expect(line.length).toBeLessThanOrEqual(76);
        }
      }
    },
  );
});
