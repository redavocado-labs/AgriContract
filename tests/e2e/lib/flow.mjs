import { randomUUID } from 'node:crypto';
import { businessDaysAfter, todayIct } from './calendar.mjs';
import { config } from './config.mjs';
import {
  STATEMENT_VERSIONS,
  buyerReceiptHash,
  cleanReceiptHash,
  contestHash,
  flagHash,
  sellerWeighHash,
} from './consent.mjs';
import { freshLogin, passwordToken } from './keycloak.mjs';
import {
  CANCEL_ACTIVATION_SUBJECT,
  CONCEDE_DISPUTE_SUBJECT,
  CONFIRM_MUTUAL_TERMINATION_SUBJECT,
  SIGNING_SUBJECT,
  TERMINATE_FOR_BREACH_SUBJECT,
  otpCode,
} from './mailhog.mjs';
import { waitFor } from './poll.mjs';

/*
 * The steps of the golden flow, through the gateway as the frontend calls
 * it, each waiting for the asynchronous effect it starts. Scenarios compose
 * them; every id they create goes to the trace.
 */

/** A 1x1 PNG: the smallest file file-service accepts and ClamAV passes. */
export const PNG = Buffer.from(
  'iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mP8z8BQDwAEhQGAhKmMIQAAAABJRU5ErkJggg==',
  'base64',
);

/** Who acts as BUYER and SELLER: seller1 unless a scenario runs inside withSeller. */
const cast = { BUYER: config.users.buyer, SELLER: config.users.seller };

/**
 * Runs `body` with `user` as the seller: tokens(), the listing, signing
 * and every consent step act as that user.
 */
export async function withSeller(user, body) {
  const previous = cast.SELLER;
  cast.SELLER = user;
  try {
    return await body();
  } finally {
    cast.SELLER = previous;
  }
}

/** Password-grant tokens of the seeded users; `seller` is the cast seller. */
export async function tokens() {
  const users = { ...config.users, seller: cast.SELLER };
  const entries = await Promise.all(
    Object.entries(users).map(async ([role, u]) => [role, await passwordToken(u.username)]),
  );
  return Object.fromEntries(entries);
}

/** The shortest lead the terms allow (3 to 60 business days, D64). */
export const FUNDING_LEAD_DAYS = 3;

/**
 * A fresh COFFEE listing of seller1, with its own product and plot, so a run
 * never depends on stock left by an earlier one. Reuses the approved
 * COFFEE category when one exists, otherwise proposes and approves one.
 */
export async function coffeeListing(api, trace, t, { offeredQuantity = 5000 } = {}) {
  trace.step('coffee listing');
  const categories = (await api.get('/api/v1/categories', { token: t.seller })).body;
  const list = Array.isArray(categories) ? categories : (categories?.items ?? categories?.content ?? []);
  let category = list.find((c) => c.commodity === 'COFFEE' && c.status === 'APPROVED');
  if (!category) {
    const proposed = await api.post('/api/v1/categories', {
      token: t.seller,
      body: { name: `Ca phe e2e ${randomUUID().slice(0, 8)}` },
      expect: [200, 201],
    });
    await api.put(`/api/v1/admin/categories/${proposed.body.categoryId}/approve`, {
      token: t.operator,
      body: { commodity: 'COFFEE' },
      expect: [200, 204],
    });
    category = { categoryId: proposed.body.categoryId };
  }

  const image = await api.post('/api/v1/product-images', {
    token: t.seller,
    headers: { 'content-type': 'image/png' },
    body: PNG,
    expect: [202],
  });
  const product = await api.post('/api/v1/products', {
    token: t.seller,
    body: {
      name: 'Ca phe Robusta Dak Lak (e2e)',
      unit: 'kg',
      categoryId: category.categoryId,
      imageUrls: [image.body.imageUrl],
      cropYear: 2026,
      harvestSeason: 'Nien vu 2026/27',
      certifications: [],
    },
    expect: [200, 201],
  });
  const plot = await api.post('/api/v1/plots', {
    token: t.seller,
    body: {
      // One plot per household label and seller (PLOT_LABEL_EXISTS): each listing registers its own.
      householdLabel: `Ho e2e ${randomUUID().slice(0, 8)}`,
      latitude: 12.666789,
      longitude: 108.050123,
      areaHectares: 1.5,
      accuracyMeters: 8.5,
      declaredProvince: 'DAK_LAK',
    },
    expect: [200, 201],
  });
  // A new plot is PENDING until its geo check ends (UNVERIFIED at once with tests/e2e/compose.e2e.yml); the same
  // Idempotency-Key makes the retries one creation.
  const listingKey = randomUUID();
  const listing = await waitFor(
    trace,
    `plot ${plot.body.registryEntryId} usable for a listing`,
    () => createListing(api, t, listingKey, product.body.productId, plot.body.registryEntryId, offeredQuantity),
    (res) => res.status !== 400,
    { everyMs: 2000 },
  );
  trace.remember('listingId', listing.body.listingId);
  return (await api.get(`/api/v1/listings/${listing.body.listingId}`, { token: t.buyer })).body;
}

