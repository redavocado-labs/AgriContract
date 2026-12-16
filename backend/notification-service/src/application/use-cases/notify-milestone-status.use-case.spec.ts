import {
  FakeEmailPort,
  InMemoryNotificationLogRepository,
} from '../../../test/support/fakes';
import {
  ANCHOR_RECIPIENTS,
  DISPUTE_CONTRACT_ID,
  DISPUTE_MILESTONE_ID,
  milestoneStatusCommand,
} from '../../../test/support/commands';
import {
  MILESTONE_STATUS_TYPES,
  RECIPIENT_ROLES,
  type MilestoneStatusRequestedCommand,
  type NotificationRecipient,
} from '../commands';
import { NotificationStatus } from '../../domain/notification-log';
import { COMMAND_KINDS } from '../notification-command-kinds';
import { NotificationSender } from '../notification-sender';
import {
  NotifyMilestoneStatusUseCase,
  milestoneStatusText,
} from './notify-milestone-status.use-case';

const [BUYER, SELLER] = ANCHOR_RECIPIENTS;

function setup() {
  const logs = new InMemoryNotificationLogRepository();
  const email = new FakeEmailPort();
  const useCase = new NotifyMilestoneStatusUseCase(
    new NotificationSender(logs, email, {
      logger: { error: () => undefined },
    }),
  );
  return { logs, email, useCase };
}

const command = (
  patch: Partial<MilestoneStatusRequestedCommand> = {},
): MilestoneStatusRequestedCommand => ({
  ...milestoneStatusCommand(),
  ...patch,
});

const IDS = [
  `Hợp đồng:        ${DISPUTE_CONTRACT_ID}`,
  `Mã đợt:          ${DISPUTE_MILESTONE_ID}`,
  'Đợt số:          2',
];

describe('NotifyMilestoneStatusUseCase', () => {
  it.each(MILESTONE_STATUS_TYPES.map((statusType) => [statusType] as const))(
    'mails %s with its own kind to every recipient, with their user id',
    async (statusType) => {
      const { logs, email, useCase } = setup();
      const sent = command({ statusType, recipients: [BUYER, SELLER] });

      await useCase.execute(sent);

      const kind = Object.values(COMMAND_KINDS).find(
        (k) => k.notificationType === `MILESTONE_${statusType}`,
      );
      expect(kind?.eventType).toBe('notification.milestone_status_requested');
      expect(email.sent.map((m) => m.to)).toEqual([BUYER.email, SELLER.email]);
      for (const recipient of [BUYER, SELLER]) {
        expect(
          logs.get({
            eventId: sent.eventId,
            recipientEmail: recipient.email,
            notificationType: kind!.notificationType,
          }),
        ).toMatchObject({
          status: NotificationStatus.SENT,
          templateVersion: kind!.templateVersion,
          recipientUserId: recipient.userId,
        });
      }
    },
  );

  it('names the milestone number in the subject when statusData has it', async () => {
    const { email, useCase } = setup();

    await useCase.execute(command());
    await useCase.execute(
      command({
        eventId: '0a1b2c3d-4e5f-4a6b-8c7d-9e0f1a2b3c4d',
        statusData: null,
      }),
    );

    expect(email.sent.map((m) => m.subject)).toEqual([
      `[AgriContract] Đợt 2 của hợp đồng ${DISPUTE_CONTRACT_ID}: bên bán đã cân giao`,
      `[AgriContract] Một đợt của hợp đồng ${DISPUTE_CONTRACT_ID}: bên bán đã cân giao`,
    ]);
  });

  it('milestone-level2-optout-requested/v2 asks the buyer to choose the provisional release level', async () => {
    const { email, useCase } = setup();

    await useCase.execute(
      command({ statusType: 'LEVEL2_OPTOUT_REQUESTED', statusData: null }),
    );

    expect(email.sent[0].subject).toBe(
      `[AgriContract] Một đợt của hợp đồng ${DISPUTE_CONTRACT_ID}: chọn mức giải ngân tạm`,
    );
    expect(email.sent[0].body).toContain(
      [
        'Trong thời gian giám định Level 2, một phần tiền của đợt được giải',
        'ngân tạm cho bên bán. Bên mua chọn mức: mức giải ngân cao hoặc mức',
        'thấp. Nếu bên mua không chọn trước hạn, áp dụng mức thấp.',
      ].join('\n'),
    );
    expect(email.sent[0].body).not.toContain('đã yêu cầu giám định');
  });

  it('a redelivery sends nothing twice; a failure is retried for whoever is missing', async () => {
    const { email, useCase } = setup();
    const both = command({ recipients: [BUYER, SELLER] });
    email.failFor.add(SELLER.email);

    await expect(useCase.execute(both)).rejects.toThrow();
    email.failFor.clear();
    await useCase.execute(both);
    await useCase.execute(both);

    expect(email.sent.map((m) => m.to)).toEqual([BUYER.email, SELLER.email]);
  });
});

