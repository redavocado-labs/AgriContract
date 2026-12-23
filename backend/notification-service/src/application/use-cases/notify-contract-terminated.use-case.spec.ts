import {
  FakeEmailPort,
  InMemoryNotificationLogRepository,
} from '../../../test/support/fakes';
import {
  ANCHOR_RECIPIENTS,
  WITHDRAW_RECIPIENT,
  terminatedCommand,
} from '../../../test/support/commands';
import { NotificationStatus } from '../../domain/notification-log';
import {
  TERMINATION_TYPES,
  type ContractTerminatedRequestedCommand,
  type TerminationType,
} from '../commands';
import { COMMAND_KINDS } from '../notification-command-kinds';
import { NotificationSender } from '../notification-sender';
import {
  NotifyContractTerminatedUseCase,
  mutualTerminationBody,
  offerWithdrawnBody,
  terminationForBreachBody,
  unsupportedTermination,
} from './notify-contract-terminated.use-case';

const KIND = COMMAND_KINDS.offerWithdrawn;

/** The offer expired (D139): SYSTEM, both parties. */
const expiredCommand = (): ContractTerminatedRequestedCommand => ({
  ...terminatedCommand(),
  requestedBy: 'SYSTEM',
  recipients: ANCHOR_RECIPIENTS.map((r) => ({ ...r })),
});

function setup() {
  const logs = new InMemoryNotificationLogRepository();
  const email = new FakeEmailPort();
  const useCase = new NotifyContractTerminatedUseCase(
    new NotificationSender(logs, email, {
      logger: { error: () => undefined },
    }),
  );
  return { logs, email, useCase };
}

describe('NotifyContractTerminatedUseCase, WITHDRAW_OFFER', () => {
  it('emails the other party, with the contract in the subject', async () => {
    const { email, useCase } = setup();
    const command = terminatedCommand();

    await useCase.execute(command);

    expect(email.sent).toEqual([
      {
        to: WITHDRAW_RECIPIENT.email,
        subject: `[AgriContract] Đề nghị của hợp đồng ${command.contractId} đã bị rút`,
        body: offerWithdrawnBody(command),
      },
    ]);
  });

  it('records the row with its type, template version and platform id', async () => {
    const { logs, useCase } = setup();
    const command = terminatedCommand();

    await useCase.execute(command);

    expect(
      logs.get({
        eventId: command.eventId,
        recipientEmail: WITHDRAW_RECIPIENT.email,
        notificationType: KIND.notificationType,
      }),
    ).toMatchObject({
      status: NotificationStatus.SENT,
      eventType: 'notification.contract_terminated_requested',
      notificationType: 'OFFER_WITHDRAWN',
      templateVersion: 'offer-withdrawn/v3',
      recipientUserId: WITHDRAW_RECIPIENT.userId,
    });
  });

  it('emails both parties that the offer expired when SYSTEM withdrew it', async () => {
    const { email, logs, useCase } = setup();
    const command = expiredCommand();

    await useCase.execute(command);

    const subject = `[AgriContract] Đề nghị của hợp đồng ${command.contractId} đã hết hạn`;
    const body = offerWithdrawnBody(command);
    expect(email.sent).toEqual(
      ANCHOR_RECIPIENTS.map(({ email: to }) => ({ to, subject, body })),
    );
    for (const { email: recipientEmail } of ANCHOR_RECIPIENTS) {
      expect(
        logs.get({
          eventId: command.eventId,
          recipientEmail,
          notificationType: 'OFFER_WITHDRAWN',
        }),
      ).toMatchObject({
        status: NotificationStatus.SENT,
        templateVersion: 'offer-withdrawn/v3',
      });
    }
  });

  it('a redelivery of the same command sends nothing twice', async () => {
    const { email, useCase } = setup();

    await useCase.execute(terminatedCommand());
    await useCase.execute(terminatedCommand());

    expect(email.sent).toHaveLength(1);
  });

  it('a failure rethrows and the redelivery sends it', async () => {
    const { email, useCase } = setup();
    email.failFor.add(WITHDRAW_RECIPIENT.email);

    await expect(useCase.execute(terminatedCommand())).rejects.toThrow();
    expect(email.sent).toHaveLength(0);

    email.failFor.clear();
    await useCase.execute(terminatedCommand());
    expect(email.sent).toHaveLength(1);
  });

  it('mails nothing for a command it has no template for', async () => {
    const { email, useCase } = setup();

    await expect(
      useCase.execute({
        ...terminatedCommand(),
        terminationType: 'TERMINATION_FOR_FORCE_MAJEURE',
      }),
    ).rejects.toThrow(
      'TERMINATION_FOR_FORCE_MAJEURE has no email template yet',
    );
    expect(email.sent).toHaveLength(0);
  });
});

