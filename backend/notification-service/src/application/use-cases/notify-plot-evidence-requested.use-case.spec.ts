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

const SUBJECT = '[AgriContract] More evidence needed for one of your plots';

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
        'The AgriContract Operator reviewed a plot you declared and needs more',
        'evidence for it.',
        '',
        'Plot:',
        `  ${PLOT_LABEL}`,
        '',
        'Why it is under review:',
        "  - Overlap with another seller's plot (the boundaries cross)",
        '  - Forest risk (the plot may lie in a forest area)',
        '',
        'Note from the Operator:',
        `  ${PLOT_OPERATOR_NOTE}`,
        '',
        'What to do:',
        'On the "My plots" page of AgriContract, upload one of these for the plot:',
        '  - a cadastral extract (JPG, PNG or PDF), or',
        '  - a field photo: a JPG taken at the plot with a phone, with its GPS',
        '    location, within the last 7 days (only for a plot with a forest risk',
        '    label).',
        'Once you upload it, the Operator reviews the plot again.',
        '',
        'Requested at:',
        '2026-11-29 10:00:00 Vietnam time (2026-11-29T03:00:00.000Z UTC)',
        '',
      ].join('\n'),
    );
  });

  it.each([
    ['OVERLAP', "Overlap with another seller's plot"],
    ['DUPLICATE', 'Duplicate plot'],
    ['FOREST_RISK', 'Forest risk'],
    ['PROVINCE_MISMATCH', 'Province mismatch'],
  ] as const)('renders the reason %s alone', (reason, text) => {
    const body = plotEvidenceRequestedBody(withReasons([reason]));
    const reasonLines = body
      .split('Why it is under review:\n')[1]
      .split('\n\nNote from the Operator:')[0]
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
        'Why it is under review:',
        '  - Forest risk (the plot may lie in a forest area)',
        '  - Duplicate plot (the same boundary as a plot already declared)',
        "  - Overlap with another seller's plot (the boundaries cross)",
        '',
      ].join('\n'),
    );
  });

  it('asks only for the cadastral extract when the plot is in another province', () => {
    const body = plotEvidenceRequestedBody(withReasons(['PROVINCE_MISMATCH']));

    expect(body).toContain(
      [
        'Why it is under review:',
        '  - Province mismatch (the plot is not in the province you declared)',
        '',
      ].join('\n'),
    );
    expect(body).toContain(
      [
        'What to do:',
        'On the "My plots" page of AgriContract, upload a cadastral extract (JPG,',
        "PNG or PDF) for the plot that shows the parcel's province. A field photo",
        'cannot replace the extract for a province mismatch.',
        'Once you upload it, the Operator reviews the plot again.',
        '',
      ].join('\n'),
    );
  });

  it('a province mismatch with other reasons still asks only for the extract', () => {
    const body = plotEvidenceRequestedBody(
      withReasons(['FOREST_RISK', 'OVERLAP', 'PROVINCE_MISMATCH']),
    );

    expect(body).toContain('  - Forest risk (');
    expect(body).toContain('  - Province mismatch (');
    expect(body).toContain('upload a cadastral extract (JPG,');
    expect(body).not.toContain('a field photo: a JPG taken at the plot');
    expect(body).not.toContain('upload one of these');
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

      expect(body).toContain('upload one of these for the plot:\n');
      expect(body).toContain('  - a field photo: a JPG taken at the plot');
      expect(body).not.toContain("shows the parcel's province");
    },
  );

  it('shows a reason sent twice once', () => {
    const body = plotEvidenceRequestedBody(withReasons(['OVERLAP', 'OVERLAP']));

    expect(body.split("Overlap with another seller's plot")).toHaveLength(2);
  });

  it("quotes the Operator's note as written, wrapped to 72 columns, keeping its own line breaks", () => {
    const body = plotEvidenceRequestedBody({
      ...plotEvidenceCommand(),
      operatorNote: `${'chồng lô '.repeat(20).trim()}\r\nGửi trích lục mới nhất.\n`,
    });
    const note = body
      .split('Note from the Operator:\n')[1]
      .split('\n\nWhat to do:')[0]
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
    ).toContain('\nPlot:\n  (plot without a name)\n');
  });

  it('converts an instant sent with an offset', () => {
    expect(
      plotEvidenceRequestedBody({
        ...plotEvidenceCommand(),
        requestedAt: '2026-11-29T10:00:00+07:00',
      }),
    ).toContain(
      '2026-11-29 10:00:00 Vietnam time (2026-11-29T03:00:00.000Z UTC)',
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

  it('writes every fixed line in English: only the label and the note are quoted as sent', () => {
    const body = plotEvidenceRequestedBody(
      withReasons(['OVERLAP', 'DUPLICATE', 'FOREST_RISK', 'PROVINCE_MISMATCH']),
    );
    const fixed = body
      .split('\n')
      .filter((line) => line !== `  ${PLOT_LABEL}`)
      .filter((line) => line !== `  ${PLOT_OPERATOR_NOTE}`);

    for (const line of fixed) {
      expect(line).toMatch(/^[\x20-\x7e]*$/);
    }
  });
});