describe('milestoneStatusText', () => {
  const text = (
    patch: Partial<MilestoneStatusRequestedCommand>,
    recipient: NotificationRecipient = BUYER,
  ) => milestoneStatusText(command(patch), recipient);

  it('milestone-weighed/v2 to the buyer: the declared weight and what to do', () => {
    expect(text({})).toBe(
      [
        'Bên bán đã cân giao một đợt của hợp đồng trên AgriContract và khai',
        'khối lượng.',
        '',
        ...IDS,
        'Khối lượng khai: 1195.5 kg',
        'Lần khai:        số 1',
        'Cam kết:         1200 kg',
        '',
        'Nhận hàng, cân và ghi nhận cân nhận trên AgriContract. Sau đó,',
        'trong thời hạn xác nhận, hãy xác nhận đợt hoặc báo lỗi về khối',
        'lượng hay chất lượng.',
        'Bên bán được sửa lần khai trong vòng một giờ kể từ lần khai đầu,',
        'và chỉ khi bạn chưa ghi nhận cân nhận; mỗi lần sửa bạn đều nhận',
        'email.',
        '',
      ].join('\n'),
    );
  });

  it('milestone-weighed/v2 states both D75 limits on a correction: one hour from the first declaration, and only until the buyer records', () => {
    const body = text({});

    expect(body).toContain(
      'Bên bán được sửa lần khai trong vòng một giờ kể từ lần khai đầu,\nvà chỉ khi bạn chưa ghi nhận cân nhận',
    );
    expect(body).not.toContain(
      'Cho đến khi bạn ghi nhận cân nhận, bên bán được sửa',
    );
  });

  it('milestone-confirmed/v2: how it settled and the amounts', () => {
    expect(
      text(
        {
          statusType: 'CONFIRMED',
          statusData: {
            milestoneIndex: 2,
            committedQuantityKg: '1200',
            settlementPath: 'SELLER_SILENT_QUANTITY',
            billableQuantityKg: '1150',
            sellerAmount: '105800000.00',
            buyerRefundAmount: '4600000.00',
          },
        },
        SELLER,
      ),
    ).toBe(
      [
        'Một đợt của hợp đồng trên AgriContract đã tất toán.',
        'Bên bán không trả lời báo lỗi khối lượng của bên mua đúng hạn, nên đợt',
        'được tất toán theo cân của bên mua, không phạt.',
        '',
        ...IDS,
        'Khối lượng tính: 1150 kg',
        'Cho bên bán:     105.800.000,00 ₫',
        'Hoàn bên mua:    4.600.000,00 ₫',
        '',
        'Nền tảng trả các khoản này từ tiền của đợt đang phong tỏa: cho bên bán',
        'tiền hàng, và hoàn phần còn lại cho bên mua.',
        '',
      ].join('\n'),
    );
  });

  it.each([
    ['CLEAN_CONFIRMED', 'Bên mua đã xác nhận nhận hàng.'],
    ['CLEAN_AUTO_CONFIRMED', 'nên đợt được coi là đã xác'],
    ['INSPECTED_CONFORMING', 'Giám định Level 1.5 kết luận hàng đạt yêu cầu.'],
    ['INSPECTION_RESOLVED', 'theo kết quả giám định đã được duyệt.'],
    ['CONCEDED', 'Một bên đã chấp nhận yêu cầu của bên kia trong tranh chấp'],
    [
      'MUTUAL_SETTLEMENT',
      'Hai bên đã thoả thuận số tiền giải quyết tranh chấp',
    ],
    [
      'DISPUTE_RESOLVED',
      'Đợt được tất toán theo quyết định về tranh chấp của đợt.',
    ],
  ])('milestone-confirmed/v2 says how %s settled', (settlementPath, line) => {
    expect(
      text({ statusType: 'CONFIRMED', statusData: { settlementPath } }),
    ).toContain(line);
  });

  it('milestone-flagged/v2 to the seller: the deadline and what silence means for QUANTITY', () => {
    expect(
      text(
        {
          statusType: 'FLAGGED',
          deadline: '2026-12-04T16:59:59.999Z',
          statusData: {
            milestoneIndex: 2,
            committedQuantityKg: '1200',
            issueType: 'QUANTITY',
          },
        },
        SELLER,
      ),
    ).toBe(
      [
        'Bên mua đã báo lỗi một đợt của hợp đồng trên AgriContract:',
        'bên mua không đồng ý khối lượng.',
        '',
        ...IDS,
        'Cam kết:         1200 kg',
        'Trả lời trước:',
        '04/12/2026 23:59:59 (giờ Việt Nam)',
        '',
        'Trước hạn, hãy chấp nhận hoặc phản đối báo lỗi. Phản đối sẽ mở một',
        'vụ việc vi phạm và chuyển đợt sang giám định Level 1.5.',
        'Nếu bên bán không trả lời đúng hạn, đợt được tất toán theo cân của',
        'bên mua, không phạt.',
        '',
      ].join('\n'),
    );
  });

  it('milestone-flagged/v2 for QUALITY: silence is contested by the platform', () => {
    expect(
      text(
        { statusType: 'FLAGGED', statusData: { issueType: 'QUALITY' } },
        SELLER,
      ),
    ).toContain(
      'Nếu bên bán không trả lời đúng hạn, nền tảng phản đối báo lỗi thay\nbên bán và đợt được chuyển sang giám định.',
    );
  });

  it('milestone-buyer-receive-reminder/v2: nothing settles on the seller weight alone', () => {
    expect(text({ statusType: 'BUYER_RECEIVE_REMINDER' })).toContain(
      'được tất toán chỉ theo cân của bên bán: nếu bạn im lặng, đợt được',
    );
  });

  it.each([
    'FORCE_MAJEURE',
    'LEVEL2_OPTOUT_REQUESTED',
    'PENALTY',
    'PROVISIONAL_LEVEL2',
  ] as const)(
    '%s, with no statusData defined yet, says what changed and points to the contract',
    (statusType) => {
      const body = text({
        statusType,
        statusData: null,
        deadline: '2026-12-04T16:59:59.999Z',
      });

      expect(body).toContain(
        'Trạng thái một đợt của hợp đồng trên AgriContract đã thay đổi.',
      );
      expect(body).toContain('Hạn:\n04/12/2026 23:59:59 (giờ Việt Nam)');
      expect(body).toContain(
        'Mở hợp đồng trên AgriContract để xem chi tiết và các việc bạn có thể làm.',
      );
    },
  );

  it.each([
    [
      'a weight as a number',
      { sellerDeclaredWeightKg: 1195.5 },
      'Khối lượng khai: 1195.5 kg',
    ],
    ['a weight in words', { sellerDeclaredWeightKg: 'about a ton' }, null],
    ['a negative weight', { sellerDeclaredWeightKg: '-5' }, null],
    ['a declaration of 0', { declarationNumber: 0 }, null],
    ['an index as text', { milestoneIndex: '2' }, null],
  ])('shows %s only when it has the expected shape', (_case, data, line) => {
    const body = text({ statusData: data });

    if (line === null) {
      expect(body).not.toMatch(/Khối lượng khai|Lần khai:|Đợt số:/);
    } else {
      expect(body).toContain(line);
    }
  });

  it('never prints an amount that is not the contract money', () => {
    const body = text({
      statusType: 'CONFIRMED',
      statusData: { sellerAmount: '1e9', buyerRefundAmount: 5 },
    });

    expect(body).not.toMatch(/Cho bên bán:|Hoàn bên mua:/);
  });

  it.each(
    MILESTONE_STATUS_TYPES.flatMap((statusType) =>
      RECIPIENT_ROLES.map((role) => [statusType, role] as const),
    ),
  )('%s to %s keeps every line within 76 characters', (statusType, role) => {
    const body = text(
      {
        statusType,
        deadline: '2026-12-04T16:59:59.999Z',
        statusData: {
          milestoneIndex: 999999,
          committedQuantityKg: '999999999999.999999',
          sellerDeclaredWeightKg: '999999999999.999999',
          declarationNumber: 999999,
          billableQuantityKg: '999999999999.999999',
          sellerAmount: '9999999999999999.99',
          buyerRefundAmount: '9999999999999999.99',
          settlementPath: 'CLEAN_AUTO_CONFIRMED',
          issueType: 'QUALITY',
        },
      },
      { ...BUYER, role },
    );
    for (const line of body.split('\n')) {
      expect(line.length).toBeLessThanOrEqual(76);
    }
  });
});