describe('unsupportedTermination', () => {
  it('accepts a withdrawal by either party, and by SYSTEM for an expired offer', () => {
    for (const requestedBy of ['BUYER', 'SELLER', 'SYSTEM'] as const) {
      expect(
        unsupportedTermination({ ...terminatedCommand(), requestedBy }),
      ).toBeNull();
    }
  });

  it.each(
    TERMINATION_TYPES.filter(
      (t) =>
        t !== 'WITHDRAW_OFFER' &&
        t !== 'MUTUAL_TERMINATION' &&
        t !== 'TERMINATION_FOR_BREACH',
    ),
  )(
    'refuses %s, which has no template yet',
    (terminationType: TerminationType) => {
      expect(
        unsupportedTermination({ ...terminatedCommand(), terminationType }),
      ).toBe(
        `terminationType ${terminationType} has no email template yet (#278)`,
      );
    },
  );
});

describe('offerWithdrawnBody (offer-withdrawn/v3)', () => {
  const command = terminatedCommand();

  it('says who withdrew, that the contract cannot be signed, nobody is penalised and the quantity goes back', () => {
    expect(offerWithdrawnBody(command)).toBe(
      [
        'Bên mua đã rút đề nghị của hợp đồng',
        `${command.contractId}.`,
        '',
        'Đề nghị đã được rút trước khi đủ chữ ký của hai bên, nên hợp đồng',
        'không thể ký được nữa và sẽ không có hiệu lực.',
        '',
        'Không bên nào bị phạt: chưa có tiền cọc nào được phong tỏa, nên không có',
        'khoản tiền nào bị chuyển. Khối lượng đã giữ chỗ được trả lại cho tin',
        'đăng bán.',
        '',
      ].join('\n'),
    );
  });

  it('names the seller when the seller withdrew', () => {
    expect(offerWithdrawnBody({ ...command, requestedBy: 'SELLER' })).toMatch(
      /^Bên bán đã rút đề nghị của hợp đồng\n/,
    );
  });

  it('says an expired offer passed its validity, naming no party and no number of days', () => {
    const body = offerWithdrawnBody(expiredCommand());

    expect(body).toBe(
      [
        'Đề nghị của hợp đồng dưới đây đã hết hạn:',
        `${command.contractId}.`,
        '',
        'Đề nghị đã quá thời hạn hiệu lực mà chưa đủ chữ ký của hai bên, nên',
        'hợp đồng không thể ký được nữa và sẽ không có hiệu lực.',
        '',
        'Không bên nào bị phạt: chưa có tiền cọc nào được phong tỏa, nên không có',
        'khoản tiền nào bị chuyển. Khối lượng đã giữ chỗ được trả lại cho tin',
        'đăng bán.',
        '',
      ].join('\n'),
    );
    expect(body).not.toMatch(/bên mua|bên bán|SYSTEM|\d+ ngày/i);
  });

  it('keeps every line within 76 characters', () => {
    for (const requestedBy of ['BUYER', 'SELLER', 'SYSTEM'] as const) {
      for (const line of offerWithdrawnBody({ ...command, requestedBy }).split(
        '\n',
      )) {
        expect(line.length).toBeLessThanOrEqual(76);
      }
    }
  });
});

const MILESTONE_ID = '5f6a7b8c-9d0e-4f1a-8b2c-4d5e6f7a8b9c';
const DECISION_ID = '0a1b2c3d-4e5f-4a6b-8c7d-9e0f1a2b3c4d';
const CASE_ID = '1b2c3d4e-5f6a-4b7c-9d8e-0f1a2b3c4d5e';

