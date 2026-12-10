import {
  FakeEmailPort,
  InMemoryNotificationLogRepository,
} from '../../../test/support/fakes';
import {
  OPERATOR_EMAIL,
  REMEDY_CONTRACT_ID,
  REMEDY_DECISION_ID,
  REMEDY_REJECTED_REASON,
  remedyRejectedCommand,
} from '../../../test/support/commands';
import { NotificationStatus } from '../../domain/notification-log';
import { COMMAND_KINDS } from '../notification-command-kinds';
import { OperatorEmailNotConfiguredError } from '../notification-errors';
import { NotificationSender } from '../notification-sender';
import {
  NotifyEscrowRemedyRejectedUseCase,
  escrowRemedyRejectedBody,
} from './notify-escrow-remedy-rejected.use-case';

function setup(operatorEmail: string | null = OPERATOR_EMAIL) {
  const logs = new InMemoryNotificationLogRepository();
  const email = new FakeEmailPort();
  const useCase = new NotifyEscrowRemedyRejectedUseCase(
    new NotificationSender(logs, email, {
      logger: { error: () => undefined },
    }),
    operatorEmail,
  );
  return { logs, email, useCase };
}

describe('NotifyEscrowRemedyRejectedUseCase', () => {
  it('mails the operator address with its own template, no recipient id', async () => {
    const { logs, email, useCase } = setup();
    const command = remedyRejectedCommand();

    await useCase.execute(command);

    expect(email.sent.map((m) => m.to)).toEqual([OPERATOR_EMAIL]);
    expect(email.sent[0].subject).toBe(
      '[AgriContract] Ký quỹ từ chối một quyết định xử lý',
    );
    expect(email.sent[0].body).toBe(escrowRemedyRejectedBody(command));
    expect(
      logs.get({
        eventId: command.eventId,
        recipientEmail: OPERATOR_EMAIL,
        notificationType: 'ESCROW_REMEDY_REJECTED',
      }),
    ).toMatchObject({
      status: NotificationStatus.SENT,
      eventType: 'notification.escrow_remedy_rejected_requested',
      notificationType: COMMAND_KINDS.escrowRemedyRejected.notificationType,
      templateVersion: 'escrow-remedy-rejected/v2',
      // An operator address, not a platform account.
      recipientUserId: null,
    });
  });

  it('a redelivery of the same command sends nothing twice (dedup by eventId)', async () => {
    const { email, useCase } = setup();

    await useCase.execute(remedyRejectedCommand());
    await useCase.execute(remedyRejectedCommand());

    expect(email.sent).toHaveLength(1);
  });

  it('a failure rethrows and the redelivery sends it', async () => {
    const { email, useCase } = setup();
    email.failFor.add(OPERATOR_EMAIL);

    await expect(useCase.execute(remedyRejectedCommand())).rejects.toThrow();
    expect(email.sent).toHaveLength(0);

    email.failFor.clear();
    await useCase.execute(remedyRejectedCommand());
    expect(email.sent).toHaveLength(1);
  });

  it('without an operator address, fails naming OPERATOR_EMAIL and records nothing', async () => {
    const { logs, email, useCase } = setup(null);
    const command = remedyRejectedCommand();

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

describe('escrowRemedyRejectedBody', () => {
  it('escrow-remedy-rejected/v2: the decision, the reason, and that no platform action fixes it', () => {
    expect(escrowRemedyRejectedBody(remedyRejectedCommand())).toBe(
      [
        'escrow-service đã từ chối toàn bộ một quyết định xử lý: tổng các khoản',
        'chuyển lớn hơn số tiền hợp đồng còn đang phong tỏa, nên không lệnh ngân hàng',
        'nào được gửi. Vận hành bình thường không bao giờ tới đây: đây là dấu',
        'hiệu lỗi tính toán hoặc lỗi dữ liệu.',
        '',
        `Hợp đồng:     ${REMEDY_CONTRACT_ID}`,
        `Quyết định:   ${REMEDY_DECISION_ID}`,
        'Thời điểm từ chối:',
        '24/11/2026 15:00:00 (giờ Việt Nam)',
        'Lý do escrow-service đưa ra:',
        'Remedy legs total 160000000.00 but only 150000000.00 is still locked for',
        'the contract',
        '',
        'Nền tảng không có thao tác nào cho việc này: gửi lại không giúp được,',
        'và hợp đồng vẫn ở trạng thái ACTIVE. Cần lập trình viên tìm lỗi.',
        '',
      ].join('\n'),
    );
    expect(REMEDY_REJECTED_REASON.length).toBeGreaterThan(72);
  });

  it('keeps every line within 76 characters for a 500-character reason of words', () => {
    const reason = 'legs exceed the lock '.repeat(24).slice(0, 500);
    const body = escrowRemedyRejectedBody({
      ...remedyRejectedCommand(),
      reason,
    });

    for (const line of body.split('\n')) {
      expect(line.length).toBeLessThanOrEqual(76);
    }
    expect(body).toContain(reason.split(' ').slice(0, 5).join(' '));
  });
});
