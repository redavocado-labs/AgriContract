import {
  FakeEmailPort,
  InMemoryNotificationLogRepository,
} from '../../../test/support/fakes';
import {
  LEVEL2_BUYER,
  LEVEL2_COMMISSION_ID,
  LEVEL2_CONTRACT_ID,
  LEVEL2_MILESTONE_ID,
  LEVEL2_ORG_RECIPIENT,
  LEVEL2_SELLER,
  level2Command,
} from '../../../test/support/commands';
import type { Level2CommissionRequestedCommand } from '../commands';
import { NotificationStatus } from '../../domain/notification-log';
import { COMMAND_KINDS } from '../notification-command-kinds';
import { NotificationSender } from '../notification-sender';
import {
  NotifyLevel2CommissionRequestedUseCase,
  level2CommissionNoticeBody,
  level2CommissionRequestBody,
} from './notify-level2-commission-requested.use-case';

function setup() {
  const logs = new InMemoryNotificationLogRepository();
  const email = new FakeEmailPort();
  const useCase = new NotifyLevel2CommissionRequestedUseCase(
    new NotificationSender(logs, email, {
      logger: { error: () => undefined },
    }),
  );
  return { logs, email, useCase };
}

const REQUEST_SUBJECT = `[AgriContract] Đề nghị giám định Level 2 – hợp đồng ${LEVEL2_CONTRACT_ID}`;
const NOTICE_SUBJECT = `[AgriContract] Đã yêu cầu giám định Level 2 – hợp đồng ${LEVEL2_CONTRACT_ID}`;

/** A long name and long addresses, to check the 76-column rule. */
const LONG: Level2CommissionRequestedCommand = {
  ...level2Command(),
  org: 'Bureau Veritas Consumer Products Services Vietnam Limited Liability Company (Ho Chi Minh City branch)',
  intakeAddress: 'level2-inspection-reports-intake@agricontract.example.test',
  buyer: {
    ...LEVEL2_BUYER,
    email: 'procurement.department.head@coffee-roaster.example.test',
  },
  seller: {
    ...LEVEL2_SELLER,
    email: 'cooperative.chairwoman@dak-lak-farmers.example.test',
  },
};

describe('NotifyLevel2CommissionRequestedUseCase', () => {
  it('mails the request to the organisation and the notice to each party, in the command order', async () => {
    const { logs, email, useCase } = setup();
    const command = level2Command();

    await useCase.execute(command);

    expect(email.sent.map((m) => [m.to, m.subject])).toEqual([
      [LEVEL2_ORG_RECIPIENT.email, REQUEST_SUBJECT],
      [LEVEL2_BUYER.email, NOTICE_SUBJECT],
      [LEVEL2_SELLER.email, NOTICE_SUBJECT],
    ]);
    expect(email.sent[0].body).toBe(level2CommissionRequestBody(command));
    expect(email.sent[1].body).toBe(level2CommissionNoticeBody(command));
    expect(email.sent[2].body).toBe(email.sent[1].body);

    for (const [recipient, kind] of [
      [LEVEL2_ORG_RECIPIENT, COMMAND_KINDS.level2CommissionRequest],
      [LEVEL2_BUYER, COMMAND_KINDS.level2CommissionNotice],
      [LEVEL2_SELLER, COMMAND_KINDS.level2CommissionNotice],
    ] as const) {
      expect(
        logs.get({
          eventId: command.eventId,
          recipientEmail: recipient.email,
          notificationType: kind.notificationType,
        }),
      ).toMatchObject({
        status: NotificationStatus.SENT,
        eventType: 'notification.level2_commission_requested',
        notificationType: kind.notificationType,
        templateVersion: kind.templateVersion,
        recipientUserId: recipient.userId,
      });
    }
  });

  it('follows the order the command lists the recipients in', async () => {
    const { email, useCase } = setup();

    await useCase.execute({
      ...level2Command(),
      recipients: [
        { ...LEVEL2_SELLER },
        { ...LEVEL2_ORG_RECIPIENT },
        { ...LEVEL2_BUYER },
      ],
    });

    expect(email.sent.map((m) => m.to)).toEqual([
      LEVEL2_SELLER.email,
      LEVEL2_ORG_RECIPIENT.email,
      LEVEL2_BUYER.email,
    ]);
  });

  it('a redelivery of the same command sends nothing twice', async () => {
    const { email, useCase } = setup();

    await useCase.execute(level2Command());
    await useCase.execute(level2Command());

    expect(email.sent).toHaveLength(3);
  });

  it('a failure rethrows, and the redelivery skips whoever is already SENT', async () => {
    const { logs, email, useCase } = setup();
    const command = level2Command();
    email.failFor.add(LEVEL2_BUYER.email);

    await expect(useCase.execute(command)).rejects.toThrow();
    expect(email.sent.map((m) => m.to)).toEqual([LEVEL2_ORG_RECIPIENT.email]);

    email.failFor.clear();
    await useCase.execute(command);

    expect(email.sent.map((m) => m.to)).toEqual([
      LEVEL2_ORG_RECIPIENT.email,
      LEVEL2_BUYER.email,
      LEVEL2_SELLER.email,
    ]);
    expect(
      logs.get({
        eventId: command.eventId,
        recipientEmail: LEVEL2_BUYER.email,
        notificationType: COMMAND_KINDS.level2CommissionNotice.notificationType,
      }),
    ).toMatchObject({ status: NotificationStatus.SENT });
  });
});