/** Both parties agreed; the buyer confirmed, and every lock goes back. */
const mutualCommand = (): ContractTerminatedRequestedCommand => ({
  ...terminatedCommand(),
  recipients: ANCHOR_RECIPIENTS.map((r) => ({ ...r })),
  terminationType: 'MUTUAL_TERMINATION',
  requestedBy: 'BUYER',
  breachReasonCode: 'MUTUAL_EXIT',
  remedyDecisionId: DECISION_ID,
  remedyLegs: [
    {
      remedyLegId: '6a7b8c9d-0e1f-4a2b-9c3d-5e6f7a8b9c0d',
      remedyType: 'PAYMENT_REFUND',
      fundType: 'BUYER_DEPOSIT',
      role: 'BUYER',
      amount: '15000000.00',
    },
    {
      remedyLegId: '7b8c9d0e-1f2a-4b3c-8d4e-6f7a8b9c0d1e',
      remedyType: 'PAYMENT_REFUND',
      fundType: 'SELLER_DEPOSIT',
      role: 'SELLER',
      amount: '5000000.00',
    },
    {
      remedyLegId: '8c9d0e1f-2a3b-4c4d-9e5f-7a8b9c0d1e2f',
      remedyType: 'PAYMENT_REFUND',
      fundType: 'MILESTONE_PAYMENT',
      role: 'BUYER',
      amount: '45000000.00',
    },
  ],
});

/** The seller did not deliver; the buyer asked to terminate. */
const breachCommand = (): ContractTerminatedRequestedCommand => ({
  ...terminatedCommand(),
  recipients: ANCHOR_RECIPIENTS.map((r) => ({ ...r })),
  terminationType: 'TERMINATION_FOR_BREACH',
  requestedBy: 'BUYER',
  finalBreachingRole: 'SELLER',
  breachReasonCode: 'NON_DELIVERY',
  remedyDecisionId: DECISION_ID,
  breachCaseId: CASE_ID,
  affectedMilestoneIds: [MILESTONE_ID],
  remedyLegs: [
    {
      remedyLegId: '9d0e1f2a-3b4c-4d5e-8f6a-8b9c0d1e2f3a',
      remedyType: 'DEPOSIT_FORFEITURE',
      fundType: 'SELLER_DEPOSIT',
      role: 'BUYER',
      amount: '5000000.00',
    },
    {
      remedyLegId: '0e1f2a3b-4c5d-4e6f-9a7b-9c0d1e2f3a4b',
      remedyType: 'PAYMENT_REFUND',
      fundType: 'MILESTONE_PAYMENT',
      role: 'BUYER',
      amount: '45000000.00',
    },
  ],
});

describe.each([
  [
    'MUTUAL_TERMINATION',
    mutualCommand,
    COMMAND_KINDS.mutualTermination,
    'CONTRACT_MUTUAL_TERMINATION',
    'contract-mutual-termination/v2',
    (id: string) => `[AgriContract] Hợp đồng ${id} chấm dứt theo thoả thuận`,
  ],
  [
    'TERMINATION_FOR_BREACH',
    breachCommand,
    COMMAND_KINDS.terminationForBreach,
    'CONTRACT_TERMINATED_FOR_BREACH',
    'contract-terminated-for-breach/v2',
    (id: string) => `[AgriContract] Hợp đồng ${id} bị chấm dứt do vi phạm`,
  ],
] as const)(
  'NotifyContractTerminatedUseCase, %s',
  (_type, command, kind, notificationType, templateVersion, subject) => {
    it('emails every recipient the command names, with the contract in the subject', async () => {
      const { email, useCase } = setup();

      await useCase.execute(command());

      expect(email.sent.map((m) => m.to)).toEqual(
        ANCHOR_RECIPIENTS.map((r) => r.email),
      );
      for (const sent of email.sent) {
        expect(sent.subject).toBe(subject(command().contractId));
      }
    });

    it('records a row per recipient with its own type and template version', async () => {
      const { logs, useCase } = setup();

      await useCase.execute(command());

      for (const recipient of ANCHOR_RECIPIENTS) {
        expect(
          logs.get({
            eventId: command().eventId,
            recipientEmail: recipient.email,
            notificationType: kind.notificationType,
          }),
        ).toMatchObject({
          status: NotificationStatus.SENT,
          eventType: 'notification.contract_terminated_requested',
          notificationType,
          templateVersion,
          recipientUserId: recipient.userId,
        });
      }
    });

    it('a redelivery sends each recipient once', async () => {
      const { email, useCase } = setup();

      await useCase.execute(command());
      await useCase.execute(command());

      expect(email.sent).toHaveLength(ANCHOR_RECIPIENTS.length);
    });

    it('a failure for one recipient rethrows, and the redelivery mails only that one', async () => {
      const { email, useCase } = setup();
      const seller = ANCHOR_RECIPIENTS[1].email;
      email.failFor.add(seller);

      await expect(useCase.execute(command())).rejects.toThrow();
      email.failFor.clear();
      await useCase.execute(command());

      expect(email.sent.map((m) => m.to)).toEqual([
        ANCHOR_RECIPIENTS[0].email,
        seller,
      ]);
    });
  },
);

