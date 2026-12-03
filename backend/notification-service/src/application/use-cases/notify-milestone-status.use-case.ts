import type {
  MilestoneStatusRequestedCommand,
  MilestoneStatusType,
  NotificationRecipient,
} from '../commands';
import { COMMAND_KINDS } from '../notification-command-kinds';
import type { NotificationSender } from '../notification-sender';
import { vietnamInstant } from '../vietnam-time';
import { vnd } from '../vnd';

/*
 * `notification.milestone_status_requested` -> the recipients the command
 * names (design §4; milestone-escrow design §3.2; D96). One kind per
 * statusType. contract-service publishes four of them today:
 * - WEIGHED (buyer): the seller weighed; receive, weigh, then confirm or flag;
 * - BUYER_RECEIVE_REMINDER (buyer): the receive window passed;
 * - CONFIRMED (buyer, seller): the milestone settled, and how;
 * - FLAGGED (seller): the buyer disputes weight or quality; answer by the
 *   deadline, and what silence means (D82).
 * FORCE_MAJEURE, LEVEL2_OPTOUT_REQUESTED, PENALTY and PROVISIONAL_LEVEL2
 * belong to later flows with no statusData defined yet: their emails say
 * what changed and point to the contract, without details they cannot know.
 *
 * statusData is a free object in the contract. The email shows a value only
 * when it has the expected shape (a count, a weight, an amount, a known
 * code); anything else is left out rather than printed as sent.
 */

type Kind = (typeof COMMAND_KINDS)[keyof typeof COMMAND_KINDS];

const KINDS: Record<MilestoneStatusType, Kind> = {
  WEIGHED: COMMAND_KINDS.milestoneWeighed,
  CONFIRMED: COMMAND_KINDS.milestoneConfirmed,
  FLAGGED: COMMAND_KINDS.milestoneFlagged,
  FORCE_MAJEURE: COMMAND_KINDS.milestoneForceMajeure,
  LEVEL2_OPTOUT_REQUESTED: COMMAND_KINDS.milestoneLevel2OptoutRequested,
  BUYER_RECEIVE_REMINDER: COMMAND_KINDS.milestoneBuyerReceiveReminder,
  PENALTY: COMMAND_KINDS.milestonePenalty,
  PROVISIONAL_LEVEL2: COMMAND_KINDS.milestoneProvisionalLevel2,
};

const SUBJECTS: Record<MilestoneStatusType, string> = {
  WEIGHED: 'bên bán đã cân giao',
  CONFIRMED: 'đã tất toán',
  FLAGGED: 'bên mua báo lỗi',
  FORCE_MAJEURE: 'yêu cầu bất khả kháng',
  LEVEL2_OPTOUT_REQUESTED: 'chọn mức giải ngân tạm',
  BUYER_RECEIVE_REMINDER: 'đang chờ nhận hàng',
  PENALTY: 'phạt vi phạm',
  PROVISIONAL_LEVEL2: 'giải ngân tạm trong giám định Level 2',
};

export class NotifyMilestoneStatusUseCase {
  constructor(private readonly sender: NotificationSender) {}

  /**
   * One email per recipient, each claimed and recorded on its own, in the
   * command's order; a failure rethrows and the redelivery skips whoever is
   * already SENT (as NotifyContractAnchorUseCase).
   */
  async execute(command: MilestoneStatusRequestedCommand): Promise<void> {
    const index = positiveInt(command.statusData, 'milestoneIndex');
    const milestone = index === null ? 'Một đợt' : `Đợt ${index}`;
    const subject = `[AgriContract] ${milestone} của hợp đồng ${command.contractId}: ${SUBJECTS[command.statusType]}`;

    for (const recipient of command.recipients) {
      await this.sender.send(
        command.eventId,
        KINDS[command.statusType],
        recipient.email,
        subject,
        milestoneStatusText(command, recipient),
        recipient.userId,
      );
    }
  }
}

type Data = Record<string, unknown> | null;

/** A whole number from 1 to 999999, or null. */
function positiveInt(data: Data, key: string): number | null {
  const value = data?.[key];
  return typeof value === 'number' &&
    Number.isInteger(value) &&
    value >= 1 &&
    value <= 999_999
    ? value
    : null;
}

/** A plain decimal weight ("1200", "1199.5") as sent, or null. */
function kg(data: Data, key: string): string | null {
  const value = data?.[key];
  const text = typeof value === 'number' ? String(value) : value;
  return typeof text === 'string' && /^\d{1,12}(\.\d{1,6})?$/.test(text)
    ? `${text} kg`
    : null;
}

