import { container } from './docker.mjs';
import { UUID, execute, query } from './db.mjs';

/*
 * The bank ledger of one contract, read straight from the compose bank-db:
 * bank-service publishes no host port, and the check must not trust the
 * services that moved the money. Remaining lock per fund =
 * Σ LOCK − Σ (RELEASE + REFUND + FORFEITURE + PENALTY + DAMAGES)
 * (bank design §7, "terminal ⇒ remaining lock = 0").
 */

/** Every ledger row of the contract, oldest first. */
export function ledgerOf(contractId) {
  if (!UUID.test(contractId)) throw new Error(`not a contract id: ${contractId}`);
  return query(
    process.env.E2E_BANK_DB_CONTAINER ?? container('bank-db'),
    'bank_db',
    `SELECT entry_type, fund_type, amount, milestone_id, remedy_leg_id
       FROM ledger_entry WHERE contract_id = '${contractId}' ORDER BY created_at, entry_id`,
  ).map(([entryType, fundType, amount, milestoneId, remedyLegId]) => ({
    entryType,
    fundType,
    amount,
    milestoneId: milestoneId || null,
    remedyLegId: remedyLegId || null,
  }));
}

/** Remaining lock per fund, in whole cents to stay exact. */
export function remainingLock(entries) {
  const cents = { BUYER_DEPOSIT: 0n, SELLER_DEPOSIT: 0n, MILESTONE_PAYMENT: 0n };
  for (const e of entries) {
    const amount = BigInt(e.amount.replace('.', ''));
    cents[e.fundType] += e.entryType.startsWith('LOCK_') ? amount : -amount;
  }
  return Object.fromEntries(Object.entries(cents).map(([fund, c]) => [fund, formatCents(c)]));
}

const formatCents = (c) => {
  const sign = c < 0n ? '-' : '';
  const abs = c < 0n ? -c : c;
  return `${sign}${abs / 100n}.${String(abs % 100n).padStart(2, '0')}`;
};

const bankDb = () => process.env.E2E_BANK_DB_CONTAINER ?? container('bank-db');

/**
 * The D122 demo switch (bank design §3.6) for one user: while it is on,
 * every bank.lock_requested of theirs fails with INSUFFICIENT_BALANCE. It
 * is the row PUT /internal/v1/bank/demo/insufficient-funds/{userId} writes,
 * written here because bank-service publishes no host port and so that it
 * can be set while bank-service is paused. Needs
 * BANK_DEMO_CONTROLS_ENABLED=true (tests/e2e/compose.e2e.yml): otherwise
 * bank-service never reads it.
 */
export function setInsufficientFunds(userId, insufficient) {
  if (!UUID.test(userId)) throw new Error(`not a user id: ${userId}`);
  execute(
    bankDb(),
    'bank_db',
    `INSERT INTO demo_insufficient_funds (user_id, insufficient, updated_at)
       VALUES ('${userId.toLowerCase()}', ${insufficient ? 'TRUE' : 'FALSE'}, UTC_TIMESTAMP(6))
       ON DUPLICATE KEY UPDATE insufficient = VALUES(insufficient), updated_at = VALUES(updated_at)`,
  );
}

/** Whether the External Verifier emergency lock (bank design §3.5) is ACTIVE now. */
export function systemLocked() {
  return query(bankDb(), 'bank_db', "SELECT COUNT(*) FROM system_lock WHERE status = 'ACTIVE'")[0][0] !== '0';
}

/** Remaining lock of a contract that holds no money any more. */
export const ZERO_LOCK = { BUYER_DEPOSIT: '0.00', SELLER_DEPOSIT: '0.00', MILESTONE_PAYMENT: '0.00' };

/**
 * A clean bank for a scenario: nobody short of money, and the emergency lock
 * released. An ACTIVE lock is not cleared here (only the External Verifier
 * may release it): the scenario fails at once and says so, instead of every
 * bank command of the run failing with SYSTEM_LOCKED.
 */
export function cleanBank(trace) {
  execute(bankDb(), 'bank_db', 'DELETE FROM demo_insufficient_funds');
  if (systemLocked()) {
    throw new Error('The bank emergency lock is ACTIVE: an earlier run did not release it. Run the kill-switch scenario.');
  }
  trace.step('bank clean: no demo insufficient funds, emergency lock released');
}

/** The ledger rows of one entry type. */
export const entriesOf = (ledger, entryType) => ledger.filter((e) => e.entryType === entryType);
