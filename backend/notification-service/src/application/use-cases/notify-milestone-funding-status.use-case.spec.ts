import {
  FakeEmailPort,
  InMemoryNotificationLogRepository,
} from '../../../test/support/fakes';
import {
  FUNDING_CONTRACT_ID,
  FUNDING_MILESTONE_ID,
  FUNDING_RECIPIENTS,
  fundingCommand,
} from '../../../test/support/commands';
import {
  MILESTONE_FUNDING_STATUS_TYPES,
  type MilestoneFundingStatusRequestedCommand,
  type NotificationRecipient,
} from '../commands';
import { NotificationStatus } from '../../domain/notification-log';
import { COMMAND_KINDS } from '../notification-command-kinds';
import { NotificationSender } from '../notification-sender';
import {
  NotifyMilestoneFundingStatusUseCase,
  milestoneFundingBody,
} from './notify-milestone-funding-status.use-case';

function setup() {
  const logs = new InMemoryNotificationLogRepository();
  const email = new FakeEmailPort();
  const useCase = new NotifyMilestoneFundingStatusUseCase(
    new NotificationSender(logs, email, {
      logger: { error: () => undefined },
    }),
  );
  return { logs, email, useCase };
}

const [BUYER, SELLER, OPERATOR] = FUNDING_RECIPIENTS;

const command = (
  patch: Partial<MilestoneFundingStatusRequestedCommand> = {},
): MilestoneFundingStatusRequestedCommand => ({
  ...fundingCommand(),
  ...patch,
});

const DETAILS = [
  `Hợp đồng:  ${FUNDING_CONTRACT_ID}`,
  `Đợt:       ${FUNDING_MILESTONE_ID}`,
];
const DEADLINE = '04/12/2026 23:59:59 (giờ Việt Nam)';

describe('NotifyMilestoneFundingStatusUseCase', () => {
  it.each([
    [
      'FUNDING_REMINDER',
      'Nhắc phong tỏa tiền cho một đợt của hợp đồng',
      COMMAND_KINDS.milestoneFundingReminder,
    ],
    [
      'FUNDING_FAILED',
      'Phong tỏa tiền đợt không thành, hợp đồng',
      COMMAND_KINDS.milestoneFundingFailed,
    ],
    [
      'FUNDING_CURE_DEADLINE',
      'Hạn khắc phục phong tỏa tiền đợt, hợp đồng',
      COMMAND_KINDS.milestoneFundingCureDeadline,
    ],
  ] as const)(
    'mails %s to every recipient with its own template and their user id',
    async (statusType, subject, kind) => {
      const { logs, email, useCase } = setup();
      const sent = command({ statusType });

      await useCase.execute(sent);

      expect(email.sent.map((m) => m.to)).toEqual(
        FUNDING_RECIPIENTS.map((r) => r.email),
      );
      for (const [i, recipient] of FUNDING_RECIPIENTS.entries()) {
        expect(email.sent[i].subject).toBe(
          `[AgriContract] ${subject} ${FUNDING_CONTRACT_ID}`,
        );
        expect(email.sent[i].body).toBe(milestoneFundingBody(sent, recipient));
        expect(
          logs.get({
            eventId: sent.eventId,
            recipientEmail: recipient.email,
            notificationType: kind.notificationType,
          }),
        ).toMatchObject({
          status: NotificationStatus.SENT,
          eventType: 'notification.milestone_funding_status_requested',
          templateVersion: kind.templateVersion,
          recipientUserId: recipient.userId,
        });
      }
    },
  );

  it('a redelivery of the same command sends nothing twice (dedup by eventId)', async () => {
    const { email, useCase } = setup();

    await useCase.execute(command());
    await useCase.execute(command());

    expect(email.sent).toHaveLength(3);
  });

  it('a failure for one recipient rethrows; the redelivery sends only what is missing', async () => {
    const { email, useCase } = setup();
    email.failFor.add(SELLER.email);

    await expect(useCase.execute(command())).rejects.toThrow();
    expect(email.sent.map((m) => m.to)).toEqual([BUYER.email]);

    email.failFor.clear();
    await useCase.execute(command());
    expect(email.sent.map((m) => m.to)).toEqual([
      BUYER.email,
      SELLER.email,
      OPERATOR.email,
    ]);
  });
});

