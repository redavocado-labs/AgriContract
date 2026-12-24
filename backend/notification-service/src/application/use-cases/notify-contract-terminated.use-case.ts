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
 * with the template of its terminationType: WITHDRAW_OFFER (D43, #397; an
 * expired offer, D139, #1037), MUTUAL_TERMINATION and TERMINATION_FOR_BREACH
 * (D105, #734), MUTUAL_REPLACEMENT, TERMINATION_FOR_FORCE_MAJEURE and
 * ACTIVATION_FAILURE (#984; nothing sends the last two yet). Each has its own
 * kind (its own notification type, so the dedup key keeps them apart).
 *
 * The party at fault is finalBreachingRole and nothing else: who asked for
 * the termination (requestedBy) is never shown as the one to blame (design
 * §4, milestone-escrow §6.0).
 *
 * contract-service commits TERMINATED, and so sends this command, only once
 * escrow-service reported every money leg done and nothing locked
 * (`escrow.contract_lock_cleared`, milestone-escrow §6.8): the emails tell
 * the money as done, not as to be carried out.
 *
 * A command its template cannot render must not be acked as if mailed:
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

/** A no-fault termination that names a party at fault contradicts itself. */
const refuseFault = (
  command: ContractTerminatedRequestedCommand,
): string | null =>
  command.finalBreachingRole !== null
    ? `${command.terminationType} with a finalBreachingRole has no email template: nobody is at fault in it`
    : null;

/*
 * WITHDRAW_OFFER: the offer ended before the second signature, because a party
 * withdrew it (D43, #233; contract-service addresses only the other party) or
 * because it expired (D139: requestedBy SYSTEM, both parties). Nothing was
 * locked, so no money moves and nobody is penalised; product-service returns
 * the reserved quantity to the listing (contract.withdrawn).
 */
const OFFER_WITHDRAWN: TerminationTemplate = {
  kind: COMMAND_KINDS.offerWithdrawn,
  unsupported: () => null,
  subject: (command) =>
    `[AgriContract] Đề nghị của hợp đồng ${command.contractId} ${
      command.requestedBy === 'SYSTEM' ? 'đã hết hạn' : 'đã bị rút'
    }`,
  body: (command) => offerWithdrawnBody(command),
};

/*
 * MUTUAL_TERMINATION (milestone-escrow §6.5, D105): one party proposed, the
 * other confirmed. Nobody is at fault: no penalty, no forfeited deposit, no
 * reputation lock; every milestone not yet settled ends, and the deposits
 * and any locked milestone payment go back to whoever paid them.
 */
const MUTUAL_TERMINATION: TerminationTemplate = {
  kind: COMMAND_KINDS.mutualTermination,
  unsupported: refuseFault,
  subject: (command) =>
    `[AgriContract] Hợp đồng ${command.contractId} chấm dứt theo thoả thuận`,
  body: (command) => mutualTerminationBody(command),
};

/*
 * MUTUAL_REPLACEMENT (milestone-escrow §6.6, D128): both parties signed a new
 * contract that replaces this one, SUPERSEDED once its locks were returned.
 * The email names the new contract, so a command without it is refused.
 */
const MUTUAL_REPLACEMENT: TerminationTemplate = {
  kind: COMMAND_KINDS.mutualReplacement,
  unsupported: (command) =>
    command.supersededByContractId === null
      ? 'MUTUAL_REPLACEMENT without a supersededByContractId has no email template: the email names the new contract'
      : refuseFault(command),
  subject: (command) =>
    `[AgriContract] Hợp đồng ${command.contractId} được thay bằng hợp đồng mới`,
  body: (command) => mutualReplacementBody(command),
};

/*
 * TERMINATION_FOR_FORCE_MAJEURE (milestone-escrow §5, §6.1): the milestone
 * money is settled on what was really delivered and the deposits go back to
 * whoever paid them; neither party owes the other compensation.
 */
const TERMINATION_FOR_FORCE_MAJEURE: TerminationTemplate = {
  kind: COMMAND_KINDS.terminationForForceMajeure,
  unsupported: refuseFault,
  subject: (command) =>
    `[AgriContract] Hợp đồng ${command.contractId} chấm dứt do bất khả kháng`,
  body: (command) => terminationForForceMajeureBody(command),
};

/*
 * ACTIVATION_FAILURE (milestone-escrow §3.1): the deposits of a signed
 * contract could not be locked, a technical failure before ACTIVE. Whatever
 * was locked went back to its owner.
 */
const ACTIVATION_FAILURE: TerminationTemplate = {
  kind: COMMAND_KINDS.terminationForActivationFailure,
  unsupported: refuseFault,
  subject: (command) =>
    `[AgriContract] Hợp đồng ${command.contractId} chấm dứt: chưa phong tỏa được tiền cọc`,
  body: (command) => activationFailureBody(command),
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

const TEMPLATES: Record<TerminationType, TerminationTemplate> = {
  WITHDRAW_OFFER: OFFER_WITHDRAWN,
  MUTUAL_TERMINATION,
  MUTUAL_REPLACEMENT,
  TERMINATION_FOR_BREACH,
  TERMINATION_FOR_FORCE_MAJEURE,
  ACTIVATION_FAILURE,
};

/**
 * Why this command cannot be mailed, or null when it can: a case the template
 * of its type does not cover. The reason quotes only enum values, so it is
 * safe to log.
 */
export function unsupportedTermination(
  command: ContractTerminatedRequestedCommand,
): string | null {
  return TEMPLATES[command.terminationType].unsupported(command);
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
    if (reason !== null) {
      throw new Error(`Event ${command.eventId}: ${reason}`);
    }

    const subject = template.subject(command);
    for (const recipient of command.recipients) {
      await this.sender.send(
        command,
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
 * The email text of `offer-withdrawn/v3`: v2 plus the expired offer. Changing
 * it is a new template version: rows already written name the text they sent.
 * The expiry gives no number of days: the buyer may choose 1 to 5 (D139) and
 * the command does not carry it. Lines stay within 76 characters.
 */
export function offerWithdrawnBody(
  command: ContractTerminatedRequestedCommand,
): string {
  const ended =
    command.requestedBy === 'SYSTEM'
      ? [
          'Đề nghị của hợp đồng dưới đây đã hết hạn:',
          `${command.contractId}.`,
          '',
          'Đề nghị đã quá thời hạn hiệu lực mà chưa đủ chữ ký của hai bên, nên',
          'hợp đồng không thể ký được nữa và sẽ không có hiệu lực.',
        ]
      : [
          `${capitalize(PARTY_NAME[command.requestedBy])} đã rút đề nghị của hợp đồng`,
          `${command.contractId}.`,
          '',
          'Đề nghị đã được rút trước khi đủ chữ ký của hai bên, nên hợp đồng',
          'không thể ký được nữa và sẽ không có hiệu lực.',
        ];
  return [
    ...ended,
    '',
    'Không bên nào bị phạt: chưa có tiền cọc nào được phong tỏa, nên không có',
    'khoản tiền nào bị chuyển. Khối lượng đã giữ chỗ được trả lại cho tin',
    'đăng bán.',
    '',
  ].join('\n');
}

/**
 * Shared by every termination nobody is at fault for. It speaks of this
 * termination only: an earlier breach decision may already have forfeited part
 * of a deposit, and the command does not carry that (#1090).
 */
const NO_FAULT_LINES = [
  'Không bên nào có lỗi: không áp dụng phạt, không mất thêm tiền cọc vì việc',
  'chấm dứt này, và uy tín của hai bên không bị ảnh hưởng.',
];

/** The money legs under `heading`, told as done; `none` when nothing moved. */
function moneyLines(
  command: ContractTerminatedRequestedCommand,
  heading: string[],
  none: string[],
): string[] {
  if (command.remedyLegs.length === 0) return none;
  return [
    ...heading,
    ...command.remedyLegs.flatMap(legLines),
    '',
    'Các khoản chuyển này đã hoàn tất: hợp đồng không còn khoản tiền nào',
    'bị phong tỏa.',
  ];
}

/** Every lock went back to whoever paid it. */
const returnedMoneyLines = (
  command: ContractTerminatedRequestedCommand,
): string[] =>
  moneyLines(
    command,
    [
      'Tiền cọc và tiền đợt đang phong tỏa (nếu có) đã được trả lại cho bên đã nộp',
      '(mỗi dòng ghi bên nhận):',
    ],
    [
      'Hợp đồng không còn khoản tiền nào đang phong tỏa, nên không có khoản tiền',
      'nào bị chuyển.',
    ],
  );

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
 * The email text of `contract-mutual-termination/v3`. Changing it is a new
 * template version: rows already written name the text they sent. Neutral
 * wording: it names neither party, and never who proposed or confirmed. Lines
 * stay within 76 characters.
 */
export function mutualTerminationBody(
  command: ContractTerminatedRequestedCommand,
): string {
  return [
    'Hai bên đã thoả thuận chấm dứt hợp đồng trên AgriContract',
    `${command.contractId}.`,
    '',
    ...NO_FAULT_LINES,
    '',
    ...endedMilestoneLines(command),
    '',
    ...returnedMoneyLines(command),
    '',
  ].join('\n');
}

/**
 * The email text of `contract-mutual-replacement/v2`. Changing it is a new
 * template version. Neutral wording: it names neither party. The new contract
 * locks its own deposits from zero (§6.6), so the reader must not expect the
 * old ones to be carried over. Lines stay within 76 characters.
 */
export function mutualReplacementBody(
  command: ContractTerminatedRequestedCommand,
): string {
  return [
    'Hai bên đã thoả thuận thay hợp đồng này bằng một hợp đồng mới trên',
    'AgriContract. Hợp đồng này đã đóng.',
    '',
    `Hợp đồng:     ${command.contractId}`,
    `Hợp đồng mới: ${command.supersededByContractId}`,
    '',
    ...NO_FAULT_LINES,
    '',
    ...endedMilestoneLines(command),
    '',
    ...returnedMoneyLines(command),
    '',
    'Hợp đồng mới phong tỏa tiền cọc riêng từ đầu: không khoản tiền nào của',
    'hợp đồng này được chuyển sang.',
    '',
  ].join('\n');
}

/**
 * The email text of `contract-terminated-for-force-majeure/v2`. Changing it
 * is a new template version. Lines stay within 76 characters.
 */
export function terminationForForceMajeureBody(
  command: ContractTerminatedRequestedCommand,
): string {
  return [
    'Hợp đồng dưới đây đã chấm dứt do sự kiện bất khả kháng đã được công nhận:',
    `${command.contractId}.`,
    '',
    ...NO_FAULT_LINES,
    'Không bên nào phải bồi thường cho bên kia.',
    '',
    ...endedMilestoneLines(command),
    '',
    ...moneyLines(
      command,
      [
        'Tiền của đợt (nếu có) được chia theo khối lượng thực giao; tiền cọc còn lại',
        'được trả lại cho bên đã nộp (mỗi dòng ghi bên nhận):',
      ],
      ['Việc chấm dứt này không làm chuyển khoản tiền nào.'],
    ),
    '',
  ].join('\n');
}

/**
 * The email text of `contract-terminated-for-activation-failure/v2`. Changing
 * it is a new template version. No milestone lines: the contract never became
 * ACTIVE. Lines stay within 76 characters.
 */
export function activationFailureBody(
  command: ContractTerminatedRequestedCommand,
): string {
  return [
    'Hợp đồng dưới đây đã chấm dứt vì chưa phong tỏa được tiền cọc:',
    `${command.contractId}.`,
    '',
    'Hợp đồng đã ký nhưng chưa bắt đầu thực hiện, nên không có đợt giao hàng',
    'nào diễn ra.',
    '',
    ...NO_FAULT_LINES,
    '',
    ...returnedMoneyLines(command),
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
    ...moneyLines(
      command,
      ['Tiền, theo quyết định (mỗi dòng ghi bên nhận):'],
      ['Việc chấm dứt này không làm chuyển khoản tiền nào.'],
    ),
    '',
  ].join('\n');
}
