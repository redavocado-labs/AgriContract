/*
 * #279, verification matrix P0 #11m: a milestone batch that cannot be
 * funded does not lock money it does not have, and recovers.
 *
 * Both deposits lock; then, before the milestone batch is locked, the buyer
 * runs out of money (bank demo switch, D122). To place the switch exactly
 * between the two, bank-service is paused once both deposit rows are in
 * the ledger: the batch's bank.lock_requested waits in RabbitMQ and is
 * handled after unpause with the switch on. Every retry fails, the
 * milestone is FUNDING_FAILED with nothing locked for it. The buyer tops
 * up, OPERATOR retries the funding (#239), the batch locks and the
 * milestone is delivered and settled: the contract ends SETTLED with
 * nothing left locked.
 */
import assert from 'node:assert/strict';
import { randomUUID } from 'node:crypto';
import { test } from 'node:test';
import { ZERO_LOCK, cleanBank, entriesOf, ledgerOf, remainingLock, setInsufficientFunds } from '../lib/bank.mjs';
import { milestonesOf } from '../lib/db.mjs';
import { container, pause, unpause } from '../lib/docker.mjs';
import * as f from '../lib/flow.mjs';
import { waitFor } from '../lib/poll.mjs';
import { cannotActivateToday, runScenario } from '../lib/scenario.mjs';

const RETRIES_MS = 180_000;
const BANK = container('bank-service');

test('funding failure: milestone batch fails while deposits hold, operator retry after top-up, settles', { skip: cannotActivateToday() ?? false }, async () => {
  await runScenario('funding-failure', async ({ api, trace }) => {
    cleanBank(trace);
    const t = await f.tokens();
    const listing = await f.coffeeListing(api, trace, t);
    const offered = await f.offer(api, trace, t, listing, [1000]);
    const contractId = offered.contractId;
    await f.sign(api, trace, offered, 'BUYER');
    await f.sign(api, trace, offered, 'SELLER');

    let paused = false;
    try {
      await waitFor(
        trace,
        `both deposits of ${contractId} in the ledger`,
        () => ledgerOf(contractId),
        (l) => entriesOf(l, 'LOCK_BUYER_DEPOSIT').length === 1 && entriesOf(l, 'LOCK_SELLER_DEPOSIT').length === 1,
        { everyMs: 200 },
      );
      pause(trace, BANK);
      paused = true;
      // The batch is several outbox hops behind the deposits; if it got through anyway, say so rather than flake.
      assert.equal(
        entriesOf(ledgerOf(contractId), 'LOCK_MILESTONE').length,
        0,
        'the milestone batch locked before bank-service could be paused',
      );
      setInsufficientFunds(offered.buyerId, true);
      trace.step(`buyer ${offered.buyerId} short of money`);
      unpause(trace, BANK);
      paused = false;

      const failed = await f.contractReaches(
        api,
        trace,
        t,
        contractId,
        'ACTIVE',
        (c) => milestonesOf(c)[0].fundingStatus === 'FUNDING_FAILED',
        { timeoutMs: RETRIES_MS },
      );
      const [milestone] = milestonesOf(failed);
      trace.remember('milestoneId', milestone.milestoneId);
      const held = ledgerOf(contractId);
      trace.remember('ledgerAfterFundingFailure', held);
      assert.equal(entriesOf(held, 'LOCK_MILESTONE').length, 0, 'a batch locked although the buyer is short');
      assert.equal(remainingLock(held).MILESTONE_PAYMENT, '0.00');
      assert.notEqual(remainingLock(held).BUYER_DEPOSIT, '0.00', 'the deposits must stay locked');

      // Cure: the buyer has money again and OPERATOR retries the lock.
      setInsufficientFunds(offered.buyerId, false);
      await f.retryFunding(api, trace, t, contractId, milestone.milestoneId);
      await f.contractReaches(api, trace, t, contractId, 'ACTIVE', (c) =>
        milestonesOf(c).every((m) => m.fundingStatus === 'LOCKED' && m.status === 'IN_PROGRESS'),
      );

      await f.deliver(api, trace, t, contractId, milestone.milestoneId, 1000, 1000);
      await f.confirmClean(api, trace, t, contractId, milestone.milestoneId, randomUUID());
      await f.contractReaches(api, trace, t, contractId, 'SETTLED');
      const ledger = ledgerOf(contractId);
      trace.remember('ledger', ledger);
      assert.equal(entriesOf(ledger, 'LOCK_MILESTONE').length, 1, 'the batch must be locked exactly once');
      assert.deepEqual(remainingLock(ledger), ZERO_LOCK);
    } finally {
      if (paused) unpause(trace, BANK);
      setInsufficientFunds(offered.buyerId, false);
    }
  });
});