describe('milestoneFundingBody', () => {
  const body = (
    patch: Partial<MilestoneFundingStatusRequestedCommand>,
    recipient: NotificationRecipient,
  ) => milestoneFundingBody(command(patch), recipient);

  it('milestone-funding-failed/v2 to the buyer: what to do before the cure window ends', () => {
    expect(body({}, BUYER)).toBe(
      [
        'Phong tỏa tiền của bên mua cho một đợt không thành sau mọi lần thử lại.',
        'Đợt chưa được phong tỏa tiền. Chưa ai bị trừ tiền, và chưa bên nào vi phạm.',
        '',
        ...DETAILS,
        'Hết hạn khắc phục:',
        DEADLINE,
        'Lý do:',
        'Insufficient funds in the buyer account',
        '',
        'Bạn vẫn có thể khắc phục: chuẩn bị đủ tiền và báo nhân viên vận hành',
        'AgriContract để phong tỏa lại. Nếu hết hạn khắc phục mà đợt vẫn chưa được',
        'phong tỏa tiền, nền tảng ghi nhận bạn vi phạm nghĩa vụ phong tỏa tiền,',
        'trừ khi lỗi thuộc về ngân hàng hoặc nền tảng.',
        '',
      ].join('\n'),
    );
  });

  it('milestone-funding-failed/v2 to the seller: the delivery clock is paused', () => {
    expect(body({}, SELLER)).toContain(
      [
        'Thời hạn giao của đợt này tạm dừng: bạn chưa phải chuẩn bị hay giao',
        'đợt cho đến khi tiền được phong tỏa, và hạn giao lùi theo số ngày làm việc',
        'phải chờ. Nếu hết hạn khắc phục mà bên mua vẫn chưa phong tỏa tiền, bạn có',
        'thể chấm dứt phần còn lại của hợp đồng do bên mua vi phạm, hoặc tiếp',
        'tục chờ.',
      ].join('\n'),
    );
  });

  it('milestone-funding-failed/v2 to an operator: the retry, and that a bank fault is not the buyer’s', () => {
    expect(body({}, OPERATOR)).toContain(
      'Nhân viên vận hành có thể phong tỏa lại khi bên mua xác nhận đã đủ tiền,',
    );
  });

  it('milestone-funding-reminder/v2 to the buyer: have the money ready', () => {
    expect(body({ statusType: 'FUNDING_REMINDER', reason: null }, BUYER)).toBe(
      [
        'Đây là lời nhắc phong tỏa tiền cho một đợt của hợp đồng trên AgriContract.',
        '',
        ...DETAILS,
        'Phong tỏa tiền trước:',
        DEADLINE,
        '',
        'Tiền của đợt sẽ được chuyển từ tài khoản của bạn sang tài khoản ký',
        'quỹ và phong tỏa lại. Hãy bảo đảm đủ tiền để phong tỏa thành công:',
        'chưa phong tỏa được thì bên bán chưa phải chuẩn bị đợt này.',
        '',
      ].join('\n'),
    );
  });

  it('milestone-funding-cure-deadline/v2 to the seller: what they may do after the deadline', () => {
    expect(
      body({ statusType: 'FUNDING_CURE_DEADLINE', reason: null }, SELLER),
    ).toBe(
      [
        'Một đợt của hợp đồng trên AgriContract vẫn chưa được phong tỏa tiền, và',
        'thời gian khắc phục có hạn.',
        '',
        ...DETAILS,
        'Hạn:',
        DEADLINE,
        '',
        'Nếu đến hạn bên mua vẫn chưa phong tỏa tiền, bạn có thể chấm dứt phần còn',
        'lại của hợp đồng do bên mua vi phạm, hoặc tiếp tục chờ. Khi chưa phong tỏa',
        'tiền, bạn chưa phải chuẩn bị đợt này.',
        '',
      ].join('\n'),
    );
  });

  it('a cure deadline without a deadline says none was given', () => {
    expect(
      body({ statusType: 'FUNDING_CURE_DEADLINE', deadline: null }, BUYER),
    ).toContain(`${DETAILS[1]}\nHạn: không kèm trong thông báo này\n`);
  });

  it.each(['FUNDING_REMINDER', 'FUNDING_FAILED'] as const)(
    '%s without a deadline leaves the deadline out',
    (statusType) => {
      const text = body({ statusType, deadline: null }, BUYER);

      expect(text).not.toContain('giờ Việt Nam');
      expect(text).not.toContain('không kèm');
    },
  );

  it.each([null, '', '  \n '])(
    'a reason of %p leaves the Reason heading out',
    (reason) => {
      expect(body({ reason }, BUYER)).not.toContain('Lý do:');
    },
  );

  it('wraps a long reason to 72 columns', () => {
    const reason = 'escrow could not lock the milestone amount '.repeat(8);
    const lines = body({ reason }, BUYER).split('\n');
    const start = lines.indexOf('Lý do:') + 1;

    expect(lines[start].length).toBeLessThanOrEqual(72);
    expect(lines.slice(start, start + 5).join(' ')).toContain(
      'escrow could not lock the milestone amount escrow could not',
    );
  });

  it.each(
    MILESTONE_FUNDING_STATUS_TYPES.flatMap((statusType) =>
      FUNDING_RECIPIENTS.map((r) => [statusType, r.role, r] as const),
    ),
  )(
    '%s to %s keeps every line within 76 characters',
    (statusType, _role, r) => {
      for (const line of body({ statusType }, r).split('\n')) {
        expect(line.length).toBeLessThanOrEqual(76);
      }
    },
  );

  it.each(['ARBITRATOR', 'ADMIN'] as const)(
    'a %s recipient gets the operator’s text',
    (role) => {
      expect(body({}, { ...OPERATOR, role })).toBe(body({}, OPERATOR));
    },
  );
});
