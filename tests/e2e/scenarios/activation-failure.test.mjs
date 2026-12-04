/*
 * #279, verification matrix P0 #11/#11b/#11i: a deposit lock that cannot
 * complete does not leave money stuck.
 *
 * The buyer is short of money (bank demo switch, D122), so the buyer
 * deposit lock fails on every retry while the seller deposit locks: a
 * partial lock. escrow gives up (escrow.deposit_lock_failed), the contract
 * stays SIGNED and shows activationRecovery. Both parties ask to cancel
 * with the emailed code, the locked seller deposit is refunded
 * (ACTIVATION_REFUND_PENDING) and only then is the contract
 * ACTIVATION_FAILED, with nothing left locked and no penalty.
 */
import assert from 'node:assert/strict';
import { test } from 'node:test';
import { ZERO_LOCK, cleanBank, entriesOf, ledgerOf, remainingLock, setInsufficientFunds } from '../lib/bank.mjs';
import * as f from '../lib/flow.mjs';
import { cannotActivateToday, runScenario } from '../lib/scenario.mjs';

/** escrow's demo retry schedule (10 s, 20 s, 30 s, tests/e2e/compose.e2e.yml) plus the hops around it. */
const RETRIES_MS = 180_000;

test('activation failure: buyer deposit never locks, both parties cancel, seller deposit refunded', { skip: cannotActivateToday() ?? false }, async () => {
  await runScenario('activation-failure', async ({ api, trace }) => {
    cleanBank(trace);
    const t = await f.tokens();
    const listing = await f.coffeeListing(api, trace, t);
    const offered = await f.offer(api, trace, t, listing, [1000]);
    setInsufficientFunds(offered.buyerId, true);
    trace.step(`buyer ${offered.buyerId} short of money`);
    try {
      await f.sign(api, trace, offered, 'BUYER');
      await f.sign(api, trace, offered, 'SELLER');

      const failed = await f.depositLockFailed(api, trace, t, offered.contractId, { timeoutMs: RETRIES_MS });
      trace.remember('activationRecovery', failed.activationRecovery);
      const partial = ledgerOf(offered.contractId);
      trace.remember('ledgerAfterLockFailure', partial);
      assert.equal(entriesOf(partial, 'LOCK_BUYER_DEPOSIT').length, 0, 'the buyer deposit locked although the buyer is short');
      assert.equal(entriesOf(partial, 'LOCK_SELLER_DEPOSIT').length, 1, 'the seller deposit should be locked once');
      assert.notEqual(remainingLock(partial).SELLER_DEPOSIT, '0.00');

      // Both parties stand behind the cancel: the refund starts at once (no 5 business day wait).
      await f.cancelActivation(api, trace, offered, 'BUYER');
      await f.cancelActivation(api, trace, offered, 'SELLER');
      const ended = await f.contractReaches(api, trace, t, offered.contractId, 'ACTIVATION_FAILED');

      const ledger = ledgerOf(offered.contractId);
      trace.remember('ledger', ledger);
      assert.deepEqual(remainingLock(ledger), ZERO_LOCK);
      // No fault: the seller deposit goes back to the seller, nothing is forfeited or charged.
      for (const sanction of ['DEPOSIT_FORFEITURE', 'CONTRACTUAL_PENALTY', 'DAMAGES_COMPENSATION']) {
        assert.equal(entriesOf(ledger, sanction).length, 0, `${sanction} on a no-fault activation failure`);
      }
      assert.equal(ended.terminalDecision?.remedyDecision?.finalBreachingRole ?? null, null);
    } finally {
      setInsufficientFunds(offered.buyerId, false);
    }
  });
});