async function createListing(api, t, idempotencyKey, productId, registryEntryId, offeredQuantity) {
  const res = await api.post('/api/v1/listings', {
    token: t.seller,
    idempotencyKey,
    expect: [200, 201, 400],
    body: {
      productId,
      productName: 'Ca phe Robusta Dak Lak (e2e)',
      unitOfMeasure: 'KG',
      offeredQuantity,
      minOrderQuantity: 100,
      askingUnitPrice: '95000.00',
      registryEntryIds: [registryEntryId],
      regionText: 'Buon Ma Thuot, Dak Lak',
      declaredQualitySpec: {
        commodity: 'COFFEE',
        type: 'ROBUSTA',
        moisturePercent: 12.5,
        foreignMatterPercent: 0.5,
        blackBrokenBeansPercent: 5.0,
      },
      packagingDeclaration: 'Bao day 60 kg',
    },
  });
  // Only a plot still waiting for its geo check is worth another try; any other 400 is a real failure.
  if (res.status === 400 && !(res.body?.code === 'PLOT_NOT_ELIGIBLE' && /PENDING/.test(res.body?.message ?? ''))) {
    throw new Error(`POST /api/v1/listings answered 400: ${JSON.stringify(res.body)}`);
  }
  return res;
}

/**
 * The signed terms of the golden flow: Robusta, inspection only when
 * disputed (Level 1.5), one milestone per entry of `quantities`, each
 * due exactly FUNDING_LEAD_DAYS Vietnam business days from today: the
 * funding date (delivery minus the lead, D64) is then today, so the second
 * signature is allowed (D67) and funding is requested at activation (D63).
 */
export function coffeeTerms(quantities) {
  return {
    agreedPrice: '95000.00',
    buyerConfirmWindowDays: 3,
    buyerDepositRate: 0.05,
    buyerPenaltyRate: 0.08,
    currency: 'VND',
    deliveryTerms: {
      deliveryResponsibility: 'SELLER_DELIVERS',
      riskTransferPoint: 'BUYER_RECEIPT',
      titleTransferPoint: 'FULL_PAYMENT',
      transportCostBearer: 'SELLER',
      unloadingCostBearer: 'BUYER',
    },
    disputeFloorReleaseRate: 0.5,
    forceMajeureReportWindowDays: 7,
    fundingLeadBusinessDays: FUNDING_LEAD_DAYS,
    inspectionTerms: {
      inspectionCostResponsibility: 'LOSER_PAYS',
      reportDueBusinessDays: 5,
      requiredTier: 'LEVEL_1_5',
      requirement: 'NONE_UNLESS_DISPUTED',
    },
    legalProfile: {
      contractType: 'COFFEE_SALE',
      damagesPolicy: 'COMMERCIAL_CUMULATIVE_IF_PROVEN',
      governingLaw: 'VN_COMMERCIAL_LAW',
      maxContractualPenaltyRate: 0.08,
    },
    level2InspectorOrg: null,
    milestoneSchedule: quantities.map((q, i) => ({
      committedQuantity: q,
      expectedDeliveryDate: businessDaysAfter(todayIct(), FUNDING_LEAD_DAYS),
      graceDays: 2,
      milestoneIndex: i + 1,
    })),
    priceAdjustmentRule: {
      acceptanceMode: 'BOTH_ACCEPT',
      cutoff: 'BEFORE_FUNDING_REQUEST',
      maximumAcceptedAdjustmentsPerMilestone: 1,
    },
    priceBand: { maximumUnitPrice: '100000.00', minimumUnitPrice: '90000.00' },
    qualityTerms: {
      commodity: 'COFFEE',
      committedSpec: {
        commodity: 'COFFEE',
        type: 'ROBUSTA',
        moisturePercent: 12.5,
        foreignMatterPercent: 0.5,
        blackBrokenBeansPercent: 5,
      },
      deviationPolicy: {
        moisturePercent: { direction: 'MAXIMUM', tolerance: 0.5, penalty: 1, reject: 2, discountRate: 0.02 },
        foreignMatterPercent: { direction: 'MAXIMUM', tolerance: 0.5, penalty: 1, reject: 2, discountRate: 0.02 },
        blackBrokenBeansPercent: { direction: 'MAXIMUM', tolerance: 0.5, penalty: 1, reject: 2, discountRate: 0.02 },
        type: { rejectOnMismatch: true },
      },
    },
    sellerDepositRate: 0.03,
    sellerPenaltyRate: 0.06,
    shortfallPenaltyThreshold: 0.05,
    toleranceRate: 0.05,
  };
}

