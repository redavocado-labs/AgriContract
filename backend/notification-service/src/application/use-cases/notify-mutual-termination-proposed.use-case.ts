import {
  MUTUAL_TERMINATION_MAX_PROPOSALS,
  type MutualTerminationProposedRequestedCommand,
  type NotificationRecipient,
} from '../commands';
import { COMMAND_KINDS } from '../notification-command-kinds';
import type { NotificationSender } from '../notification-sender';
import { vietnamTime } from '../vietnam-time';

/*
 * `notification.mutual_termination_proposed_requested` -> "the other party
 * proposes to end the contract by mutual agreement" (D105; milestone-escrow
 * design §6.5). The email says who proposed, until when the recipient can
 * confirm, and what confirming means: the contract ends with nobody at
 * fault, each deposit goes back to whoever paid it, a milestone payment
 * locked for a milestone not yet delivered goes back to the buyer, and no
 * penalty or reputation effect. Not confirming by `expiresAt` is the refusal:
 * there is nothing to click, and the contract goes on as signed.
 *
 * A recipient who is not the other party (an OPERATOR, should the publisher
 * add one) gets the same facts without the "you can" lines.
 */

const KIND = COMMAND_KINDS.mutualTerminationProposed;

const PARTY_NAME = { BUYER: 'buyer', SELLER: 'seller' } as const;

export class NotifyMutualTerminationProposedUseCase {
  constructor(private readonly sender: NotificationSender) {}

  /**
   * One email per recipient, each claimed and recorded on its own, in the
   * command's order; a failure rethrows and the redelivery skips whoever is
   * already SENT.
   */
  async execute(
    command: MutualTerminationProposedRequestedCommand,
  ): Promise<void> {
    const subject = `[AgriContract] Proposal to end contract ${command.contractId}`;

    for (const recipient of command.recipients) {
      await this.sender.send(
        command.eventId,
        KIND,
        recipient.email,
        subject,
        mutualTerminationProposedBody(command, recipient),
        recipient.userId,
      );
    }
  }
}

const instantLine = (iso: string): string => {
  const instant = new Date(iso);
  return `${vietnamTime(instant)} Vietnam time (${instant.toISOString()} UTC)`;
};

/**
 * The email text of `mutual-termination-proposed/v1`. Changing it is a new
 * template version: rows already written name the text they sent. Lines stay
 * within 76 characters, so nodemailer sends it as 7bit.
 */
export function mutualTerminationProposedBody(
  command: MutualTerminationProposedRequestedCommand,
  recipient: NotificationRecipient,
): string {
  const proposer = PARTY_NAME[command.proposedBy];
  const isOtherParty =
    recipient.role !== command.proposedBy &&
    (recipient.role === 'BUYER' || recipient.role === 'SELLER');

  const lines = [
    `The ${proposer} has proposed to end the AgriContract contract`,
    `${command.contractId} by mutual agreement.`,
    '',
    'Proposed at:',
    instantLine(command.proposedAt),
    `This is proposal ${command.proposalNumber} of the ${MUTUAL_TERMINATION_MAX_PROPOSALS} the ${proposer} may make on this contract.`,
    '',
    'If the proposal is confirmed, the contract ends with nobody at fault:',
    '- each deposit goes back to the party that paid it;',
    '- a milestone payment locked for a milestone not yet delivered goes',
    '  back to the buyer;',
    '- milestones already settled stay as they are;',
    '- no penalty is applied and neither reputation is affected.',
    '',
  ];
  if (isOtherParty) {
    lines.push(
      'To accept, confirm the proposal on the contract in AgriContract',
      'before:',
      instantLine(command.expiresAt),
      'If you do not confirm by then, the proposal lapses and the contract',
      'goes on as signed. You need to do nothing to refuse it.',
    );
  } else {
    lines.push(
      'The other party can confirm it until:',
      instantLine(command.expiresAt),
      'If it is not confirmed by then, the proposal lapses and the contract',
      'goes on as signed.',
    );
  }
  lines.push('');
  return lines.join('\n');
}
