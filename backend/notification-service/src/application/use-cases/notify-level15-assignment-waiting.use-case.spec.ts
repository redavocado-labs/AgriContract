import {
  FakeEmailPort,
  InMemoryNotificationLogRepository,
} from '../../../test/support/fakes';
import {
  OPERATOR_EMAIL,
  WAITING_CONTRACT_ID,
  WAITING_MILESTONE_ID,
  waitingCommand,
} from '../../../test/support/commands';
import type {
  Level15AssignmentWaitingRequestedCommand,
  Level15WaitingStage,
} from '../commands';
import { NotificationStatus } from '../../domain/notification-log';
import { COMMAND_KINDS } from '../notification-command-kinds';
import { OperatorEmailNotConfiguredError } from '../notification-errors';
import { NotificationSender } from '../notification-sender';
import {
  NotifyLevel15AssignmentWaitingUseCase,
  level15AssignmentWaitingBody,
} from './notify-level15-assignment-waiting.use-case';

function setup(operatorEmail: string | null = OPERATOR_EMAIL) {
  const logs = new InMemoryNotificationLogRepository();
  const email = new FakeEmailPort();
  const useCase = new NotifyLevel15AssignmentWaitingUseCase(
    new NotificationSender(logs, email, {
      logger: { error: () => undefined },
    }),
    operatorEmail,
  );
  return { logs, email, useCase };
}

/** The same wait at a later stage: a new command, so a new eventId. */
const at = (
  stage: Level15WaitingStage,
  eventId: string,
): Level15AssignmentWaitingRequestedCommand => ({
  ...waitingCommand(),
  stage,
  eventId,
});

const STILL = at('STILL_WAITING', '0a1b2c3d-4e5f-4a6b-8c7d-9e0f1a2b3c4d');
const ASSIGNED = at('ASSIGNED', '9f8e7d6c-5b4a-4c3d-8e2f-1a0b9c8d7e6f');
const CANCELLED = at('CANCELLED', '6e5d4c3b-2a19-4f08-9e7d-6c5b4a392817');