export const getContract = async (api, t, contractId) =>
  (await api.get(`/api/v1/contracts/${contractId}`, { token: t.buyer })).body;

/** The buyer offers: the contract is OFFERED with the listing kg reserved. */
export async function offer(api, trace, t, listing, quantities) {
  trace.step('offer');
  const created = await api.post('/api/v1/contracts', {
    token: t.buyer,
    body: { listingId: listing.listingId, listingVersionToken: listing.listingVersionToken, terms: coffeeTerms(quantities) },
    expect: [201],
  });
  trace.remember('contractId', created.body.contractId);
  return created.body;
}

/**
 * One party signs: a fresh login (step-up), consent on the signed content
 * hash, the emailed code read back from MailHog, then verify.
 */
export async function sign(api, trace, contract, role) {
  trace.step(`sign ${contract.contractId} as ${role}`);
  await withEmailedCode(api, trace, role, `/api/v1/contracts/${contract.contractId}/sign`, SIGNING_SUBJECT, {
    signerRole: role,
    consentStatementVersion: STATEMENT_VERSIONS.SIGN_CONTRACT,
    presentedContentHash: contract.signedContentHash,
  });
}

const partyUser = (role) => cast[role];

/**
 * The high consent tier (signature design §6, D42, D57): a fresh login, the
 * checkbox statement on `<base>/initiate`, the emailed code read back from
 * MailHog, then `<base>/verify` (D137: ending a contract verifies on `verifyPath`, with `verifyBody` beside the code).
 */
async function withEmailedCode(
  api, trace, role, base, subject, initiateBody, { verifyPath = `${base}/verify`, verifyBody = {} } = {},
) {
  const user = partyUser(role);
  const token = await freshLogin(user.username);
  const since = new Date(Date.now() - 1000);
  const initiated = await api.post(`${base}/initiate`, { token, body: initiateBody });
  const code = await otpCode(trace, user.email, subject, since);
  await api.post(verifyPath, {
    token,
    body: { ...verifyBody, otpId: initiated.body.otpId, otpCode: code },
    expect: [204],
  });
}

/** Waits for the contract to reach `status` (and optionally more); `timeoutMs` for a step slower than one hop. */
export const contractReaches = (api, trace, t, contractId, status, extra = () => true, { timeoutMs } = {}) =>
  waitFor(
    trace,
    `contract ${contractId} ${status}`,
    () => getContract(api, t, contractId),
    (c) => c.status === status && extra(c),
    { timeoutMs, everyMs: 2000 },
  );

export const getMilestone = async (api, t, contractId, milestoneId) =>
  (await api.get(`/api/v1/contracts/${contractId}/milestones/${milestoneId}`, { token: t.buyer })).body;

export const milestoneReaches = (api, trace, t, contractId, milestoneId, what, done) =>
  waitFor(trace, `milestone ${milestoneId} ${what}`, () => getMilestone(api, t, contractId, milestoneId), done);

/** Uploads a weighing photo as `party` and waits for file-service to mark it READY. */
export async function evidence(api, trace, t, contractId, milestoneId, party) {
  const uploaded = await api.post(`/api/v1/contracts/${contractId}/milestones/${milestoneId}/evidence`, {
    token: t[party],
    body: PNG,
    headers: { 'content-type': 'image/png' },
    expect: [202],
  });
  const fileId = uploaded.body.fileId;
  await milestoneReaches(api, trace, t, contractId, milestoneId, `evidence ${fileId} READY`, (m) =>
    (m.evidence ?? []).some((e) => e.fileId === fileId && e.status === 'READY'),
  );
  return fileId;
}

