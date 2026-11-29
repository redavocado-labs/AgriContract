import {
  FakeEmailPort,
  InMemoryNotificationLogRepository,
} from '../../../test/support/fakes';
import {
  PLOT_LABEL,
  PLOT_OPERATOR_NOTE,
  PLOT_SELLER_EMAIL,
  PLOT_SELLER_ID,
  plotEvidenceCommand,
} from '../../../test/support/commands';
import type { PlotEvidenceRequestedCommand } from '../commands';
import { NotificationStatus } from '../../domain/notification-log';
import { COMMAND_KINDS } from '../notification-command-kinds';
import { NotificationSender } from '../notification-sender';
import {
  NotifyPlotEvidenceRequestedUseCase,
  plotEvidenceRequestedBody,
} from './notify-plot-evidence-requested.use-case';

const KIND = COMMAND_KINDS.plotEvidenceRequested;

const SUBJECT = '[AgriContract] Cần bổ sung bằng chứng cho lô đất của bạn';

function setup() {
  const logs = new InMemoryNotificationLogRepository();
  const email = new FakeEmailPort();
  const useCase = new NotifyPlotEvidenceRequestedUseCase(
    new NotificationSender(logs, email, {
      logger: { error: () => undefined },
    }),
  );
  return { logs, email, useCase };
}

const withReasons = (
  reasons: PlotEvidenceRequestedCommand['reasons'],
): PlotEvidenceRequestedCommand => ({ ...plotEvidenceCommand(), reasons });

describe('NotifyPlotEvidenceRequestedUseCase', () => {
  it('emails the seller at the address of the command', async () => {
    const { email, useCase } = setup();

    await useCase.execute(plotEvidenceCommand());

    expect(email.sent.map((m) => m.to)).toEqual([PLOT_SELLER_EMAIL]);
    expect(email.sent[0].subject).toBe(SUBJECT);
    expect(email.sent[0].body).toBe(
      plotEvidenceRequestedBody(plotEvidenceCommand()),
    );
  });

  it('records the row with its type, template version and the seller id', async () => {
    const { logs, useCase } = setup();
    const command = plotEvidenceCommand();

    await useCase.execute(command);

    expect(
      logs.get({
        eventId: command.eventId,
        recipientEmail: PLOT_SELLER_EMAIL,
        notificationType: KIND.notificationType,
      }),
    ).toMatchObject({
      status: NotificationStatus.SENT,
      eventType: 'notification.plot_evidence_requested',
      notificationType: 'PLOT_EVIDENCE_REQUESTED',
      templateVersion: 'plot-evidence-requested/v1',
      recipientUserId: PLOT_SELLER_ID,
    });
  });

  it('a duplicate eventId sends once', async () => {
    const { email, useCase } = setup();

    await useCase.execute(plotEvidenceCommand());
    await useCase.execute(plotEvidenceCommand());

    expect(email.sent).toHaveLength(1);
  });

  it('a second request on the same plot is a second command, and a second email', async () => {
    const { email, useCase } = setup();

    await useCase.execute(plotEvidenceCommand());
    await useCase.execute({
      ...plotEvidenceCommand(),
      eventId: '9a8b7c6d-5e4f-4a3b-8c2d-1e0f9a8b7c6d',
    });

    expect(email.sent).toHaveLength(2);
  });

  it('a failure rethrows and the redelivery sends it', async () => {
    const { email, useCase } = setup();
    email.failFor.add(PLOT_SELLER_EMAIL);

    await expect(useCase.execute(plotEvidenceCommand())).rejects.toThrow();
    expect(email.sent).toHaveLength(0);

    email.failFor.clear();
    await useCase.execute(plotEvidenceCommand());
    expect(email.sent).toHaveLength(1);
  });
});

