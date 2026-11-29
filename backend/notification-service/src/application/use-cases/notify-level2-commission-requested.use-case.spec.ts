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

const REQUEST_SUBJECT = `[AgriContract] Level 2 inspection request – contract ${LEVEL2_CONTRACT_ID}`;
const NOTICE_SUBJECT = `[AgriContract] Level 2 inspection requested – contract ${LEVEL2_CONTRACT_ID}`;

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

describe('level2CommissionRequestBody (level2-commission-request/v1)', () => {
  it('asks the organisation for the inspection: the case, where to acknowledge, who gets the report, by when, and the fee', () => {
    expect(level2CommissionRequestBody(level2Command())).toBe(
      [
        'AgriContract requests a Level 2 inspection under a signed contract that',
        'names your organisation:',
        '  SGS Vietnam Ltd.',
        '',
        'Reference:',
        `Commission: ${LEVEL2_COMMISSION_ID}`,
        `Contract:   ${LEVEL2_CONTRACT_ID}`,
        `Milestone:  ${LEVEL2_MILESTONE_ID}`,
        'Commodity:  coffee',
        'Issue type: quality',
        '',
        'Please acknowledge by replying to the address below, with your own case',
        'or job number in the subject:',
        'level2-intake@agricontract.test',
        '',
        'Send the final report at the same time to all three addresses below:',
        'AgriContract:',
        'level2-intake@agricontract.test',
        'The buyer:',
        'buyer@level2.test',
        'The seller:',
        'seller@level2.test',
        '',
        'Requested report date:',
        '2026-12-15 10:00:00 Vietnam time (2026-12-15T03:00:00.000Z UTC)',
        '',
        'The inspection fee is agreed with you directly; under the contract it is',
        'borne by the party that loses the dispute.',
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

    expect(body).toContain('\nIssue type: quantity\n');
  });

  it('holds no link into the platform: the organisation has no account', () => {
    expect(level2CommissionRequestBody(level2Command())).not.toMatch(
      /https?:|www\./,
    );
  });
});

describe('level2CommissionNoticeBody (level2-commission-notice/v1)', () => {
  it('tells the parties who contested, by whom and by when the report comes, that it is final, and that they can still end the dispute', () => {
    expect(level2CommissionNoticeBody(level2Command())).toBe(
      [
        'The seller contested the Level 1.5 decision and chose a Level 2',
        'inspection by:',
        '  SGS Vietnam Ltd.',
        '',
        `Contract:   ${LEVEL2_CONTRACT_ID}`,
        `Milestone:  ${LEVEL2_MILESTONE_ID}`,
        'Issue type: quality',
        '',
        'SGS Vietnam Ltd. sends its report directly to you, the other party and',
        'AgriContract.',
        '',
        'The report is expected by:',
        '2026-12-15 10:00:00 Vietnam time (2026-12-15T03:00:00.000Z UTC)',
        '',
        'The result of this inspection is final. The inspection fee is borne by',
        'the party that loses the dispute.',
        '',
        'Until the report is confirmed you can still end the dispute by conceding',
        'or by agreement, on the milestone page.',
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

    expect(body).toMatch(/^The buyer contested the Level 1\.5 decision/);
    expect(body).toContain('\nIssue type: quantity\n');
  });

  it('is neutral: no party is called at fault, and no address is quoted', () => {
    const body = level2CommissionNoticeBody(level2Command());

    expect(body).not.toMatch(/fault|breach|guilty|responsible/i);
    expect(body).not.toContain('@');
  });
});

describe('both texts', () => {
  it.each([
    ['the request', level2CommissionRequestBody],
    ['the notice', level2CommissionNoticeBody],
  ])(
    '%s keeps every line within 76 ASCII characters, even with a long name and long addresses',
    (_text, body) => {
      for (const command of [level2Command(), LONG]) {
        for (const line of body(command).split('\n')) {
          expect(line.length).toBeLessThanOrEqual(76);
          expect(line).toMatch(/^[\x20-\x7e]*$/);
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