/** Seller declares, buyer records the receipt: the milestone is BUYER_RECEIVED. */
export async function deliver(api, trace, t, contractId, milestoneId, sellerKg, buyerKg) {
  trace.step(`deliver milestone ${milestoneId}`);
  const sellerFile = await evidence(api, trace, t, contractId, milestoneId, 'seller');
  await api.post(`/api/v1/contracts/${contractId}/milestones/${milestoneId}/weigh`, {
    token: t.seller,
    body: {
      sellerDeclaredWeight: sellerKg,
      sellerEvidenceFileId: sellerFile,
      consent: {
        statementVersion: STATEMENT_VERSIONS.DECLARE_SELLER_WEIGHT,
        presentedContentHash: sellerWeighHash(milestoneId, sellerKg, sellerFile),
      },
    },
    expect: [204],
  });
  const buyerFile = await evidence(api, trace, t, contractId, milestoneId, 'buyer');
  await api.post(`/api/v1/contracts/${contractId}/milestones/${milestoneId}/receive`, {
    token: t.buyer,
    body: {
      buyerReceivedWeight: buyerKg,
      buyerEvidenceFileId: buyerFile,
      consent: {
        statementVersion: STATEMENT_VERSIONS.RECORD_BUYER_RECEIPT,
        presentedContentHash: buyerReceiptHash(milestoneId, buyerKg, buyerFile),
      },
    },
    expect: [204],
  });
  return milestoneReaches(api, trace, t, contractId, milestoneId, 'BUYER_RECEIVED', (m) =>
    m.milestone?.status === 'BUYER_RECEIVED',
  );
}

/** The buyer flags an issue: the milestone is AWAITING_SELLER_RESPONSE. */
export async function flag(api, trace, t, contractId, milestoneId, issueType) {
  trace.step(`flag ${issueType} on milestone ${milestoneId}`);
  const m = await getMilestone(api, t, contractId, milestoneId);
  const seller = m.sellerDeclaration.sellerDeclaredWeight;
  const buyer = m.buyerReceipt.buyerReceivedWeight;
  await api.post(`/api/v1/contracts/${contractId}/milestones/${milestoneId}/flag`, {
    token: t.buyer,
    body: {
      issueType,
      consent: {
        statementVersion: STATEMENT_VERSIONS.FLAG_MILESTONE_ISSUE,
        presentedContentHash: flagHash(milestoneId, m.sellerDeclaration.declarationNumber, seller, buyer, issueType),
      },
    },
    expect: [204],
  });
  return milestoneReaches(api, trace, t, contractId, milestoneId, 'AWAITING_SELLER_RESPONSE', (d) =>
    d.milestone?.status === 'AWAITING_SELLER_RESPONSE',
  );
}

/** The buyer flags an issue and the seller contests it: the milestone is CONTESTED with a BreachCase. */
export async function flagAndContest(api, trace, t, contractId, milestoneId, issueType) {
  await flag(api, trace, t, contractId, milestoneId, issueType);
  trace.step(`seller contests the ${issueType} flag on milestone ${milestoneId}`);
  const m = await getMilestone(api, t, contractId, milestoneId);
  const seller = m.sellerDeclaration.sellerDeclaredWeight;
  const buyer = m.buyerReceipt.buyerReceivedWeight;
  await api.post(`/api/v1/contracts/${contractId}/milestones/${milestoneId}/respond`, {
    token: t.seller,
    body: {
      statementVersion: STATEMENT_VERSIONS.CONTEST_MILESTONE_FLAG,
      presentedContentHash: contestHash(milestoneId, seller, buyer, issueType),
    },
    expect: [204],
  });
  const contested = await milestoneReaches(api, trace, t, contractId, milestoneId, 'CONTESTED with a breach case', (d) =>
    d.milestone?.status === 'CONTESTED' && d.breachCaseId,
  );
  trace.remember('breachCaseId', contested.breachCaseId);
  return contested;
}

/**
 * The assigned Level 1.5 inspector uploads the report file and submits the
 * normalized result with a fresh login. inspection-service creates the
 * assignment when it consumes inspection.level1_5_requested and picks one
 * of the seeded inspectors at random, so each one tries the upload until
 * one is not refused (403 for the others).
 */