describe('unsupportedTermination, D105 types', () => {
  it('accepts a mutual termination and a breach termination as sent', () => {
    expect(unsupportedTermination(mutualCommand())).toBeNull();
    expect(unsupportedTermination(breachCommand())).toBeNull();
  });

  it('refuses a mutual termination that names a party at fault', () => {
    expect(
      unsupportedTermination({
        ...mutualCommand(),
        finalBreachingRole: 'SELLER',
      }),
    ).toMatch(/^MUTUAL_TERMINATION with a finalBreachingRole has no email/);
  });

  it('refuses a breach termination with no party at fault, whoever asked for it', () => {
    for (const requestedBy of ['BUYER', 'SELLER', 'SYSTEM'] as const) {
      expect(
        unsupportedTermination({
          ...breachCommand(),
          requestedBy,
          finalBreachingRole: null,
        }),
      ).toMatch(/^TERMINATION_FOR_BREACH without a finalBreachingRole/);
    }
  });
});

describe('mutualTerminationBody (contract-mutual-termination/v2)', () => {
  it('says nobody is at fault, what ends, and that each lock goes back to its owner', () => {
    const command = mutualCommand();

    expect(mutualTerminationBody(command)).toBe(
      [
        'Hai bên đã thoả thuận chấm dứt hợp đồng trên AgriContract',
        `${command.contractId}.`,
        '',
        'Không bên nào có lỗi: không áp dụng phạt, không mất tiền cọc và uy tín',
        'của hai bên không bị ảnh hưởng.',
        '',
        'Chấm dứt: mọi đợt của hợp đồng chưa tất toán',
        'Các đợt đã tất toán giữ nguyên.',
        '',
        'Tiền cọc và tiền đợt đang phong tỏa (nếu có) đã được trả lại cho bên đã nộp',
        '(mỗi dòng ghi bên nhận):',
        '- 15.000.000,00 ₫ cho bên mua:',
        '  hoàn tiền, từ tiền cọc của bên mua',
        '- 5.000.000,00 ₫ cho bên bán:',
        '  hoàn tiền, từ tiền cọc của bên bán',
        '- 45.000.000,00 ₫ cho bên mua:',
        '  hoàn tiền, từ tiền của đợt',
        '',
        'Các khoản chuyển này đã hoàn tất: hợp đồng không còn khoản tiền nào',
        'bị phong tỏa.',
        '',
      ].join('\n'),
    );
  });

  it('names neither party, whoever proposed or confirmed', () => {
    for (const requestedBy of ['BUYER', 'SELLER', 'SYSTEM'] as const) {
      const body = mutualTerminationBody({
        ...mutualCommand(),
        requestedBy,
        remedyLegs: [],
      });
      expect(body).not.toMatch(/bên (mua|bán)/i);
      expect(body).not.toContain('SYSTEM');
    }
  });

  it('says no money moves when nothing was locked', () => {
    expect(
      mutualTerminationBody({ ...mutualCommand(), remedyLegs: [] }),
    ).toContain(
      '\nHợp đồng không còn khoản tiền nào đang phong tỏa, nên không có khoản tiền\nnào bị chuyển.\n',
    );
  });

  it('lists the milestones it ends when the command names them', () => {
    expect(
      mutualTerminationBody({
        ...mutualCommand(),
        affectedMilestoneIds: [MILESTONE_ID],
      }),
    ).toContain(`\nCác đợt bị chấm dứt:\n- ${MILESTONE_ID}\n`);
  });
});

