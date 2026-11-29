import type { FundType, RemedyLeg, RemedyType } from '../commands';
import { vnd } from '../vnd';

/*
 * Money legs in words, for the remedy decision and termination emails. Each
 * leg is shown as decided: its role is the party that receives it (D86).
 */

const LEG_TYPES: Record<RemedyType, string> = {
  NONE: 'no transfer',
  PAYMENT_SETTLEMENT: 'payment',
  PAYMENT_REFUND: 'refund',
  DEPOSIT_FORFEITURE: 'forfeited deposit',
  CONTRACTUAL_PENALTY: 'contractual penalty',
  DAMAGES_COMPENSATION: 'damages',
};

const FUNDS: Record<FundType, string> = {
  BUYER_DEPOSIT: "the buyer's deposit",
  SELLER_DEPOSIT: "the seller's deposit",
  MILESTONE_PAYMENT: 'the milestone payment',
};

/** "- 45,000,000.00 VND to the seller:" / "  payment, from the milestone payment". */
export function legLines(leg: RemedyLeg): string[] {
  return [
    `- ${vnd(leg.amount)} to the ${leg.role.toLowerCase()}:`,
    `  ${LEG_TYPES[leg.remedyType]}, from ${FUNDS[leg.fundType]}`,
  ];
}
