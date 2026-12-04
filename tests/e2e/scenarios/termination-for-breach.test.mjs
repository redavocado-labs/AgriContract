/*
 * #279, verification matrix P0 #8/#11h/#11n: termination for breach ends
 * the contract with the money where the decision puts it, and only once
 * nothing is left locked.
 *
 * Two milestones. Milestone 1 is delivered, the buyer flags its quality and
 * the seller concedes with the emailed code (D57/D92): NON_CONFORMING, the
 * seller at fault, FINALIZED at once (a concession has no contest window),
 * the batch refunded to the buyer. That final fault gives the buyer, and
 * only the buyer, the right to terminate (D105). The buyer executes it:
 * the seller forfeits its deposit, the buyer's deposit and the unweighed
 * milestone 2 batch go back to the buyer, and the contract is TERMINATED
 * with nothing left locked. The settled milestone 1 gets no new ledger row.
 *
 * The seller is seller2: the final fault locks the breaching party's
 * trading for days (reputation, D105), which must not stop the scenarios
 * that sell as seller1. On a reused local stack this scenario can run
 * again only once seller2's lock has passed.
 */
import assert from 'node:assert/strict';
import { test } from 'node:test';
import { ZERO_LOCK, cleanBank, entriesOf, ledgerOf, remainingLock } from '../lib/bank.mjs';
import { milestonesOf } from '../lib/db.mjs';
import { config } from '../lib/config.mjs';
import * as f from '../lib/flow.mjs';
import { waitFor } from '../lib/poll.mjs';
import { cannotActivateToday, runScenario } from '../lib/scenario.mjs';

test('termination for breach: seller concedes a quality flag, buyer terminates, seller deposit forfeited', { skip: cannotActivateToday() ?? false }, async () => {
  await runScenario('termination-for-breach', async ({ api, trace }) => f.withSeller(config.users.seller2, async () => {
    cleanBank(trace);
    const t = await f.tokens();
    const listing = await f.coffeeListing(api, trace, t);
    const offered = await f.offer(api, trace, t, listing, [1000, 1000]);
    const contractId = offered.contractId;
    await f.sign(api, trace, offered, 'BUYER');
    await f.sign(api, trace, offered, 'SELLER');
    const active = await f.contractReaches(api, trace, t, contractId, 'ACTIVE', (c) =>
      milestonesOf(c).every((m) => m.fundingStatus === 'LOCKED' && m.status === 'IN_PROGRESS'),
    );
    const [delivered, abandoned] = milestonesOf(active);
    trace.remember('deliveredMilestoneId', delivered.milestoneId);
    trace.remember('abandonedMilestoneId', abandoned.milestoneId);

    await f.deliver(api, trace, t, contractId, delivered.milestoneId, 1000, 1000);
    await f.flag(api, trace, t, contractId, delivered.milestoneId, 'QUALITY');
    await f.concede(api, trace, offered, delivered.milestoneId, 'SELLER');
    await f.milestoneReaches(api, trace, t, contractId, delivered.milestoneId, 'SETTLED', (m) =>
      m.milestone?.status === 'SETTLED',
    );

    const withRight = await f.contractReaches(api, trace, t, contractId, 'ACTIVE', (c) =>
      (c.terminationRights ?? []).some((r) => r.holderRole === 'BUYER' && !r.blocked),
    );
    const right = withRight.terminationRights.find((r) => r.holderRole === 'BUYER');
    trace.remember('terminationRight', right);
    assert.ok(
      !(withRight.terminationRights ?? []).some((r) => r.holderRole === 'SELLER'),
      'the party at fault must not hold a right to terminate',
    );
    // The concession's legs reach the bank after the milestone shows SETTLED: wait until its batch is cleared.
    const settledRows = await waitFor(
      trace,
      `milestone ${delivered.milestoneId} batch cleared in the ledger`,
      () => ledgerOf(contractId).filter((e) => e.milestoneId === delivered.milestoneId),
      (rows) => remainingLock(rows).MILESTONE_PAYMENT === '0.00',
    );

    await f.terminateForBreach(api, trace, t, contractId, right);
    const ended = await f.contractReaches(api, trace, t, contractId, 'TERMINATED');
    trace.remember('terminalDecision', ended.terminalDecision);

    const ledger = ledgerOf(contractId);
    trace.remember('ledger', ledger);
    assert.deepEqual(remainingLock(ledger), ZERO_LOCK);
    // The breaching seller forfeits its deposit; the buyer is never sanctioned.
    const forfeited = entriesOf(ledger, 'DEPOSIT_FORFEITURE');
    assert.ok(forfeited.length > 0, 'no deposit forfeiture for the breaching seller');
    assert.ok(forfeited.every((e) => e.fundType === 'SELLER_DEPOSIT'), `forfeiture outside the seller deposit: ${JSON.stringify(forfeited)}`);
    assert.ok(
      entriesOf(ledger, 'CONTRACTUAL_PENALTY').every((e) => e.fundType === 'SELLER_DEPOSIT'),
      'a penalty was taken from the buyer',
    );
    // Pro rata: the settled milestone keeps exactly the rows it had.
    assert.deepEqual(
      ledger.filter((e) => e.milestoneId === delivered.milestoneId),
      settledRows,
      'the termination moved money of the settled milestone',
    );
  }));
});