describe('plotEvidenceRequestedBody (plot-evidence-requested/v1)', () => {
  it('names the plot, the reasons, the note, what to upload and when', () => {
    expect(plotEvidenceRequestedBody(plotEvidenceCommand())).toBe(
      [
        'Operator của AgriContract đã xem xét một lô đất bạn đã khai và cần bạn',
        'bổ sung bằng chứng cho lô này.',
        '',
        'Lô đất:',
        `  ${PLOT_LABEL}`,
        '',
        'Lý do xem xét:',
        '  - Trùng lô với người bán khác (lô chồng lên lô của người khác)',
        '  - Rủi ro rừng (lô có thể nằm trong vùng rừng)',
        '',
        'Ghi chú của Operator:',
        `  ${PLOT_OPERATOR_NOTE}`,
        '',
        'Việc cần làm:',
        'Vào trang "Lô đất của tôi" trên AgriContract và tải lên cho lô này một',
        'trong hai loại bằng chứng:',
        '  - trích lục địa chính (JPG, PNG hoặc PDF), hoặc',
        '  - ảnh thực địa: ảnh JPG chụp tại lô bằng điện thoại, có vị trí GPS,',
        '    chụp trong vòng 7 ngày (chỉ dùng được khi lô có nhãn rủi ro rừng).',
        'Sau khi bạn nộp, Operator sẽ xem xét lại lô.',
        '',
        'Yêu cầu lúc:',
        '2026-11-29 10:00:00 giờ Việt Nam (2026-11-29T03:00:00.000Z UTC)',
        '',
      ].join('\n'),
    );
  });

  it.each([
    ['OVERLAP', 'Trùng lô với người bán khác'],
    ['DUPLICATE', 'Khai trùng'],
    ['FOREST_RISK', 'Rủi ro rừng'],
    ['PROVINCE_MISMATCH', 'Lệch tỉnh'],
  ] as const)('renders the reason %s alone', (reason, text) => {
    const body = plotEvidenceRequestedBody(withReasons([reason]));
    const reasonLines = body
      .split('Lý do xem xét:\n')[1]
      .split('\n\nGhi chú của Operator:')[0]
      .split('\n');

    expect(reasonLines).toHaveLength(1);
    expect(reasonLines[0]).toMatch(new RegExp(`^  - ${text} \\(`));
  });

  it('renders every reason, in the order sent', () => {
    const body = plotEvidenceRequestedBody(
      withReasons(['FOREST_RISK', 'DUPLICATE', 'OVERLAP']),
    );

    expect(body).toContain(
      [
        'Lý do xem xét:',
        '  - Rủi ro rừng (lô có thể nằm trong vùng rừng)',
        '  - Khai trùng (ranh giới giống hệt một lô đã được khai)',
        '  - Trùng lô với người bán khác (lô chồng lên lô của người khác)',
        '',
      ].join('\n'),
    );
  });

  it('asks only for the cadastral extract when the plot is in another province', () => {
    const body = plotEvidenceRequestedBody(withReasons(['PROVINCE_MISMATCH']));

    expect(body).toContain(
      [
        'Lý do xem xét:',
        '  - Lệch tỉnh (toạ độ lô không nằm trong tỉnh bạn đã khai)',
        '',
      ].join('\n'),
    );
    expect(body).toContain(
      [
        'Việc cần làm:',
        'Vào trang "Lô đất của tôi" trên AgriContract và tải lên cho lô này trích',
        'lục địa chính (JPG, PNG hoặc PDF) ghi rõ tỉnh của thửa đất. Ảnh thực địa',
        'không thay được trích lục khi lô lệch tỉnh.',
        'Sau khi bạn nộp, Operator sẽ xem xét lại lô.',
        '',
      ].join('\n'),
    );
  });

  it('a province mismatch with other reasons still asks only for the extract', () => {
    const body = plotEvidenceRequestedBody(
      withReasons(['FOREST_RISK', 'OVERLAP', 'PROVINCE_MISMATCH']),
    );

    expect(body).toContain('  - Rủi ro rừng (');
    expect(body).toContain('  - Lệch tỉnh (');
    expect(body).toContain('tải lên cho lô này trích\nlục địa chính');
    expect(body).not.toContain('ảnh JPG chụp tại lô');
    expect(body).not.toContain('trong hai loại bằng chứng');
  });

  it.each([
    [['OVERLAP']],
    [['DUPLICATE']],
    [['FOREST_RISK']],
    [['OVERLAP', 'DUPLICATE', 'FOREST_RISK']],
  ] as const)(
    'without a province mismatch (%j), offers either evidence',
    (reasons) => {
      const body = plotEvidenceRequestedBody(withReasons([...reasons]));

      expect(body).toContain('một\ntrong hai loại bằng chứng:\n');
      expect(body).toContain('  - ảnh thực địa: ảnh JPG chụp tại lô');
      expect(body).not.toContain('ghi rõ tỉnh của thửa đất');
    },
  );

  it('shows a reason sent twice once', () => {
    const body = plotEvidenceRequestedBody(withReasons(['OVERLAP', 'OVERLAP']));

    expect(body.split('Trùng lô với người bán khác')).toHaveLength(2);
  });

  it('wraps a long note to 72 columns, indented, keeping its own line breaks', () => {
    const body = plotEvidenceRequestedBody({
      ...plotEvidenceCommand(),
      operatorNote: `${'chồng lô '.repeat(20).trim()}\r\nGửi trích lục mới nhất.\n`,
    });
    const note = body
      .split('Ghi chú của Operator:\n')[1]
      .split('\n\nViệc cần làm:')[0]
      .split('\n');

    expect(note.length).toBeGreaterThan(2);
    for (const line of note) {
      expect(line.startsWith('  ')).toBe(true);
      expect(line.length).toBeLessThanOrEqual(74);
    }
    expect(note[note.length - 1]).toBe('  Gửi trích lục mới nhất.');
  });

  it('names no plot it was not sent', () => {
    expect(
      plotEvidenceRequestedBody({
        ...plotEvidenceCommand(),
        householdLabel: ' ',
      }),
    ).toContain('\nLô đất:\n  (lô chưa có tên)\n');
  });

  it('converts an instant sent with an offset', () => {
    expect(
      plotEvidenceRequestedBody({
        ...plotEvidenceCommand(),
        requestedAt: '2026-11-29T10:00:00+07:00',
      }),
    ).toContain(
      '2026-11-29 10:00:00 giờ Việt Nam (2026-11-29T03:00:00.000Z UTC)',
    );
  });

  it('keeps every line within 76 characters', () => {
    for (const reasons of [
      ['OVERLAP', 'DUPLICATE', 'FOREST_RISK'],
      ['OVERLAP', 'DUPLICATE', 'FOREST_RISK', 'PROVINCE_MISMATCH'],
    ] as const) {
      const body = plotEvidenceRequestedBody(withReasons([...reasons]));
      for (const line of body.split('\n')) {
        expect(line.length).toBeLessThanOrEqual(76);
      }
    }
  });
});
