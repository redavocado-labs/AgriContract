import type { BreachReasonCode } from '../commands';

/**
 * The contract's breachReasonCode values in words, for the breach notice and
 * the remedy decision emails. Every code of the enum has an entry: the
 * compiler rejects a code added to BREACH_REASON_CODES without its words.
 */
export const BREACH_REASONS: Record<BreachReasonCode, string> = {
  NON_DELIVERY: 'không giao hàng',
  SHORTFALL: 'giao thiếu so với cam kết',
  LATE_DELIVERY: 'giao hàng chậm',
  QUALITY_BELOW_COMMITTED: 'chất lượng thấp hơn cam kết',
  SIDE_SELLING: 'bán hàng cho người khác',
  PRODUCTION_SHOCK_NON_FM: 'thiếu sản lượng, không phải bất khả kháng',
  FUNDING_FAILURE: 'không phong tỏa tiền của đợt',
  LATE_PAYMENT: 'thanh toán chậm',
  FAILURE_TO_RECEIVE: 'không nhận hàng',
  WRONGFUL_REJECTION: 'từ chối hàng không đúng',
  FORCE_MAJEURE: 'bất khả kháng',
  MUTUAL_EXIT: 'hai bên cùng chấm dứt',
  ACTIVATION_FAILURE: 'không phong tỏa được tiền cọc',
};

/**
 * "Lý do:" lines: the code after the label, its words on the next line
 * under it, so the longest code and words stay within 76 characters.
 */
export const reasonLines = (
  label: string,
  code: BreachReasonCode | null,
): string[] =>
  code === null
    ? [`${label}không có`]
    : [
        `${label}${code}`,
        `${' '.repeat(label.length)}(${BREACH_REASONS[code]})`,
      ];