describe('level2CommissionRequestBody (level2-commission-request/v2)', () => {
  it('asks the organisation for the inspection: the case, where to acknowledge, who gets the report, by when, and the fee', () => {
    expect(level2CommissionRequestBody(level2Command())).toBe(
      [
        'AgriContract đề nghị giám định Level 2 theo một hợp đồng đã ký có ghi',
        'tên tổ chức của quý vị:',
        '  SGS Vietnam Ltd.',
        '',
        'Thông tin tham chiếu:',
        `Vụ giám định: ${LEVEL2_COMMISSION_ID}`,
        `Hợp đồng:   ${LEVEL2_CONTRACT_ID}`,
        `Đợt:        ${LEVEL2_MILESTONE_ID}`,
        'Hàng hoá:   cà phê',
        'Nội dung:   chất lượng',
        '',
        'Vui lòng xác nhận bằng cách trả lời tới địa chỉ dưới đây, ghi số hồ sơ',
        'hoặc số việc của quý vị trong tiêu đề:',
        'level2-intake@agricontract.test',
        '',
        'Gửi báo cáo cuối cùng đồng thời tới cả ba địa chỉ dưới đây:',
        'AgriContract:',
        'level2-intake@agricontract.test',
        'Bên mua:',
        'buyer@level2.test',
        'Bên bán:',
        'seller@level2.test',
        '',
        'Ngày đề nghị nộp báo cáo:',
        '15/12/2026 10:00:00 (giờ Việt Nam)',
        '',
        'Phí giám định do quý vị thoả thuận trực tiếp; theo hợp đồng, bên thua',
        'tranh chấp chịu phí này.',
        '',
      ].join('\n'),
    );
  });

  it('names a quantity dispute', () => {
    const body = level2CommissionRequestBody({
      ...level2Command(),
      contractContext: {
        commodity: 'COFFEE',
        issueType: 'QUANTITY',
        contestedByRole: 'BUYER',
      },
    });

    expect(body).toContain('\nNội dung:   khối lượng\n');
  });

  it('holds no link into the platform: the organisation has no account', () => {
    expect(level2CommissionRequestBody(level2Command())).not.toMatch(
      /https?:|www\./,
    );
  });
});