/** The contract's money ("45000000.00") as grouped VND, or null. */
function amount(data: Data, key: string): string | null {
  const value = data?.[key];
  return typeof value === 'string' &&
    value.length <= 19 &&
    /^\d+\.\d{2}$/.test(value)
    ? vnd(value)
    : null;
}

/** A value of `known`, or null. */
function code<T extends string>(
  data: Data,
  key: string,
  known: readonly T[],
): T | null {
  const value = data?.[key];
  return (known as readonly unknown[]).includes(value) ? (value as T) : null;
}

/** "Label: value" lines for the values that are there. */
function details(rows: Array<[string, string | null]>): string[] {
  return rows
    .filter((row): row is [string, string] => row[1] !== null)
    .map(([label, value]) => `${label.padEnd(17)}${value}`);
}

const SETTLEMENT_PATHS = {
  CLEAN_CONFIRMED: ['Bên mua đã xác nhận nhận hàng.'],
  CLEAN_AUTO_CONFIRMED: [
    'Hết hạn xác nhận mà bên mua không làm gì, nên đợt được coi là đã xác',
    'nhận.',
  ],
  SELLER_SILENT_QUANTITY: [
    'Bên bán không trả lời báo lỗi khối lượng của bên mua đúng hạn, nên đợt',
    'được tất toán theo cân của bên mua, không phạt.',
  ],
  // The paths of the frozen settlement enum (golden-flow-api.yaml, #872):
  // contract-service publishes these in place of DISPUTE_RESOLVED once #872
  // lands; until then no row was ever written with them, so milestone-
  // confirmed/v2 keeps its version.
  INSPECTION_RESOLVED: [
    'Đợt được tất toán theo kết quả giám định đã được duyệt.',
  ],
  CONCEDED: [
    'Một bên đã chấp nhận yêu cầu của bên kia trong tranh chấp, nên đợt được',
    'tất toán theo yêu cầu đó.',
  ],
  MUTUAL_SETTLEMENT: [
    'Hai bên đã thoả thuận số tiền giải quyết tranh chấp, nên đợt được tất',
    'toán theo số tiền đó.',
  ],
  // Older values, still read until contract-service stops sending them.
  INSPECTED_CONFORMING: ['Giám định Level 1.5 kết luận hàng đạt yêu cầu.'],
  DISPUTE_RESOLVED: [
    'Đợt được tất toán theo quyết định về tranh chấp của đợt.',
  ],
} as const;
const PATHS = Object.keys(SETTLEMENT_PATHS) as Array<
  keyof typeof SETTLEMENT_PATHS
>;

const OPEN_THE_CONTRACT = [
  'Mở hợp đồng trên AgriContract để xem chi tiết và các việc bạn có thể làm.',
];

interface Text {
  intro: string[];
  details: string[];
  deadline: string;
  action: string[];
}