export async function inspect(api, trace, contractId, milestoneId, result) {
  trace.step(`Level 1.5 report on milestone ${milestoneId}`);
  // A stack whose Keycloak realm predates an inspector cannot log it in; the others still can.
  const logins = await Promise.allSettled(
    config.inspectors.map(async (username) => ({ username, token: await freshLogin(username) })),
  );
  const inspectors = logins.filter((l) => l.status === 'fulfilled').map((l) => l.value);
  logins
    .filter((l) => l.status === 'rejected')
    .forEach((l) => trace.step(`inspector login failed, skipped: ${l.reason.message}`));
  if (inspectors.length === 0) throw new Error('no seeded inspector can log in');
  const { username, token, file } = await waitFor(
    trace,
    `an inspection assignment for milestone ${milestoneId}`,
    async () => {
      for (const inspector of inspectors) {
        const res = await api.post(`/api/v1/inspections/${contractId}/milestones/${milestoneId}/report-files`, {
          token: inspector.token,
          body: PNG,
          headers: { 'content-type': 'image/png' },
          expect: [200, 201, 202, 403],
        });
        if (res.status !== 403) return { ...inspector, file: res.body };
      }
      return null;
    },
    (assigned) => assigned !== null,
    { everyMs: 2000 },
  );
  trace.remember('inspector', username);
  trace.remember('reportFileId', file.fileId);
  await waitFor(
    trace,
    `report ${file.fileId} accepted`,
    async () =>
      (
        await api.post(`/api/v1/inspections/${contractId}/milestones/${milestoneId}/reports`, {
          token,
          body: { reportFileId: file.fileId, normalizedResult: result },
          idempotencyKey: `e2e-report-${file.fileId}`,
          expect: [201, 409],
        })
      ).status,
    (status) => status === 201,
    { everyMs: 2000 },
  );
}

/** The Arbitrator takes the case and approves the computed resolution (D81). */
export async function arbitrate(api, trace, t, contractId, breachCaseId) {
  trace.step(`arbitrate breach case ${breachCaseId}`);
  const awaiting = await waitFor(
    trace,
    `breach case ${breachCaseId} with a computed resolution`,
    async () =>
      (await api.get(`/api/v1/contracts/${contractId}/breach-cases/${breachCaseId}`, { token: t.arbitrator })).body,
    (c) => c.computedResolution != null,
  );
  if (awaiting.status === 'REPORTED') {
    await api.post(`/api/v1/contracts/${contractId}/breach-cases/${breachCaseId}/review`, {
      token: t.arbitrator,
      expect: [204],
    });
  }
  await api.post(`/api/v1/contracts/${contractId}/breach-cases/${breachCaseId}/resolve`, {
    token: t.arbitrator,
    body: {
      finalBreachingRole: awaiting.computedResolution.finalBreachingRole ?? null,
      decisionSource: 'INSPECTOR_L1_5',
      evidenceRefs: [],
    },
    expect: [204],
  });
  return awaiting;
}

/** The buyer confirms a clean receipt, from what the milestone shows. */
export async function confirmClean(api, trace, t, contractId, milestoneId, idempotencyKey) {
  trace.step(`confirm milestone ${milestoneId}`);
  const m = await getMilestone(api, t, contractId, milestoneId);
  await api.post(`/api/v1/contracts/${contractId}/milestones/${milestoneId}/confirm`, {
    token: t.buyer,
    idempotencyKey,
    body: {
      statementVersion: STATEMENT_VERSIONS.CONFIRM_CLEAN_RECEIPT,
      presentedContentHash: cleanReceiptHash(
        milestoneId,
        m.sellerDeclaration.declarationNumber,
        m.sellerDeclaration.sellerDeclaredWeight,
        m.buyerReceipt.buyerReceivedWeight,
      ),
    },
    expect: [204],
  });
}

/*
 * Failure paths (#279). Each step calls the endpoint as the frontend does;
 * the scenario then waits for the state it leads to.
 */

/** Waits for escrow.deposit_lock_failed: the contract stays SIGNED and shows activationRecovery (D42). */
export const depositLockFailed = (api, trace, t, contractId, { timeoutMs } = {}) =>
  waitFor(
    trace,
    `contract ${contractId} SIGNED with a failed deposit lock`,
    () => getContract(api, t, contractId),
    (c) => c.status === 'SIGNED' && c.activationRecovery != null,
    { timeoutMs, everyMs: 2000 },
  );

/** A party asks to stop a SIGNED contract whose deposit lock failed (CANCEL_ACTIVATION, fresh login + code). */
export async function cancelActivation(api, trace, contract, role) {
  trace.step(`cancel activation of ${contract.contractId} as ${role}`);
  await withEmailedCode(
    api,
    trace,
    role,
    `/api/v1/contracts/${contract.contractId}/activation/cancel`,
    CANCEL_ACTIVATION_SUBJECT,
    {
      requesterRole: role,
      consentStatementVersion: STATEMENT_VERSIONS.CANCEL_ACTIVATION,
      presentedContentHash: contract.signedContentHash,
    },
  );
}

