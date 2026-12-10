import { PARTY_VI } from '../vietnamese';
import type { FundType, RemedyLeg, RemedyType } from '../commands';
import { vnd } from '../vnd';

/*
 * Money legs in words, for the remedy decision and termination emails. Each
 * leg is shown as decided: its role is the party that receives it (D86).
 */

const LEG_TYPES: Record<RemedyType, string> = {
  NONE: 'không chuyển tiền',
  PAYMENT_SETTLEMENT: 'thanh toán',
  PAYMENT_REFUND: 'hoàn tiền',
  DEPOSIT_FORFEITURE: 'mất tiền cọc',
  CONTRACTUAL_PENALTY: 'phạt vi phạm hợp đồng',
  DAMAGES_COMPENSATION: 'bồi thường thiệt hại',
};

const FUNDS: Record<FundType, string> = {
  BUYER_DEPOSIT: 'tiền cọc của bên mua',
  SELLER_DEPOSIT: 'tiền cọc của bên bán',
  MILESTONE_PAYMENT: 'tiền của đợt',
};

/** "- 45.000.000,00 ₫ cho bên bán:" / "  thanh toán, từ tiền của đợt". */
export function legLines(leg: RemedyLeg): string[] {
  return [
    `- ${vnd(leg.amount)} cho ${PARTY_VI[leg.role]}:`,
    `  ${LEG_TYPES[leg.remedyType]}, từ ${FUNDS[leg.fundType]}`,
  ];
}
