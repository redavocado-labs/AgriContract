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

const SUBJECT =
  '[AgriContract] Cần bổ sung bằng chứng cho một vùng trồng của bạn';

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
      templateVersion: 'plot-evidence-requested/v2',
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

describe('plotEvidenceRequestedBody (plot-evidence-requested/v2)', () => {
  it('names the plot, the reasons, the note, what to upload and when', () => {
    expect(plotEvidenceRequestedBody(plotEvidenceCommand())).toBe(
      [
        'Nhân viên vận hành AgriContract đã xem xét một vùng trồng bạn khai và',
        'cần thêm bằng chứng.',
        '',
        'Vùng trồng:',
        `  ${PLOT_LABEL}`,
        '',
        'Lý do xem xét:',
        '  - Chồng lấn với vùng trồng của bên bán khác (ranh giới cắt nhau)',
        '  - Rủi ro rừng (vùng trồng có thể nằm trong khu vực rừng)',
        '',
        'Ghi chú của nhân viên vận hành:',
        `  ${PLOT_OPERATOR_NOTE}`,
        '',
        'Việc cần làm:',
        'Tại trang "Vùng trồng của tôi" trên AgriContract, tải lên một trong các',
        'tài liệu sau cho vùng trồng:',
        '  - trích lục địa chính (JPG, PNG hoặc PDF), hoặc',
        '  - ảnh hiện trường: ảnh JPG chụp tại vùng trồng bằng điện thoại, có vị',
        '    trí GPS, trong vòng 7 ngày gần nhất (chỉ cho vùng trồng có nhãn rủi',
        '    ro rừng).',
        'Khi bạn đã tải lên, nhân viên vận hành sẽ xem xét lại vùng trồng.',
        '',
        'Thời điểm yêu cầu:',
        '29/11/2026 10:00:00 (giờ Việt Nam)',
        '',
      ].join('\n'),
    );
  });

  it.each([
    ['OVERLAP', 'Chồng lấn với vùng trồng của bên bán khác'],
    ['DUPLICATE', 'Trùng vùng trồng'],
    ['FOREST_RISK', 'Rủi ro rừng'],
    ['PROVINCE_MISMATCH', 'Sai tỉnh'],
  ] as const)('renders the reason %s alone', (reason, text) => {
    const body = plotEvidenceRequestedBody(withReasons([reason]));
    const reasonLines = body
      .split('Lý do xem xét:\n')[1]
      .split('\n\nGhi chú của nhân viên vận hành:')[0]
      .split('\n');

    expect(reasonLines).toHaveLength(1);
    expect(reasonLines[0].startsWith(`  - ${text} (`)).toBe(true);
  });

  it('renders every reason, in the order sent', () => {
    const body = plotEvidenceRequestedBody(
      withReasons(['FOREST_RISK', 'DUPLICATE', 'OVERLAP']),
    );

    expect(body).toContain(
      [
        'Lý do xem xét:',
        '  - Rủi ro rừng (vùng trồng có thể nằm trong khu vực rừng)',
        '  - Trùng vùng trồng (cùng ranh giới với một vùng đã khai)',
        '  - Chồng lấn với vùng trồng của bên bán khác (ranh giới cắt nhau)',
        '',
      ].join('\n'),
    );
  });

  it('asks only for the cadastral extract when the plot is in another province', () => {
    const body = plotEvidenceRequestedBody(withReasons(['PROVINCE_MISMATCH']));

    expect(body).toContain(
      [
        'Lý do xem xét:',
        '  - Sai tỉnh (vùng trồng không nằm trong tỉnh bạn đã khai)',
        '',
      ].join('\n'),
    );
    expect(body).toContain(
      [
        'Việc cần làm:',
        'Tại trang "Vùng trồng của tôi" trên AgriContract, tải lên trích lục địa',
        'chính (JPG, PNG hoặc PDF) của vùng trồng có ghi tỉnh của thửa đất. Ảnh',
        'hiện trường không thay được trích lục khi sai tỉnh.',
        'Khi bạn đã tải lên, nhân viên vận hành sẽ xem xét lại vùng trồng.',
        '',
      ].join('\n'),
    );
  });

  it('a province mismatch with other reasons still asks only for the extract', () => {
    const body = plotEvidenceRequestedBody(
      withReasons(['FOREST_RISK', 'OVERLAP', 'PROVINCE_MISMATCH']),
    );

    expect(body).toContain('  - Rủi ro rừng (');
    expect(body).toContain('  - Sai tỉnh (');
    expect(body).toContain('tải lên trích lục địa');
    expect(body).not.toContain('ảnh hiện trường: ảnh JPG chụp tại vùng trồng');
    expect(body).not.toContain('tải lên một trong các');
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

      expect(body).toContain(
        'tải lên một trong các\ntài liệu sau cho vùng trồng:\n',
      );
      expect(body).toContain(
        '  - ảnh hiện trường: ảnh JPG chụp tại vùng trồng',
      );
      expect(body).not.toContain('có ghi tỉnh của thửa đất');
    },
  );

  it('shows a reason sent twice once', () => {
    const body = plotEvidenceRequestedBody(withReasons(['OVERLAP', 'OVERLAP']));

    expect(body.split('Chồng lấn với vùng trồng')).toHaveLength(2);
  });

  it("quotes the Operator's note as written, wrapped to 72 columns, keeping its own line breaks", () => {
    const body = plotEvidenceRequestedBody({
      ...plotEvidenceCommand(),
      operatorNote: `${'chồng lô '.repeat(20).trim()}\r\nGửi trích lục mới nhất.\n`,
    });
    const note = body
      .split('Ghi chú của nhân viên vận hành:\n')[1]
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
    ).toContain('\nVùng trồng:\n  (vùng trồng chưa đặt tên)\n');
  });

  it('converts an instant sent with an offset', () => {
    expect(
      plotEvidenceRequestedBody({
        ...plotEvidenceCommand(),
        requestedAt: '2026-11-29T10:00:00+07:00',
      }),
    ).toContain('29/11/2026 10:00:00 (giờ Việt Nam)');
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

  it('writes every fixed line in Vietnamese: only the label and the note are quoted as sent', () => {
    const body = plotEvidenceRequestedBody(
      withReasons(['OVERLAP', 'DUPLICATE', 'FOREST_RISK', 'PROVINCE_MISMATCH']),
    );
    const fixed = body
      .split('\n')
      .filter((line) => line !== `  ${PLOT_LABEL}`)
      .filter((line) => line !== `  ${PLOT_OPERATOR_NOTE}`);

    for (const line of fixed) {
      expect(line).not.toMatch(/\b(the|you|your|plot|upload)\b/i);
    }
  });
});
