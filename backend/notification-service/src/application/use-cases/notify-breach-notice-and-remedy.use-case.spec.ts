import {
  FakeEmailPort,
  InMemoryNotificationLogRepository,
} from '../../../test/support/fakes';
import {
  ANCHOR_RECIPIENTS,
  BREACH_CASE_ID,
  DECISION_ID,
  DISPUTE_CONTRACT_ID,
  DISPUTE_MILESTONE_ID,
  EVIDENCE_FILE_IDS,
  breachNoticeCommand,
  contractCompletedPayload,
  remedyFinalizedCommand,
} from '../../../test/support/commands';
import {
  BREACH_REASON_CODES,
  type BreachNoticeRequestedCommand,
  type RemedyFinalizedRequestedCommand,
} from '../commands';
import { NotificationStatus } from '../../domain/notification-log';
import { COMMAND_KINDS } from '../notification-command-kinds';
import { NotificationSender } from '../notification-sender';
import {
  NotifyBreachNoticeUseCase,
  breachNoticeText,
} from './notify-breach-notice.use-case';
import {
  NotifyRemedyFinalizedUseCase,
  isNormalCompletion,
  remedyFinalizedText,
} from './notify-remedy-finalized.use-case';

function sender() {
  const logs = new InMemoryNotificationLogRepository();
  const email = new FakeEmailPort();
  return {
    logs,
    email,
    sender: new NotificationSender(logs, email, {
      logger: { error: () => undefined },
    }),
  };
}

const notice = (
  patch: Partial<BreachNoticeRequestedCommand> = {},
): BreachNoticeRequestedCommand => ({ ...breachNoticeCommand(), ...patch });

const remedy = (
  patch: Partial<RemedyFinalizedRequestedCommand> = {},
): RemedyFinalizedRequestedCommand => ({
  ...remedyFinalizedCommand(),
  ...patch,
});

const completion = (): RemedyFinalizedRequestedCommand => {
  const p = contractCompletedPayload();
  return remedy({
    breachCaseId: null,
    affectedMilestoneIds: [],
    finalBreachingRole: null,
    breachReasonCode: null,
    qualityDisposition: null,
    decisionSource: 'SYSTEM',
    penaltyEligible: false,
    reputationEligible: false,
    remedyLegs: p.remedyLegs as RemedyFinalizedRequestedCommand['remedyLegs'],
  });
};

const lineLengths = (body: string) =>
  body.split('\n').every((line) => line.length <= 76);

describe('NotifyBreachNoticeUseCase', () => {
  it('mails both parties breach-notice/v2, keyed by eventId, with their user ids', async () => {
    const { logs, email, sender: s } = sender();
    const command = notice();

    await new NotifyBreachNoticeUseCase(s).execute(command);

    expect(email.sent.map((m) => m.to)).toEqual(
      ANCHOR_RECIPIENTS.map((r) => r.email),
    );
    expect(email.sent[0].subject).toBe(
      `[AgriContract] Mở vụ việc vi phạm hợp đồng ${DISPUTE_CONTRACT_ID}`,
    );
    for (const r of ANCHOR_RECIPIENTS) {
      expect(
        logs.get({
          eventId: command.eventId,
          recipientEmail: r.email,
          notificationType: 'BREACH_NOTICE',
        }),
      ).toMatchObject({
        status: NotificationStatus.SENT,
        eventType: 'notification.breach_notice_requested',
        templateVersion: COMMAND_KINDS.breachNotice.templateVersion,
        recipientUserId: r.userId,
      });
    }
  });

  it('breach-notice/v2: the case, the reason in words, when it was reported, the evidence', () => {
    expect(breachNoticeText(notice())).toBe(
      [
        'Đây là thông báo chính thức: một vụ việc vi phạm đã được mở đối với',
        'hợp đồng của bạn trên AgriContract.',
        '',
        `Hợp đồng:    ${DISPUTE_CONTRACT_ID}`,
        `Vụ việc:     ${BREACH_CASE_ID}`,
        'Lý do:       SHORTFALL',
        '             (giao thiếu so với cam kết)',
        'Mức độ:      nghiêm trọng (MATERIAL)',
        'Thời điểm báo:',
        '02/12/2026 10:30:00 (giờ Việt Nam)',
        '',
        'Bằng chứng: 2 tệp',
        `- ${EVIDENCE_FILE_IDS[0]}`,
        `- ${EVIDENCE_FILE_IDS[1]}`,
        '',
        'Đây là cáo buộc, chưa phải quyết định: chưa ai bị phạt và không có',
        'khoản tiền nào bị chuyển vì cáo buộc này cho đến khi có quyết định.',
        'Bạn sẽ nhận email khi có quyết định.',
        '',
      ].join('\n'),
    );
  });

  it('counts a reference it does not show, and says when there is none', () => {
    expect(
      breachNoticeText(notice({ evidenceRefs: ['photo 1.jpg', 'f-1'] })),
    ).toContain('Bằng chứng: 2 tệp\n- f-1\n- 1 tệp khác không hiển thị ở đây');
    expect(breachNoticeText(notice({ evidenceRefs: [] }))).toContain(
      'Bằng chứng: chưa có tệp nào gắn vào vụ việc.',
    );
  });

  it.each(BREACH_REASON_CODES)(
    'reason %s stays within 76 characters',
    (code) => {
      expect(
        lineLengths(breachNoticeText(notice({ breachReasonCode: code }))),
      ).toBe(true);
    },
  );
});