function textOf(
  command: MilestoneStatusRequestedCommand,
  role: NotificationRecipient['role'],
): Text {
  const data = command.statusData;
  const isBuyer = role === 'BUYER';
  const isSeller = role === 'SELLER';

  switch (command.statusType) {
    case 'WEIGHED': {
      const declaration = positiveInt(data, 'declarationNumber');
      return {
        intro: [
          'Bên bán đã cân giao một đợt của hợp đồng trên AgriContract và khai',
          'khối lượng.',
        ],
        details: details([
          ['Khối lượng khai:', kg(data, 'sellerDeclaredWeightKg')],
          ['Lần khai:', declaration === null ? null : `số ${declaration}`],
          ['Cam kết:', kg(data, 'committedQuantityKg')],
        ]),
        deadline: 'Hạn:',
        action: isBuyer
          ? [
              'Nhận hàng, cân và ghi nhận cân nhận trên AgriContract. Sau đó,',
              'trong thời hạn xác nhận, hãy xác nhận đợt hoặc báo lỗi về khối',
              'lượng hay chất lượng.',
              'Bên bán được sửa lần khai trong vòng một giờ kể từ lần khai đầu,',
              'và chỉ khi bạn chưa ghi nhận cân nhận; mỗi lần sửa bạn đều nhận',
              'email.',
            ]
          : [
              'Bên mua đã được đề nghị nhận và cân hàng, sau đó xác nhận đợt hoặc',
              'báo lỗi.',
            ],
      };
    }
    case 'BUYER_RECEIVE_REMINDER':
      return {
        intro: [
          'Bên bán đã cân giao một đợt của hợp đồng trên AgriContract và đã hết',
          'thời gian nhận hàng, nhưng bên mua chưa ghi nhận cân nhận.',
        ],
        details: details([
          ['Khối lượng khai:', kg(data, 'sellerDeclaredWeightKg')],
          ['Cam kết:', kg(data, 'committedQuantityKg')],
        ]),
        deadline: 'Hạn:',
        action: isBuyer
          ? [
              'Nhận hàng, cân và ghi nhận cân nhận trên AgriContract. Đợt không',
              'được tất toán chỉ theo cân của bên bán: nếu bạn im lặng, đợt được',
              'quyết định theo bằng chứng hiện có.',
            ]
          : ['Bên mua đã được nhắc nhận và cân hàng.'],
      };
    case 'CONFIRMED': {
      const path = code(data, 'settlementPath', PATHS);
      return {
        intro: [
          'Một đợt của hợp đồng trên AgriContract đã tất toán.',
          ...(path === null ? [] : SETTLEMENT_PATHS[path]),
        ],
        details: details([
          ['Khối lượng tính:', kg(data, 'billableQuantityKg')],
          ['Cho bên bán:', amount(data, 'sellerAmount')],
          ['Hoàn bên mua:', amount(data, 'buyerRefundAmount')],
        ]),
        deadline: 'Hạn:',
        action: [
          'Nền tảng trả các khoản này từ tiền của đợt đang phong tỏa: cho bên bán',
          'tiền hàng, và hoàn phần còn lại cho bên mua.',
        ],
      };
    }
    case 'FLAGGED': {
      const issue = code(data, 'issueType', ['QUANTITY', 'QUALITY'] as const);
      const silence =
        issue === 'QUANTITY'
          ? [
              'Nếu bên bán không trả lời đúng hạn, đợt được tất toán theo cân của',
              'bên mua, không phạt.',
            ]
          : issue === 'QUALITY'
            ? [
                'Nếu bên bán không trả lời đúng hạn, nền tảng phản đối báo lỗi thay',
                'bên bán và đợt được chuyển sang giám định.',
              ]
            : [];
      return {
        intro: [
          'Bên mua đã báo lỗi một đợt của hợp đồng trên AgriContract:',
          issue === 'QUANTITY'
            ? 'bên mua không đồng ý khối lượng.'
            : issue === 'QUALITY'
              ? 'bên mua không đồng ý chất lượng hàng.'
              : 'bên mua không đồng ý đợt giao.',
        ],
        details: details([['Cam kết:', kg(data, 'committedQuantityKg')]]),
        deadline: 'Trả lời trước:',
        action: isSeller
          ? [
              'Trước hạn, hãy chấp nhận hoặc phản đối báo lỗi. Phản đối sẽ mở một',
              'vụ việc vi phạm và chuyển đợt sang giám định Level 1.5.',
              ...silence,
            ]
          : [
              'Bên bán đã được đề nghị chấp nhận hoặc phản đối báo lỗi.',
              ...silence,
            ],
      };
    }
    case 'FORCE_MAJEURE':
      return generic(['Có yêu cầu bất khả kháng liên quan đến đợt này.']);
    case 'LEVEL2_OPTOUT_REQUESTED':
      return generic([
        'Trong thời gian giám định Level 2, một phần tiền của đợt được giải',
        'ngân tạm cho bên bán. Bên mua chọn mức: mức giải ngân cao hoặc mức',
        'thấp. Nếu bên mua không chọn trước hạn, áp dụng mức thấp.',
      ]);
    case 'PENALTY':
      return generic(['Đợt này bị áp dụng phạt vi phạm.']);
    case 'PROVISIONAL_LEVEL2':
      return generic([
        'Một phần tiền của đợt được giải ngân tạm trong thời gian giám định',
        'Level 2.',
      ]);
  }
}

function generic(what: string[]): Text {
  return {
    intro: [
      'Trạng thái một đợt của hợp đồng trên AgriContract đã thay đổi.',
      ...what,
    ],
    details: [],
    deadline: 'Hạn:',
    action: OPEN_THE_CONTRACT,
  };
}

/**
 * The email text of the eight templates `milestone-<status>/v2`. Changing one
 * is a new version of that template: rows already written name the text they
 * sent. Every line stays within 76 characters, and the ids read unbroken.
 */
export function milestoneStatusText(
  command: MilestoneStatusRequestedCommand,
  recipient: NotificationRecipient,
): string {
  const text = textOf(command, recipient.role);
  const index = positiveInt(command.statusData, 'milestoneIndex');
  const lines = [
    ...text.intro,
    '',
    `Hợp đồng:        ${command.contractId}`,
    `Mã đợt:          ${command.milestoneId}`,
    ...(index === null ? [] : [`Đợt số:          ${index}`]),
    ...text.details,
  ];
  if (command.deadline !== null) {
    const deadline = new Date(command.deadline);
    lines.push(text.deadline, `${vietnamInstant(deadline)}`);
  }
  lines.push('', ...text.action, '');
  return lines.join('\n');
}
