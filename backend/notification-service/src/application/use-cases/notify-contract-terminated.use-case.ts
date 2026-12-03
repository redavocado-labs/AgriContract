import { capitalize } from '../vietnamese';
import type {
  ContractTerminatedRequestedCommand,
  NotificationRecipient,
  TerminationType,
} from '../commands';
import type { NotificationKind } from '../../domain/notification-log';
import { COMMAND_KINDS } from '../notification-command-kinds';
import type { NotificationSender } from '../notification-sender';
import { reasonLines } from './breach-reasons';
import { legLines } from './remedy-legs';

/*
 * `notification.contract_terminated_requested` -> one email per recipient,
 * with the template of its terminationType: WITHDRAW_OFFER (D43, #397),
 * MUTUAL_TERMINATION and TERMINATION_FOR_BREACH (D105, #734).
 * MUTUAL_REPLACEMENT, TERMINATION_FOR_FORCE_MAJEURE and ACTIVATION_FAILURE
 * have none yet; each will be a new entry of TEMPLATES with its own kind (its
 * own notification type, so the dedup key keeps them apart).
 *
 * The party at fault is finalBreachingRole and nothing else: who asked for
 * the termination (requestedBy) is never shown as the one to blame (design
 * §4, milestone-escrow §6.0).
 *
 * contract-service commits TERMINATED, and so sends this command, only once
 * escrow-service reported every money leg done and nothing locked
 * (`escrow.contract_lock_cleared`, milestone-escrow §6.8): the mutual and
 * breach emails tell the money as done, not as to be carried out.
 *
 * A command whose type has no template must not be acked as if mailed:
 * unsupportedTermination names why, and the route dead-letters it.
 */

interface TerminationTemplate {
  kind: NotificationKind;
  /** Why this command cannot be rendered by this template, or null. */
  unsupported(command: ContractTerminatedRequestedCommand): string | null;
  subject(command: ContractTerminatedRequestedCommand): string;
  body(
    command: ContractTerminatedRequestedCommand,
    recipient: NotificationRecipient,
  ): string;
}

const PARTY_NAME = { BUYER: 'bên mua', SELLER: 'bên bán' } as const;

/*
 * WITHDRAW_OFFER (D43, #233): a party ended the offer before the second
 * signature. Nothing was locked, so no money moves and nobody is penalised;
 * product-service returns the reserved quantity to the listing
 * (contract.withdrawn). contract-service addresses only the other party.
 */
const OFFER_WITHDRAWN: TerminationTemplate = {
  kind: COMMAND_KINDS.offerWithdrawn,
  unsupported: (command) =>
    command.requestedBy === 'SYSTEM'
      ? 'WITHDRAW_OFFER requested by SYSTEM has no email template: only a party withdraws an offer'
      : null,
  subject: (command) =>
    `[AgriContract] Chào giá của hợp đồng ${command.contractId} đã bị rút`,
  body: (command) => offerWithdrawnBody(command),
};

/*
 * MUTUAL_TERMINATION (milestone-escrow §6.5, D105): one party proposed, the
 * other confirmed. Nobody is at fault: no penalty, no forfeited deposit, no
 * reputation lock; every milestone not yet settled ends, and the deposits
 * and any locked milestone payment go back to whoever paid them. A command
 * that names a party at fault is not a mutual termination.
 */
const MUTUAL_TERMINATION: TerminationTemplate = {
  kind: COMMAND_KINDS.mutualTermination,
  unsupported: (command) =>
    command.finalBreachingRole !== null
      ? 'MUTUAL_TERMINATION with a finalBreachingRole has no email template: nobody is at fault in a mutual termination'
      : null,
  subject: (command) =>
    `[AgriContract] Hợp đồng ${command.contractId} chấm dứt theo thoả thuận`,
  body: (command) => mutualTerminationBody(command),
};

/*
 * TERMINATION_FOR_BREACH (milestone-escrow §6.3, D105): the contract ends
 * after an AttributionDecision found a party at fault. The email names that
 * party from finalBreachingRole, the reason, and the money as decided; with
 * no finalBreachingRole there is nobody it may name, so it is refused.
 */
const TERMINATION_FOR_BREACH: TerminationTemplate = {
  kind: COMMAND_KINDS.terminationForBreach,
  unsupported: (command) =>
    command.finalBreachingRole === null
      ? 'TERMINATION_FOR_BREACH without a finalBreachingRole has no email template: the email names the party at fault'
      : null,
  subject: (command) =>
    `[AgriContract] Hợp đồng ${command.contractId} bị chấm dứt do vi phạm`,
  body: (command) => terminationForBreachBody(command),
};

const TEMPLATES: Partial<Record<TerminationType, TerminationTemplate>> = {
  WITHDRAW_OFFER: OFFER_WITHDRAWN,
  MUTUAL_TERMINATION,
  TERMINATION_FOR_BREACH,
};

/**
 * Why this command cannot be mailed yet, or null when it can: a termination
 * type without a template (#278), or a case its template does not cover.
 * The reason quotes only enum values, so it is safe to log.
 */
export function unsupportedTermination(
  command: ContractTerminatedRequestedCommand,
): string | null {
  const template = TEMPLATES[command.terminationType];
  if (!template) {
    return `terminationType ${command.terminationType} has no email template yet (#278)`;
  }
  return template.unsupported(command);
}

