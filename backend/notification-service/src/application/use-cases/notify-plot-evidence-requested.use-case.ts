import type {
  PlotEvidenceReason,
  PlotEvidenceRequestedCommand,
} from '../commands';
import { COMMAND_KINDS } from '../notification-command-kinds';
import type { NotificationSender } from '../notification-sender';
import { vietnamTime } from '../vietnam-time';
import { wrap } from '../wrap';

/*
 * `notification.plot_evidence_requested` -> the seller (D104, UC12 MSG26;
 * product design §2.3c). The Operator reviewed one of the seller's plots and
 * chose REQUEST_EVIDENCE: the seller is told which plot, why it is under
 * review, the Operator's note, and what to upload on "My plots" (a cadastral
 * extract, UC10, or a field photo, UC11). The text is English, like every
 * other notification mail (#727); the Operator's note is quoted as written.
 *
 * A province mismatch (D107, #758: the plot's coordinates touch no part of
 * the declared province) asks for the cadastral extract only, as it states
 * the parcel's province; the field photo is for forest-risk plots (§2.3c).
 */

const KIND = COMMAND_KINDS.plotEvidenceRequested;

const SUBJECT = '[AgriContract] More evidence needed for one of your plots';

/** Width the Operator's note is wrapped to; indented by 2, within 76. */
const NOTE_WIDTH = 72;

/** One line per reason; the wording of #727, with what it means. */
const REASON_LINES: Record<PlotEvidenceReason, string> = {
  OVERLAP: "Overlap with another seller's plot (the boundaries cross)",
  DUPLICATE: 'Duplicate plot (the same boundary as a plot already declared)',
  FOREST_RISK: 'Forest risk (the plot may lie in a forest area)',
  PROVINCE_MISMATCH:
    'Province mismatch (the plot is not in the province you declared)',
};

/** What to upload when no reason is a province mismatch: either evidence. */
const EITHER_EVIDENCE = [
  'On the "My plots" page of AgriContract, upload one of these for the plot:',
  '  - a cadastral extract (JPG, PNG or PDF), or',
  '  - a field photo: a JPG taken at the plot with a phone, with its GPS',
  '    location, within the last 7 days (only for a plot with a forest risk',
  '    label).',
];

/**
 * What to upload when a reason is a province mismatch, alone or with others:
 * the cadastral extract, which also answers the other reasons.
 */
const CADASTRAL_EXTRACT_ONLY = [
  'On the "My plots" page of AgriContract, upload a cadastral extract (JPG,',
  "PNG or PDF) for the plot that shows the parcel's province. A field photo",
  'cannot replace the extract for a province mismatch.',
];

export class NotifyPlotEvidenceRequestedUseCase {
  constructor(private readonly sender: NotificationSender) {}

  /**
   * One email, claimed and recorded as every other; a failure rethrows and
   * the redelivery sends it unless it is already SENT.
   */
  async execute(command: PlotEvidenceRequestedCommand): Promise<void> {
    await this.sender.send(
      command.eventId,
      KIND,
      command.recipientEmail,
      SUBJECT,
      plotEvidenceRequestedBody(command),
      command.userId,
    );
  }
}

/**
 * The email text of `plot-evidence-requested/v1`. Changing it is a new
 * template version: rows already written name the text they sent. The fixed
 * lines stay within 76 characters; the plot label is the seller's own text,
 * quoted on a line of its own as sent, and the note is wrapped to 72.
 */
export function plotEvidenceRequestedBody(
  command: PlotEvidenceRequestedCommand,
): string {
  const requestedAt = new Date(command.requestedAt);
  const label =
    command.householdLabel.trim() === ''
      ? '(plot without a name)'
      : command.householdLabel;
  // The contract allows a reason twice; the seller reads it once.
  const reasons = [...new Set(command.reasons)];

  return [
    'The AgriContract Operator reviewed a plot you declared and needs more',
    'evidence for it.',
    '',
    'Plot:',
    `  ${label}`,
    '',
    'Why it is under review:',
    ...reasons.map((reason) => `  - ${REASON_LINES[reason]}`),
    '',
    'Note from the Operator:',
    ...wrap(command.operatorNote.trim(), NOTE_WIDTH).map((line) =>
      `  ${line}`.trimEnd(),
    ),
    '',
    'What to do:',
    ...(reasons.includes('PROVINCE_MISMATCH')
      ? CADASTRAL_EXTRACT_ONLY
      : EITHER_EVIDENCE),
    'Once you upload it, the Operator reviews the plot again.',
    '',
    'Requested at:',
    `${vietnamTime(requestedAt)} Vietnam time (${requestedAt.toISOString()} UTC)`,
    '',
  ].join('\n');
}