describe('NotifyRemedyFinalizedUseCase', () => {
  it('mails both parties remedy-finalized/v2 for a decision', async () => {
    const { logs, email, sender: s } = sender();
    const command = remedy();

    await new NotifyRemedyFinalizedUseCase(s).execute(command);

    expect(email.sent.map((m) => m.to)).toEqual(
      ANCHOR_RECIPIENTS.map((r) => r.email),
    );
    expect(email.sent[0].subject).toBe(
      `[AgriContract] Quyết định về hợp đồng ${DISPUTE_CONTRACT_ID}`,
    );
    expect(
      logs.get({
        eventId: command.eventId,
        recipientEmail: ANCHOR_RECIPIENTS[0].email,
        notificationType: 'REMEDY_FINALIZED',
      }),
    ).toMatchObject({
      templateVersion: 'remedy-finalized/v2',
      status: NotificationStatus.SENT,
    });
  });

  it('mails contract-completed/v2 for the D94 normal completion', async () => {
    const { logs, email, sender: s } = sender();
    const command = completion();

    await new NotifyRemedyFinalizedUseCase(s).execute(command);

    expect(email.sent[0].subject).toBe(
      `[AgriContract] Mọi đợt của hợp đồng ${DISPUTE_CONTRACT_ID} đã tất toán`,
    );
    expect(
      logs.get({
        eventId: command.eventId,
        recipientEmail: ANCHOR_RECIPIENTS[1].email,
        notificationType: 'CONTRACT_COMPLETED',
      }),
    ).toMatchObject({ templateVersion: 'contract-completed/v2' });
  });

  it('tells the normal completion apart from every other no-fault SYSTEM decision', () => {
    expect(isNormalCompletion(completion())).toBe(true);
    expect(
      isNormalCompletion({ ...completion(), breachReasonCode: 'MUTUAL_EXIT' }),
    ).toBe(false);
    expect(
      isNormalCompletion({
        ...completion(),
        affectedMilestoneIds: [DISPUTE_MILESTONE_ID],
      }),
    ).toBe(false);
    expect(
      isNormalCompletion({ ...completion(), decisionSource: 'MUTUAL' }),
    ).toBe(false);
    expect(
      isNormalCompletion({ ...completion(), breachCaseId: BREACH_CASE_ID }),
    ).toBe(false);
    expect(
      isNormalCompletion({ ...completion(), qualityDisposition: 'CONFORMING' }),
    ).toBe(false);
    expect(isNormalCompletion(remedy())).toBe(false);
  });

  it('remedy-finalized/v2 for a fault: who is responsible, why, and each transfer with its receiver', () => {
    expect(remedyFinalizedText(remedy())).toBe(
      [
        'Đã có quyết định về hợp đồng của bạn trên AgriContract: bên bán',
        'có lỗi.',
        '',
        `Hợp đồng:     ${DISPUTE_CONTRACT_ID}`,
        `Quyết định:   ${DECISION_ID}`,
        `Vụ việc:      ${BREACH_CASE_ID}`,
        'Các đợt:',
        `- ${DISPUTE_MILESTONE_ID}`,
        'Người quyết định: trọng tài',
        'Bên có lỗi:   Bên bán',
        'Lý do:        SHORTFALL',
        '              (giao thiếu so với cam kết)',
        'Phạt:         có',
        'Uy tín:       bị ảnh hưởng',
        '',
        'Tiền, theo quyết định (mỗi dòng ghi bên nhận):',
        '- 90.000.000,00 ₫ cho bên bán:',
        '  thanh toán, từ tiền của đợt',
        '- 5.520.000,00 ₫ cho bên mua:',
        '  mất tiền cọc, từ tiền cọc của bên bán',
        '',
        'Nền tảng thực hiện các khoản chuyển này.',
        '',
      ].join('\n'),
    );
  });

  const NO_NEW_BREACH = [
    'Quyết định này không ghi nhận vi phạm mới và không thay đổi quyết định',
    'nào trước đó của hợp đồng.',
  ];
  const CLOSES_ON_RECONCILIATION = [
    'Hợp đồng chưa đóng. Hợp đồng đóng khi nền tảng xác nhận mọi khoản tiền',
    'của hợp đồng đã xử lý xong, kể cả tiền của đợt cuối và các khoản chuyển',
    'trước đó còn đang chờ.',
  ];

  it('contract-completed/v2: no new breach, deposits returned, closure awaits reconciliation', () => {
    const body = remedyFinalizedText(completion());

    expect(body).toBe(
      [
        'Mọi đợt của hợp đồng trên AgriContract đã tất toán, và nền tảng đã ra',
        'quyết định hoàn tất.',
        '',
        `Hợp đồng:   ${DISPUTE_CONTRACT_ID}`,
        `Quyết định: ${DECISION_ID}`,
        '',
        ...NO_NEW_BREACH,
        '',
        'Quyết định này hoàn lại tiền cọc hợp đồng còn đang phong tỏa.',
        'Tiền, theo quyết định (mỗi dòng ghi bên nhận):',
        '- 11.040.000,00 ₫ cho bên mua:',
        '  hoàn tiền, từ tiền cọc của bên mua',
        '- 5.520.000,00 ₫ cho bên bán:',
        '  thanh toán, từ tiền cọc của bên bán',
        '',
        'Nền tảng thực hiện các khoản chuyển này.',
        '',
        ...CLOSES_ON_RECONCILIATION,
        '',
      ].join('\n'),
    );
    expect(body).not.toMatch(
      /hợp đồng đã đóng|đã hoàn thành|Không bên nào vi phạm/,
    );
  });

  it('contract-completed/v2 with no deposit left: no transfer, still not closed', () => {
    const body = remedyFinalizedText({ ...completion(), remedyLegs: [] });

    expect(body).toBe(
      [
        'Mọi đợt của hợp đồng trên AgriContract đã tất toán, và nền tảng đã ra',
        'quyết định hoàn tất.',
        '',
        `Hợp đồng:   ${DISPUTE_CONTRACT_ID}`,
        `Quyết định: ${DECISION_ID}`,
        '',
        ...NO_NEW_BREACH,
        '',
        'Hợp đồng không còn tiền cọc nào đang phong tỏa, nên quyết định này không',
        'làm chuyển khoản tiền nào.',
        '',
        ...CLOSES_ON_RECONCILIATION,
        '',
      ].join('\n'),
    );
    expect(body).not.toMatch(
      /hợp đồng đã đóng|đã hoàn thành|Không bên nào vi phạm/,
    );
  });

  it('a quality resolution shows the disposition with the final attribution', () => {
    const body = remedyFinalizedText(
      remedy({
        finalBreachingRole: null,
        breachReasonCode: null,
        qualityDisposition: 'PARTIALLY_CONFORMING',
        decisionSource: 'INSPECTOR_L1_5',
        penaltyEligible: false,
        reputationEligible: false,
        remedyLegs: [],
      }),
    );

    expect(body).toContain(
      'Tranh chấp về hợp đồng của bạn trên AgriContract đã được quyết định\ndựa trên chất lượng hàng.',
    );
    expect(body).toContain(
      'Chất lượng:   đạt một phần (một phần hàng đúng hợp đồng)',
    );
    expect(body).toContain('Bên có lỗi:   không bên nào');
    expect(body).toContain('Lý do:        không có');
    expect(body).toContain('Người quyết định: giám định Level 1.5');
    expect(body).toContain('Quyết định này không làm chuyển khoản tiền nào.');
  });

  it('a no-fault decision on the whole contract says so', () => {
    const body = remedyFinalizedText(
      remedy({
        breachCaseId: null,
        affectedMilestoneIds: [],
        finalBreachingRole: null,
        breachReasonCode: 'MUTUAL_EXIT',
        decisionSource: 'MUTUAL',
        penaltyEligible: false,
        reputationEligible: false,
      }),
    );

    expect(body).toContain('Không bên\nnào có lỗi.');
    expect(body).toContain('Các đợt:     toàn bộ hợp đồng');
    expect(body).toContain('Vụ việc:      không có');
    expect(body).toContain('Người quyết định: hai bên, theo thoả thuận');
  });

  it.each(BREACH_REASON_CODES)(
    'reason %s stays within 76 characters',
    (code) => {
      expect(
        lineLengths(
          remedyFinalizedText(
            remedy({
              breachReasonCode: code,
              remedyLegs: [
                {
                  remedyLegId: DISPUTE_MILESTONE_ID,
                  remedyType: 'DAMAGES_COMPENSATION',
                  fundType: 'MILESTONE_PAYMENT',
                  role: 'BUYER',
                  amount: '9999999999999999.99',
                },
              ],
            }),
          ),
        ),
      ).toBe(true);
    },
  );
});