export class NotifyContractTerminatedUseCase {
  constructor(private readonly sender: NotificationSender) {}

  /**
   * One email per recipient, each claimed and recorded on its own, in the
   * command's order; a failure rethrows and the redelivery skips whoever is
   * already SENT (as NotifyContractAnchorUseCase). Throws for a command
   * unsupportedTermination refuses: the caller checks that first.
   */
  async execute(command: ContractTerminatedRequestedCommand): Promise<void> {
    const reason = unsupportedTermination(command);
    const template = TEMPLATES[command.terminationType];
    if (reason !== null || !template) {
      throw new Error(`Event ${command.eventId}: ${reason}`);
    }

    const subject = template.subject(command);
    for (const recipient of command.recipients) {
      await this.sender.send(
        command.eventId,
        template.kind,
        recipient.email,
        subject,
        template.body(command, recipient),
        recipient.userId,
      );
    }
  }
}

/**
 * The email text of `offer-withdrawn/v2`. Changing it is a new template
 * version: rows already written name the text they sent. Lines stay within 76
 * characters.
 */
export function offerWithdrawnBody(
  command: ContractTerminatedRequestedCommand,
): string {
  if (command.requestedBy === 'SYSTEM') {
    throw new Error('offer-withdrawn/v2 needs the party that withdrew');
  }
  const party = PARTY_NAME[command.requestedBy];
  return [
    `${capitalize(party)} đã rút chào giá của hợp đồng`,
    `${command.contractId}.`,
    '',
    'Chào giá đã được rút trước khi đủ chữ ký của hai bên, nên hợp đồng',
    'không thể ký được nữa và sẽ không có hiệu lực.',
    '',
    'Không bên nào bị phạt: chưa có tiền cọc nào được phong tỏa, nên không có',
    'khoản tiền nào bị chuyển. Khối lượng đã giữ chỗ được trả lại cho tin',
    'đăng bán.',
    '',
  ].join('\n');
}

/** The milestones the termination ends; none listed means the whole rest. */
function endedMilestoneLines(
  command: ContractTerminatedRequestedCommand,
): string[] {
  return [
    ...(command.affectedMilestoneIds.length === 0
      ? ['Chấm dứt: mọi đợt của hợp đồng chưa tất toán']
      : [
          'Các đợt bị chấm dứt:',
          ...command.affectedMilestoneIds.map((id) => `- ${id}`),
        ]),
    'Các đợt đã tất toán giữ nguyên.',
  ];
}

/**
 * The email text of `contract-mutual-termination/v2`. Changing it is a new
 * template version: rows already written name the text they sent. Neutral
 * wording: it names neither party, and never who proposed or confirmed. Lines
 * stay within 76 characters.
 */
export function mutualTerminationBody(
  command: ContractTerminatedRequestedCommand,
): string {
  const money =
    command.remedyLegs.length === 0
      ? [
          'Hợp đồng không còn khoản tiền nào đang phong tỏa, nên không có khoản tiền',
          'nào bị chuyển.',
        ]
      : [
          'Tiền cọc và tiền đợt đang phong tỏa (nếu có) đã được trả lại cho bên đã nộp',
          '(mỗi dòng ghi bên nhận):',
          ...command.remedyLegs.flatMap(legLines),
          '',
          'Các khoản chuyển này đã hoàn tất: hợp đồng không còn khoản tiền nào',
          'bị phong tỏa.',
        ];

  return [
    'Hai bên đã thoả thuận chấm dứt hợp đồng trên AgriContract',
    `${command.contractId}.`,
    '',
    'Không bên nào có lỗi: không áp dụng phạt, không mất tiền cọc và uy tín',
    'của hai bên không bị ảnh hưởng.',
    '',
    ...endedMilestoneLines(command),
    '',
    ...money,
    '',
  ].join('\n');
}

/**
 * The email text of `contract-terminated-for-breach/v2`. Changing it is a new
 * template version: rows already written name the text they sent. The party
 * at fault is finalBreachingRole; requestedBy is not shown. Lines stay within
 * 76 characters.
 */
export function terminationForBreachBody(
  command: ContractTerminatedRequestedCommand,
): string {
  const role = command.finalBreachingRole;
  if (role === null) {
    throw new Error(
      'contract-terminated-for-breach/v2 needs finalBreachingRole',
    );
  }
  const money =
    command.remedyLegs.length === 0
      ? ['Việc chấm dứt này không làm chuyển khoản tiền nào.']
      : [
          'Tiền, theo quyết định (mỗi dòng ghi bên nhận):',
          ...command.remedyLegs.flatMap(legLines),
          '',
          'Các khoản chuyển này đã hoàn tất: hợp đồng không còn khoản tiền nào',
          'bị phong tỏa.',
        ];

  return [
    'Hợp đồng của bạn trên AgriContract đã bị chấm dứt do vi phạm. Quyết',
    `định xác định ${PARTY_NAME[role]} có lỗi.`,
    '',
    `Hợp đồng:     ${command.contractId}`,
    `Bên có lỗi:   ${capitalize(PARTY_NAME[role])}`,
    ...reasonLines('Lý do:        ', command.breachReasonCode),
    `Vụ việc:      ${command.breachCaseId ?? 'không có'}`,
    `Quyết định:   ${command.remedyDecisionId ?? 'không có'}`,
    '',
    ...endedMilestoneLines(command),
    '',
    ...money,
    '',
  ].join('\n');
}
