import { capitalize, PARTY_VI } from '../vietnamese';
import type {
  DecisionSource,
  QualityDisposition,
  RemedyFinalizedRequestedCommand,
} from '../commands';
import { COMMAND_KINDS } from '../notification-command-kinds';
import type { NotificationSender } from '../notification-sender';
import { reasonLines } from './breach-reasons';
import { legLines } from './remedy-legs';

/*
 * `notification.remedy_finalized_requested` -> both parties (design §4; D96).
 * Every finalized RemedyDecision, three shapes:
 * - the normal completion (D94): SYSTEM, no breach case, no fault, no
 *   quality, no milestone named, written when the last milestone settles.
 *   The remaining deposits go back; the contract stays ACTIVE until escrow
 *   reports all of its money cleared (D93), so the mail does not call it
 *   closed. Its own kind, CONTRACT_COMPLETED, since this decision finds no
 *   new breach (an earlier one may have);
 * - a quality resolution: the inspection's qualityDisposition, shown with
 *   the final attribution (the contract's x-quality-notification-invariant);
 * - any other decision, with or without a party at fault.
 * Kind REMEDY_FINALIZED for the last two.
 *
 * The email shows what the decision says and nothing it does not: the
 * responsible party is finalBreachingRole, never who asked; each money leg
 * is shown as decided, its role being the party that receives it (D86).
 */

export class NotifyRemedyFinalizedUseCase {
  constructor(private readonly sender: NotificationSender) {}

  /**
   * One email per recipient, each claimed and recorded on its own, in the
   * command's order; a failure rethrows and the redelivery skips whoever is
   * already SENT (as NotifyContractAnchorUseCase).
   */
  async execute(command: RemedyFinalizedRequestedCommand): Promise<void> {
    const completion = isNormalCompletion(command);
    const kind = completion
      ? COMMAND_KINDS.contractCompleted
      : COMMAND_KINDS.remedyFinalized;
    const subject = completion
      ? `[AgriContract] Mọi đợt của hợp đồng ${command.contractId} đã tất toán`
      : `[AgriContract] Quyết định về hợp đồng ${command.contractId}`;
    const body = remedyFinalizedText(command);

    for (const recipient of command.recipients) {
      await this.sender.send(
        command.eventId,
        kind,
        recipient.email,
        subject,
        body,
        recipient.userId,
      );
    }
  }
}

/** The D94 normal-completion decision, by the producer rule of milestone-escrow §2.x. */
export function isNormalCompletion(
  command: RemedyFinalizedRequestedCommand,
): boolean {
  return (
    command.decisionSource === 'SYSTEM' &&
    command.breachCaseId === null &&
    command.finalBreachingRole === null &&
    command.breachReasonCode === null &&
    command.qualityDisposition === null &&
    command.affectedMilestoneIds.length === 0
  );
}

const SOURCES: Record<DecisionSource, string> = {
  SYSTEM: 'nền tảng, theo quy tắc của hợp đồng',
  ARBITRATOR: 'trọng tài',
  INSPECTOR_L1_5: 'giám định Level 1.5',
  INSPECTOR_L2: 'giám định Level 2',
  MUTUAL: 'hai bên, theo thoả thuận',
};

const QUALITY: Record<QualityDisposition, string> = {
  CONFORMING: 'đạt (hàng đúng hợp đồng)',
  PARTIALLY_CONFORMING: 'đạt một phần (một phần hàng đúng hợp đồng)',
  NON_CONFORMING: 'không đạt (hàng không đúng hợp đồng)',
};

const yesNo = (value: boolean): string => (value ? 'có' : 'không');

/**
 * The email text of `contract-completed/v2` (normal completion) and
 * `remedy-finalized/v2` (any other decision). Changing one is a new version
 * of that template: rows already written name the text they sent. Every line
 * stays within 76 characters.
 */
export function remedyFinalizedText(
  command: RemedyFinalizedRequestedCommand,
): string {
  const money =
    command.remedyLegs.length === 0
      ? ['Quyết định này không làm chuyển khoản tiền nào.']
      : [
          'Tiền, theo quyết định (mỗi dòng ghi bên nhận):',
          ...command.remedyLegs.flatMap(legLines),
          '',
          'Nền tảng thực hiện các khoản chuyển này.',
        ];

  if (isNormalCompletion(command)) {
    // D93/D94: this decision is written when the last milestone settles, but
    // the contract stays ACTIVE until escrow reports every fund of it cleared.
    const deposits =
      command.remedyLegs.length === 0
        ? [
            'Hợp đồng không còn tiền cọc nào đang phong tỏa, nên quyết định này không',
            'làm chuyển khoản tiền nào.',
          ]
        : [
            'Quyết định này hoàn lại tiền cọc hợp đồng còn đang phong tỏa.',
            ...money,
          ];
    return [
      'Mọi đợt của hợp đồng trên AgriContract đã tất toán, và nền tảng đã ra',
      'quyết định hoàn tất.',
      '',
      `Hợp đồng:   ${command.contractId}`,
      `Quyết định: ${command.remedyDecisionId}`,
      '',
      'Quyết định này không ghi nhận vi phạm mới và không thay đổi quyết định',
      'nào trước đó của hợp đồng.',
      '',
      ...deposits,
      '',
      'Hợp đồng chưa đóng. Hợp đồng đóng khi nền tảng xác nhận mọi khoản tiền',
      'của hợp đồng đã xử lý xong, kể cả tiền của đợt cuối và các khoản chuyển',
      'trước đó còn đang chờ.',
      '',
    ].join('\n');
  }

  const role = command.finalBreachingRole;
  const headline =
    command.qualityDisposition !== null
      ? [
          'Tranh chấp về hợp đồng của bạn trên AgriContract đã được quyết định',
          'dựa trên chất lượng hàng.',
        ]
      : role !== null
        ? [
            `Đã có quyết định về hợp đồng của bạn trên AgriContract: ${PARTY_VI[role]}`,
            'có lỗi.',
          ]
        : [
            'Đã có quyết định về hợp đồng của bạn trên AgriContract. Không bên',
            'nào có lỗi.',
          ];
  const milestones =
    command.affectedMilestoneIds.length === 0
      ? ['Các đợt:     toàn bộ hợp đồng']
      : ['Các đợt:', ...command.affectedMilestoneIds.map((id) => `- ${id}`)];

  return [
    ...headline,
    '',
    `Hợp đồng:     ${command.contractId}`,
    `Quyết định:   ${command.remedyDecisionId}`,
    `Vụ việc:      ${command.breachCaseId ?? 'không có'}`,
    ...milestones,
    `Người quyết định: ${SOURCES[command.decisionSource]}`,
    `Bên có lỗi:   ${role === null ? 'không bên nào' : capitalize(PARTY_VI[role])}`,
    ...reasonLines('Lý do:        ', command.breachReasonCode),
    ...(command.qualityDisposition === null
      ? []
      : [`Chất lượng:   ${QUALITY[command.qualityDisposition]}`]),
    `Phạt:         ${yesNo(command.penaltyEligible)}`,
    `Uy tín:       ${command.reputationEligible ? 'bị ảnh hưởng' : 'không bị ảnh hưởng'}`,
    '',
    ...money,
    '',
  ].join('\n');
}
