/*
 * #279, verification matrix P0 #11l/#11p: a mutual replacement links the
 * two contracts and counts no money twice.
 *
 * An ACTIVE contract with its deposits and batch locked. The buyer proposes
 * a replacement with a smaller quantity (D128), the seller confirms, and
 * both sign the draft with the emailed code. The second signature is the
 * commit point: the old contract refunds every lock with no-fault legs and
 * becomes SUPERSEDED (supersededByContractId), with nothing left locked;
 * only then does the replacement (replacesContractId) lock its own
 * deposits from zero and activate. The parties then end the replacement by
 * agreement, so the run leaves no money locked.
 */
import assert from 'node:assert/strict';
import { test } from 'node:test';
import { ZERO_LOCK, cleanBank, entriesOf, ledgerOf, remainingLock } from '../lib/bank.mjs';
import { milestonesOf } from '../lib/db.mjs';
import * as f from '../lib/flow.mjs';
import { cannotActivateToday, runScenario } from '../lib/scenario.mjs';

const activeAndFunded = (c) => milestonesOf(c).every((m) => m.fundingStatus === 'LOCKED' && m.status === 'IN_PROGRESS');

test('supersede: replacement signed, old contract refunded to zero and SUPERSEDED, new one locks from zero', { skip: cannotActivateToday() ?? false }, async () => {
  await runScenario('supersede', async ({ api, trace }) => {
    cleanBank(trace);
    const t = await f.tokens();
    const listing = await f.coffeeListing(api, trace, t);
    const old = await f.offer(api, trace, t, listing, [1000]);
    await f.sign(api, trace, old, 'BUYER');
    await f.sign(api, trace, old, 'SELLER');
    await f.contractReaches(api, trace, t, old.contractId, 'ACTIVE', activeAndFunded);

    const proposed = await f.proposeReplacement(api, trace, t, old.contractId, listing, [800]);
    assert.equal(proposed.status, 'OFFERED');
    await f.confirmReplacement(api, trace, t, old.contractId);

    // Until the second signature the old contract keeps running. The link is read from the draft as the
    // contract screen reads it (the 201 of the proposal does not carry replacesContractId yet).
    const draft = await f.getContract(api, t, proposed.contractId);
    assert.equal(draft.replacesContractId, old.contractId);
    await f.sign(api, trace, draft, 'BUYER');
    assert.equal((await f.getContract(api, t, old.contractId)).status, 'ACTIVE');
    await f.sign(api, trace, draft, 'SELLER');

    const superseded = await f.contractReaches(api, trace, t, old.contractId, 'SUPERSEDED');
    assert.equal(superseded.supersededByContractId, proposed.contractId);
    const oldLedger = ledgerOf(old.contractId);
    trace.remember('oldLedger', oldLedger);
    assert.deepEqual(remainingLock(oldLedger), ZERO_LOCK);
    for (const sanction of ['DEPOSIT_FORFEITURE', 'CONTRACTUAL_PENALTY', 'DAMAGES_COMPENSATION']) {
      assert.equal(entriesOf(oldLedger, sanction).length, 0, `${sanction} on a no-fault replacement`);
    }

    const replacement = await f.contractReaches(api, trace, t, proposed.contractId, 'ACTIVE', activeAndFunded);
    assert.equal(replacement.replacesContractId, old.contractId);
    const newLedger = ledgerOf(proposed.contractId);
    trace.remember('newLedger', newLedger);
    // From zero: the new contract's ledger holds only its own locks, one per fund.
    assert.deepEqual(
      newLedger.map((e) => e.entryType).sort(),
      ['LOCK_BUYER_DEPOSIT', 'LOCK_MILESTONE', 'LOCK_SELLER_DEPOSIT'],
    );

    await f.terminateByAgreement(api, trace, t, proposed.contractId);
    await f.contractReaches(api, trace, t, proposed.contractId, 'TERMINATED');
    assert.deepEqual(remainingLock(ledgerOf(proposed.contractId)), ZERO_LOCK);
    assert.deepEqual(ledgerOf(old.contractId), oldLedger, 'ending the replacement moved money of the old contract');
  });
});