describe('NotifyLevel15AssignmentWaitingUseCase', () => {
  it.each([
    [
      'WAITING_STARTED',
      waitingCommand(),
      'Yêu cầu giám định Level 1.5 đang chờ giám định viên',
      COMMAND_KINDS.level15WaitingStarted,
    ],
    [
      'STILL_WAITING',
      STILL,
      'Yêu cầu giám định Level 1.5 vẫn đang chờ giám định viên',
      COMMAND_KINDS.level15StillWaiting,
    ],
    [
      'ASSIGNED',
      ASSIGNED,
      'Yêu cầu giám định Level 1.5 đang chờ đã có giám định viên',
      COMMAND_KINDS.level15AssignedAfterWait,
    ],
    [
      'CANCELLED',
      CANCELLED,
      'Yêu cầu giám định Level 1.5 đang chờ đã bị huỷ',
      COMMAND_KINDS.level15WaitingCancelled,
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
        eventType: 'notification.level1_5_assignment_waiting_requested',
        notificationType: kind.notificationType,
        templateVersion: kind.templateVersion,
        // An operator address, not a platform account.
        recipientUserId: null,
      });
    },
  );

  it('the three stages of one wait are three emails', async () => {
    const { email, useCase } = setup();

    await useCase.execute(waitingCommand());
    await useCase.execute(STILL);
    await useCase.execute(ASSIGNED);

    expect(email.sent).toHaveLength(3);
  });

  it('a redelivery of the same command sends nothing twice', async () => {
    const { email, useCase } = setup();

    await useCase.execute(waitingCommand());
    await useCase.execute(waitingCommand());

    expect(email.sent).toHaveLength(1);
  });

  it('a failure rethrows and the redelivery sends it', async () => {
    const { email, useCase } = setup();
    email.failFor.add(OPERATOR_EMAIL);

    await expect(useCase.execute(waitingCommand())).rejects.toThrow();
    expect(email.sent).toHaveLength(0);

    email.failFor.clear();
    await useCase.execute(waitingCommand());
    expect(email.sent).toHaveLength(1);
  });

  it('without an operator address, fails naming OPERATOR_EMAIL and records nothing', async () => {
    const { logs, email, useCase } = setup(null);
    const command = waitingCommand();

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

describe('level15AssignmentWaitingBody', () => {
  const DETAILS = [
    `Hợp đồng:  ${WAITING_CONTRACT_ID}`,
    `Đợt:       ${WAITING_MILESTONE_ID}`,
    'Chờ từ:',
    '16/11/2026 10:00:00 (giờ Việt Nam)',
  ];
  const WHAT_TO_DO = [
    'Bạn có thể:',
    '- Đề nghị quản trị viên tạo thêm tài khoản INSPECTOR. Yêu cầu được giao',
    '  tự động, ngẫu nhiên, ngay khi có giám định viên đủ điều kiện.',
    '- Không tự chọn giám định viên: không có cách giao thủ công.',
  ];

  it('WAITING_STARTED (level1-5-waiting-started/v2): why, what happens next, what to do', () => {
    expect(level15AssignmentWaitingBody(waitingCommand())).toBe(
      [
        'Chưa giao được yêu cầu giám định Level 1.5 cho giám định viên nào.',
        'Không có giám định viên nào đủ điều kiện nhận yêu cầu.',
        '',
        'Yêu cầu đang chờ, và inspection-service tiếp tục thử giao. Trong lúc',
        'chờ, bạn được nhắc tối đa một lần mỗi ngày làm việc, và được báo khi',
        'yêu cầu đã được giao.',
        '',
        ...DETAILS,
        '',
        ...WHAT_TO_DO,
        '',
      ].join('\n'),
    );
  });

  it('STILL_WAITING (level1-5-still-waiting/v2): the reminder, with the same details', () => {
    expect(
      level15AssignmentWaitingBody({ ...STILL, reason: 'ALL_EXCLUDED' }),
    ).toBe(
      [
        'Yêu cầu giám định Level 1.5 vẫn đang chờ giám định viên.',
        'Mọi giám định viên đủ điều kiện đều đã được giao đợt này một lần, nên',
        'không ai nhận lại được.',
        '',
        ...DETAILS,
        '',
        ...WHAT_TO_DO,
        '',
      ].join('\n'),
    );
  });

  it('ASSIGNED (level1-5-assigned-after-wait/v2): no action, no inspector named', () => {
    expect(level15AssignmentWaitingBody(ASSIGNED)).toBe(
      [
        'Yêu cầu giám định Level 1.5 đang chờ nay đã được giao cho một giám',
        'định viên. Bạn không cần làm gì thêm.',
        '',
        'Hạn nộp báo cáo tính từ lúc giao, không tính từ lúc bắt đầu chờ.',
        '',
        ...DETAILS,
        '',
      ].join('\n'),
    );
  });

  it('CANCELLED (level1-5-waiting-cancelled/v2): why it ended, no action, no inspector named', () => {
    expect(level15AssignmentWaitingBody(CANCELLED)).toBe(
      [
        'Yêu cầu giám định Level 1.5 đang chờ đã bị huỷ: tranh chấp của đợt',
        'đã kết thúc, do một bên chấp nhận hoặc hai bên thoả thuận, trước khi',
        'giao được cho giám định viên.',
        '',
        'Sẽ không giao cho giám định viên nào. Bạn không cần làm gì thêm.',
        '',
        ...DETAILS,
        '',
      ].join('\n'),
    );
  });

  it.each([
    'WAITING_STARTED',
    'STILL_WAITING',
    'ASSIGNED',
    'CANCELLED',
  ] as const)('keeps every line of %s within 76 characters', (stage) => {
    for (const reason of ['NO_ELIGIBLE', 'ALL_EXCLUDED'] as const) {
      const body = level15AssignmentWaitingBody({
        ...waitingCommand(),
        stage,
        reason,
      });
      for (const line of body.split('\n')) {
        expect(line.length).toBeLessThanOrEqual(76);
      }
    }
  });
});