describe('terminationForBreachBody (contract-terminated-for-breach/v2)', () => {
  it('names the party at fault, the reason, the case, the decision, what ends and the money', () => {
    const command = breachCommand();

    expect(terminationForBreachBody(command)).toBe(
      [
        'Hợp đồng của bạn trên AgriContract đã bị chấm dứt do vi phạm. Quyết',
        'định xác định bên bán có lỗi.',
        '',
        `Hợp đồng:     ${command.contractId}`,
        'Bên có lỗi:   Bên bán',
        'Lý do:        NON_DELIVERY',
        '              (không giao hàng)',
        `Vụ việc:      ${CASE_ID}`,
        `Quyết định:   ${DECISION_ID}`,
        '',
        'Các đợt bị chấm dứt:',
        `- ${MILESTONE_ID}`,
        'Các đợt đã tất toán giữ nguyên.',
        '',
        'Tiền, theo quyết định (mỗi dòng ghi bên nhận):',
        '- 5.000.000,00 ₫ cho bên mua:',
        '  mất tiền cọc, từ tiền cọc của bên bán',
        '- 45.000.000,00 ₫ cho bên mua:',
        '  hoàn tiền, từ tiền của đợt',
        '',
        'Các khoản chuyển này đã hoàn tất: hợp đồng không còn khoản tiền nào',
        'bị phong tỏa.',
        '',
      ].join('\n'),
    );
  });

  it.each([
    ['the buyer asked, the seller is at fault', 'BUYER', 'SELLER', 'bên bán'],
    ['the seller asked, the seller is at fault', 'SELLER', 'SELLER', 'bên bán'],
    ['the seller asked, the buyer is at fault', 'SELLER', 'BUYER', 'bên mua'],
    ['the platform asked, the buyer is at fault', 'SYSTEM', 'BUYER', 'bên mua'],
  ] as const)(
    'names the party from finalBreachingRole, never requestedBy: %s',
    (_case, requestedBy, finalBreachingRole, named) => {
      const body = terminationForBreachBody({
        ...breachCommand(),
        requestedBy,
        finalBreachingRole,
        breachReasonCode: 'FUNDING_FAILURE',
        remedyLegs: [],
      });

      expect(body).toContain(`\nđịnh xác định ${named} có lỗi.\n`);
      expect(body).toContain(
        `\nBên có lỗi:   ${named.charAt(0).toUpperCase()}${named.slice(1)}\n`,
      );
      expect(body).not.toContain('SYSTEM');
    },
  );

  it('shows what the command leaves empty as none', () => {
    const body = terminationForBreachBody({
      ...breachCommand(),
      breachReasonCode: null,
      breachCaseId: null,
      remedyDecisionId: null,
      affectedMilestoneIds: [],
      remedyLegs: [],
    });

    expect(body).toContain(
      [
        'Lý do:        không có',
        'Vụ việc:      không có',
        'Quyết định:   không có',
        '',
        'Chấm dứt: mọi đợt của hợp đồng chưa tất toán',
      ].join('\n'),
    );
    expect(body).toContain(
      '\nViệc chấm dứt này không làm chuyển khoản tiền nào.\n',
    );
  });

  it('refuses to render without a party at fault', () => {
    expect(() =>
      terminationForBreachBody({
        ...breachCommand(),
        finalBreachingRole: null,
      }),
    ).toThrow('needs finalBreachingRole');
  });
});

describe('D105 termination bodies', () => {
  it('keep every line within 76 characters', () => {
    const longest: ContractTerminatedRequestedCommand = {
      ...breachCommand(),
      breachReasonCode: 'PRODUCTION_SHOCK_NON_FM',
      remedyLegs: breachCommand().remedyLegs.map((leg) => ({
        ...leg,
        amount: '9999999999999999.99',
        fundType: 'MILESTONE_PAYMENT',
        remedyType: 'DAMAGES_COMPENSATION',
      })),
    };
    for (const body of [
      mutualTerminationBody(mutualCommand()),
      terminationForBreachBody(longest),
    ]) {
      for (const line of body.split('\n')) {
        expect(line.length).toBeLessThanOrEqual(76);
      }
    }
  });
});
