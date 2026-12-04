/*
 * #279, verification matrix P0 #9 and #11: the External Verifier kill switch
 * stops every money movement, and a deposit lock stopped by it recovers.
 *
 * Through the gateway, unsigned by any JWT: an unknown key, a bad
 * signature, a request for the other action, a stale timestamp and an
 * oversized body are refused with their exact codes; a valid ES256 lock is
 * accepted once and its replay is NONCE_REPLAYED. While the lock is
 * ACTIVE both deposit locks of a freshly signed contract fail
 * (SYSTEM_LOCKED) until escrow gives up, and no ledger row is written. The
 * verifier unlocks, OPERATOR retries the deposit lock, the contract
 * activates, and the parties end it by agreement with nothing left locked.
 *
 * The lock is global: it is released in `finally` whatever happens, and
 * one left ACTIVE by an aborted run is released first.
 */
import assert from 'node:assert/strict';
import { test } from 'node:test';
import { ZERO_LOCK, cleanBank, ledgerOf, remainingLock, systemLocked } from '../lib/bank.mjs';
import { milestonesOf } from '../lib/db.mjs';
import * as f from '../lib/flow.mjs';
import { cannotActivateToday, runScenario } from '../lib/scenario.mjs';
import { keyIdOf, sendVerifierRequest, strangerKey, verifierKey, verifierRequest } from '../lib/verifier.mjs';

const RETRIES_MS = 180_000;

const refused = async (api, action, request, status, code) => {
  const res = await sendVerifierRequest(api, action, request, [status]);
  assert.equal(res.body?.code, code, `${action} refusal: ${JSON.stringify(res.body)}`);
};

test('kill switch: verifier requests checked, money stops while locked, deposit lock recovers after unlock', { skip: cannotActivateToday() ?? false }, async () => {
  await runScenario('kill-switch', async ({ api, trace }) => {
    if (systemLocked()) {
      trace.step('an earlier run left the emergency lock ACTIVE: unlock it first');
      await sendVerifierRequest(api, 'UNLOCK', verifierRequest('UNLOCK'));
    }
    cleanBank(trace);

    // Refusals (bank design §3.5.3): 401 for anything not signed by the registered key, as signed.
    trace.step('refused verifier requests');
    const stranger = strangerKey();
    await refused(api, 'LOCK', verifierRequest('LOCK', { key: stranger }), 401, 'EXTERNAL_KEY_UNKNOWN');
    await refused(
      api,
      'LOCK',
      verifierRequest('LOCK', { key: stranger, keyId: keyIdOf(verifierKey()) }),
      401,
      'EXTERNAL_SIGNATURE_INVALID',
    );
    await refused(api, 'UNLOCK', verifierRequest('LOCK'), 401, 'EXTERNAL_SIGNATURE_INVALID');
    await refused(
      api,
      'LOCK',
      verifierRequest('LOCK', { payload: { timestamp: new Date(Date.now() - 10 * 60_000).toISOString() } }),
      401,
      'SIGNATURE_TIMESTAMP_OUT_OF_WINDOW',
    );
    // The gateway caps the body at 64 KB before bank-service reads it.
    await sendVerifierRequest(api, 'LOCK', verifierRequest('LOCK', { signed: { reason: 'x'.repeat(70_000) } }), [413]);
    assert.equal(systemLocked(), false, 'a refused request locked the system');

    trace.step('emergency lock');
    const lock = verifierRequest('LOCK');
    await sendVerifierRequest(api, 'LOCK', lock);
    try {
      assert.equal(systemLocked(), true);
      await refused(api, 'LOCK', lock, 409, 'NONCE_REPLAYED');

      // Every bank command fails while locked: both deposits, retried until escrow gives up.
      const t = await f.tokens();
      const listing = await f.coffeeListing(api, trace, t);
      const offered = await f.offer(api, trace, t, listing, [1000]);
      await f.sign(api, trace, offered, 'BUYER');
      await f.sign(api, trace, offered, 'SELLER');
      const failed = await f.depositLockFailed(api, trace, t, offered.contractId, { timeoutMs: RETRIES_MS });
      trace.remember('activationRecovery', failed.activationRecovery);
      assert.deepEqual(ledgerOf(offered.contractId), [], 'money moved while the emergency lock was ACTIVE');

      trace.step('emergency unlock');
      await sendVerifierRequest(api, 'UNLOCK', verifierRequest('UNLOCK'));
      assert.equal(systemLocked(), false);

      await f.retryDepositLock(api, trace, t, offered.contractId);
      await f.contractReaches(api, trace, t, offered.contractId, 'ACTIVE', (c) =>
        milestonesOf(c).every((m) => m.fundingStatus === 'LOCKED' && m.status === 'IN_PROGRESS'),
      );

      await f.terminateByAgreement(api, trace, t, offered.contractId);
      const ended = await f.contractReaches(api, trace, t, offered.contractId, 'TERMINATED');
      const ledger = ledgerOf(offered.contractId);
      trace.remember('ledger', ledger);
      assert.deepEqual(remainingLock(ledger), ZERO_LOCK);
      assert.equal(ended.terminalDecision?.remedyDecision?.finalBreachingRole ?? null, null);
    } finally {
      if (systemLocked()) {
        trace.step('release the emergency lock left by the failure');
        await sendVerifierRequest(api, 'UNLOCK', verifierRequest('UNLOCK'));
      }
    }
  });
});