describe('level2CommissionNoticeBody (level2-commission-notice/v2)', () => {
  it('tells the parties who contested, by whom and by when the report comes, that it is final, and that they can still end the dispute', () => {
    expect(level2CommissionNoticeBody(level2Command())).toBe(
      [
        'Bên bán phản đối quyết định Level 1.5 và chọn giám định Level 2',
        'bởi:',
        '  SGS Vietnam Ltd.',
        '',
        `Hợp đồng:   ${LEVEL2_CONTRACT_ID}`,
        `Đợt:        ${LEVEL2_MILESTONE_ID}`,
        'Nội dung:   chất lượng',
        '',
        'SGS Vietnam Ltd. gửi báo cáo trực tiếp cho bạn, bên kia và AgriContract.',
        '',
        'Hạn dự kiến nhận báo cáo:',
        '15/12/2026 10:00:00 (giờ Việt Nam)',
        '',
        'Kết quả giám định này là cuối cùng. Bên thua tranh chấp chịu phí giám',
        'định.',
        '',
        'Cho đến khi báo cáo được xác nhận, bạn vẫn có thể kết thúc tranh chấp',
        'bằng cách chấp nhận hoặc thoả thuận, trên trang của đợt giao.',
        '',
      ].join('\n'),
    );
  });

  it('names the buyer when the buyer contested', () => {
    const body = level2CommissionNoticeBody({
      ...level2Command(),
      contractContext: {
        commodity: 'COFFEE',
        issueType: 'QUANTITY',
        contestedByRole: 'BUYER',
      },
    });

    expect(body).toMatch(/^Bên mua phản đối quyết định Level 1\.5/);
    expect(body).toContain('\nNội dung:   khối lượng\n');
  });

  it('is neutral: no party is called at fault, and no address is quoted', () => {
    const body = level2CommissionNoticeBody(level2Command());

    expect(body).not.toMatch(/có lỗi|vi phạm|quy lỗi/i);
    expect(body).not.toContain('@');
  });
});

describe('both texts', () => {
  it.each([
    ['the request', level2CommissionRequestBody],
    ['the notice', level2CommissionNoticeBody],
  ])(
    '%s keeps every line within 76 characters, even with a long name and long addresses',
    (_text, body) => {
      for (const command of [level2Command(), LONG]) {
        for (const line of body(command).split('\n')) {
          expect(line.length).toBeLessThanOrEqual(76);
        }
      }
    },
  );

  /*
   * An address is never cut, so that it can be copied: alone on its line,
   * with no punctuation, it makes a line longer than 76 only when it is
   * itself longer, and that line holds nothing but the address.
   */
  it('puts each address alone on its line, and only an address over 76 characters exceeds the limit', () => {
    const intakeAddress = `${'level2-inspection-reports'.repeat(3)}@agricontract.example.test`;
    const buyerEmail = `${'procurement'.repeat(6)}@coffee-roaster.example.test`;
    const command: Level2CommissionRequestedCommand = {
      ...LONG,
      intakeAddress,
      buyer: { ...LONG.buyer, email: buyerEmail },
    };
    const addresses = [intakeAddress, buyerEmail, LONG.seller.email];

    const lines = level2CommissionRequestBody(command).split('\n');

    expect(lines.filter((line) => line === intakeAddress)).toHaveLength(2);
    expect(lines).toContain(buyerEmail);
    expect(lines).toContain(LONG.seller.email);
    for (const line of lines) {
      if (line.includes('@')) {
        expect(addresses).toContain(line);
      } else {
        expect(line.length).toBeLessThanOrEqual(76);
      }
    }
    expect(intakeAddress.length).toBeGreaterThan(76);
    expect(buyerEmail.length).toBeGreaterThan(76);
  });

  it('wrap a long organisation name, never cut it', () => {
    const body = level2CommissionNoticeBody(LONG);

    expect(body.replace(/\n\s*/g, ' ')).toContain(LONG.org);
  });

  /*
   * The name is the one recorded in the signed contract (#773 review): a
   * word longer than the line stays whole, alone on its indented line, and
   * every other line keeps the 76-column limit.
   */
  it.each([
    ['the request', level2CommissionRequestBody],
    ['the notice', level2CommissionNoticeBody],
  ])(
    '%s keeps a word of the name longer than 76 characters whole',
    (_text, body) => {
      const word = 'Kiemdinhchatluongnongsan'.repeat(4);
      const command: Level2CommissionRequestedCommand = {
        ...LONG,
        org: `Cong ty ${word} Viet Nam`,
      };

      const lines = body(command).split('\n');

      expect(word.length).toBeGreaterThan(76);
      expect(lines).toContain(`  ${word}`);
      expect(body(command).replace(/\n\s*/g, ' ')).toContain(command.org);
      for (const line of lines) {
        if (!line.includes(word)) {
          expect(line.length).toBeLessThanOrEqual(76);
        }
      }
    },
  );
});
