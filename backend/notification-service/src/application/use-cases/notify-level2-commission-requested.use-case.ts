import type {
  Level2CommissionRequestedCommand,
  Level2Commodity,
  Level2ContestingRole,
  Level2IssueType,
} from '../commands';
import { COMMAND_KINDS } from '../notification-command-kinds';
import type { NotificationSender } from '../notification-sender';
import { vietnamTime } from '../vietnam-time';
import { wrap } from '../wrap';

/*
 * `notification.level2_commission_requested` -> the Level 2 organisation, the
 * buyer and the seller (D114/D115; inspection design §3). The party found at
 * fault contested a decision based on a Level 1.5 report and chose the
 * Level 2 inspection the signed contract provides for, by the organisation
 * it names.
 *
 * The organisation (the INSPECTOR recipient, no account) gets the request:
 * the case, where to acknowledge, who receives the final report at the same
 * time (the platform intake mailbox and both parties), the requested date,
 * and who bears the fee. No link into the platform: it cannot log in.
 *
 * The buyer and the seller get the same neutral notice: who contested, by
 * whom and by when the report comes, that the result is final, and that they
 * can still end the dispute until it is confirmed. Nobody is called at fault.
 */

const REQUEST = COMMAND_KINDS.level2CommissionRequest;
const NOTICE = COMMAND_KINDS.level2CommissionNotice;

/** Every line of these texts stays within 76 characters (7bit). */
const WIDTH = 76;

const COMMODITY_NAME: Record<Level2Commodity, string> = { COFFEE: 'coffee' };

const ISSUE_NAME: Record<Level2IssueType, string> = {
  QUANTITY: 'quantity',
  QUALITY: 'quality',
};

const PARTY_NAME: Record<Level2ContestingRole, string> = {
  BUYER: 'buyer',
  SELLER: 'seller',
};

export class NotifyLevel2CommissionRequestedUseCase {
  constructor(private readonly sender: NotificationSender) {}

  /**
   * One email per recipient, in the command's order: the request to the
   * organisation, the notice to each party. Each is claimed and recorded on
   * its own; a failure rethrows and the redelivery skips whoever is already
   * SENT.
   */
  async execute(command: Level2CommissionRequestedCommand): Promise<void> {
    for (const recipient of command.recipients) {
      const isOrganisation = recipient.role === 'INSPECTOR';
      await this.sender.send(
        command.eventId,
        isOrganisation ? REQUEST : NOTICE,
        recipient.email,
        isOrganisation
          ? `[AgriContract] Level 2 inspection request – contract ${command.contractId}`
          : `[AgriContract] Level 2 inspection requested – contract ${command.contractId}`,
        isOrganisation
          ? level2CommissionRequestBody(command)
          : level2CommissionNoticeBody(command),
        recipient.userId,
      );
    }
  }
}

const instantLine = (iso: string): string => {
  const instant = new Date(iso);
  return `${vietnamTime(instant)} Vietnam time (${instant.toISOString()} UTC)`;
};

/** The organisation's name as signed, on lines of its own, indented by 2. */
const orgLines = (org: string): string[] =>
  wrap(org.trim(), WIDTH - 2).map((line) => `  ${line}`);

/**
 * The email text of `level2-commission-request/v1`, to the organisation.
 * Changing it is a new template version: rows already written name the text
 * they sent. The organisation's name is wrapped to 76 characters, never cut.
 * Each address stands alone on its line, with no punctuation around it, so
 * that it can be copied as it is: only an address longer than 76 characters
 * itself makes a longer line, and it is never cut either.
 */
export function level2CommissionRequestBody(
  command: Level2CommissionRequestedCommand,
): string {
  const { contractContext: context } = command;
  return [
    'AgriContract requests a Level 2 inspection under a signed contract that',
    'names your organisation:',
    ...orgLines(command.org),
    '',
    'Reference:',
    `Commission: ${command.commissionId}`,
    `Contract:   ${command.contractId}`,
    `Milestone:  ${command.milestoneId}`,
    `Commodity:  ${COMMODITY_NAME[context.commodity]}`,
    `Issue type: ${ISSUE_NAME[context.issueType]}`,
    '',
    'Please acknowledge by replying to the address below, with your own case',
    'or job number in the subject:',
    command.intakeAddress,
    '',
    'Send the final report at the same time to all three addresses below:',
    'AgriContract:',
    command.intakeAddress,
    'The buyer:',
    command.buyer.email,
    'The seller:',
    command.seller.email,
    '',
    'Requested report date:',
    instantLine(command.reportDueAt),
    '',
    'The inspection fee is agreed with you directly; under the contract it is',
    'borne by the party that loses the dispute.',
    '',
  ].join('\n');
}

/**
 * The email text of `level2-commission-notice/v1`, the same for the buyer
 * and the seller. Neutral: it says who contested, never who is at fault.
 */
export function level2CommissionNoticeBody(
  command: Level2CommissionRequestedCommand,
): string {
  const { contractContext: context } = command;
  return [
    `The ${PARTY_NAME[context.contestedByRole]} contested the Level 1.5 decision and chose a Level 2`,
    'inspection by:',
    ...orgLines(command.org),
    '',
    `Contract:   ${command.contractId}`,
    `Milestone:  ${command.milestoneId}`,
    `Issue type: ${ISSUE_NAME[context.issueType]}`,
    '',
    ...wrap(
      `${command.org.trim()} sends its report directly to you, the other ` +
        'party and AgriContract.',
      WIDTH,
    ),
    '',
    'The report is expected by:',
    instantLine(command.reportDueAt),
    '',
    'The result of this inspection is final. The inspection fee is borne by',
    'the party that loses the dispute.',
    '',
    'Until the report is confirmed you can still end the dispute by conceding',
    'or by agreement, on the milestone page.',
    '',
  ].join('\n');
}