/** OPERATOR: lock the failed deposit legs again once the cause is fixed. */
export async function retryDepositLock(api, trace, t, contractId) {
  trace.step(`operator retries the deposit lock of ${contractId}`);
  await api.post(`/api/v1/contracts/${contractId}/activation/retry-deposit-lock`, { token: t.operator, expect: [204] });
}

/** OPERATOR: lock a FUNDING_FAILED milestone batch again (#239). */
export async function retryFunding(api, trace, t, contractId, milestoneId) {
  trace.step(`operator retries the funding of milestone ${milestoneId}`);
  await api.post(`/api/v1/contracts/${contractId}/milestones/${milestoneId}/funding/retry`, {
    token: t.operator,
    expect: [204],
  });
}

/** A party concedes a milestone dispute (CONCEDE_DISPUTE, fresh login + code, D57/D92). */
export async function concede(api, trace, contract, milestoneId, role) {
  trace.step(`${role} concedes the dispute on milestone ${milestoneId}`);
  await withEmailedCode(
    api,
    trace,
    role,
    `/api/v1/contracts/${contract.contractId}/milestones/${milestoneId}/dispute/concede`,
    CONCEDE_DISPUTE_SUBJECT,
    {
      consentStatementVersion: STATEMENT_VERSIONS.CONCEDE_DISPUTE,
      presentedContentHash: contract.signedContentHash,
    },
  );
}

/** The checkbox of an action on a signed contract: its statement and the fingerprint shown with it. */
const signedContractConsent = async (api, t, contractId, action) => ({
  consentStatementVersion: STATEMENT_VERSIONS[action],
  presentedContentHash: (await getContract(api, t, contractId)).signedContentHash,
});

/** The injured party terminates on a final fault decision (D105, D137: fresh login + code). */
export async function terminateForBreach(api, trace, t, contractId, right) {
  trace.step(`${right.holderRole} terminates ${contractId} for breach`);
  const base = `/api/v1/contracts/${contractId}/termination/execute`;
  const basis = { attributionDecisionId: right.attributionDecisionId, breachCaseId: right.breachCaseId };
  await withEmailedCode(
    api, trace, right.holderRole, base, TERMINATE_FOR_BREACH_SUBJECT,
    { ...(await signedContractConsent(api, t, contractId, 'TERMINATE_FOR_BREACH')), ...basis },
    { verifyPath: base, verifyBody: { terminationType: 'TERMINATION_FOR_BREACH', ...basis } },
  );
}

/** One party proposes ending the contract by agreement; the other confirms it with an emailed code (D105, D137). */
export async function terminateByAgreement(api, trace, t, contractId) {
  trace.step(`mutual termination of ${contractId}`);
  const base = `/api/v1/contracts/${contractId}/termination/mutual`;
  await api.post(`${base}/propose`, {
    token: t.seller,
    body: await signedContractConsent(api, t, contractId, 'PROPOSE_MUTUAL_TERMINATION'),
    expect: [204],
  });
  await withEmailedCode(
    api, trace, 'BUYER', `${base}/confirm`, CONFIRM_MUTUAL_TERMINATION_SUBJECT,
    await signedContractConsent(api, t, contractId, 'CONFIRM_MUTUAL_TERMINATION'),
    { verifyPath: `${base}/confirm` },
  );
}

/** The buyer proposes a replacement contract with new terms (D128); returns the OFFERED draft. */
export async function proposeReplacement(api, trace, t, contractId, listing, quantities) {
  trace.step(`propose a replacement of ${contractId}`);
  const draft = await api.post(`/api/v1/contracts/${contractId}/replacement/propose`, {
    token: t.buyer,
    body: { listingId: listing.listingId, terms: coffeeTerms(quantities) },
    expect: [201],
  });
  trace.remember('replacementContractId', draft.body.contractId);
  return draft.body;
}

/** The seller confirms the replacement proposal: signing of the draft opens. */
export async function confirmReplacement(api, trace, t, contractId) {
  trace.step(`confirm the replacement of ${contractId}`);
  await api.post(`/api/v1/contracts/${contractId}/replacement/confirm`, { token: t.seller, expect: [204] });
}
