#!/usr/bin/env node
// Demo data through the public API, so every service sees the same story (plot geo check, listing/plot links,
// signatures, escrow locks, ledger). Run on a fresh stack after the SQL seed and the demo forest baseline:
//   node demo/seed/seed-demo-data.mjs   (demo/reset.sh runs it)
// Creates: 3 products, 4 plots (one under forest review with its extract and field photos), 3 listings (2 sellers)
// and 7 contracts with buyer1: SETTLED, ACTIVE (batch 1 settled, batch 2 in progress), NEGOTIATING, OFFERED,
// WITHDRAWN, a quantity dispute with the Level 1.5 report filed, and a force majeure claim. Both wait for the ARBITRATOR.
// Uploads use demo/files (python3 demo/files/make-demo-files.py).
import { createHash, randomUUID } from 'node:crypto';
import { execFileSync } from 'node:child_process';
import { readdirSync, readFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { basename, dirname, join, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';

const HERE = dirname(fileURLToPath(import.meta.url));
const ROOT = resolve(HERE, '../..');
const DEMO = resolve(ROOT, 'demo/files');
const API = process.env.API_URL ?? 'http://localhost:8080';
const MAILHOG = process.env.MAILHOG_URL ?? 'http://localhost:8025';
const KEYCLOAK = (process.env.KEYCLOAK_URL ?? 'http://localhost:8180') + '/realms/agricontract/protocol/openid-connect';
// Product pictures (demo/files/0-anh-san-pham, Wikimedia Commons): put in the object storage, in the bucket that
// infra/seaweedfs/s3.json opens for anonymous reads, so the browser can show them.
const IMAGES = process.env.IMAGE_BASE_URL ?? 'http://localhost:8333/agricontract-public/products';
const CLIENT = 'agricontract-frontend';
const PASSWORD = 'pass123';
const COFFEE_CATEGORY = '5b0c1a4e-7d2f-4c61-9a3b-0e8f2d6c1a02';
const HOLIDAYS = new Set((process.env.VIETNAM_HOLIDAYS ??
  '2026-01-01,2026-02-16,2026-02-17,2026-02-18,2026-02-19,2026-02-20,2026-04-27,2026-04-30,2026-05-01,' +
  '2026-09-01,2026-09-02,2027-01-01,2027-02-05,2027-02-08,2027-02-09,2027-02-10,2027-02-11').split(','));

const log = (...args) => console.log('  ', ...args);
const sleep = (ms) => new Promise((r) => setTimeout(r, ms));

async function poll(read, accept, label, attempts = 60) {
  let last;
  for (let i = 0; i < attempts; i++) {
    last = await read();
    if (accept(last)) return last;
    await sleep(2000);
  }
  throw new Error(`timed out waiting for ${label}: ${JSON.stringify(last?.data ?? last).slice(0, 300)}`);
}

// ------------------------------------------------------------------ auth

async function tokenRequest(fields) {
  const res = await fetch(KEYCLOAK + '/token', {
    method: 'POST',
    headers: { 'content-type': 'application/x-www-form-urlencoded' },
    body: new URLSearchParams({ client_id: CLIENT, ...fields }),
  });
  const body = await res.json();
  if (!res.ok) throw new Error(`token ${res.status} ${JSON.stringify(body)}`);
  return body.access_token;
}

const passwordToken = (username) => tokenRequest({ grant_type: 'password', username, password: PASSWORD });

// Signing needs auth_time (step-up, signature design §4): password-grant tokens have none, so log in through the
// authorization-code flow like the browser does (same steps as tests/api/e2e/helpers.js browserLogin).
async function browserToken(username) {
  const redirectUri = 'http://localhost:5173/seed-callback';
  const verifier = randomUUID() + randomUUID();
  const state = randomUUID();
  const cookies = new Map();
  const remember = (res) => {
    for (const header of res.headers.getSetCookie()) {
      const pair = header.split(';', 1)[0];
      cookies.set(pair.split('=', 1)[0], pair);
    }
  };
  const cookie = () => [...cookies.values()].join('; ');
  const page = await fetch(KEYCLOAK + '/auth?' + new URLSearchParams({
    client_id: CLIENT, response_type: 'code', scope: 'openid', redirect_uri: redirectUri, state,
    code_challenge: createHash('sha256').update(verifier).digest('base64url'), code_challenge_method: 'S256',
    prompt: 'login',
  }), { redirect: 'manual' });
  remember(page);
  const html = await page.text();
  const quoted = html.match(/"loginAction"\s*:\s*("(?:[^"\\]|\\.)*")/)?.[1];
  const action = quoted ? JSON.parse(quoted)
    : html.match(/<form[^>]*action="([^"]+login-actions\/authenticate[^"]*)"/)?.[1]?.replaceAll('&amp;', '&');
  if (!action) throw new Error('Keycloak login form not found');
  const submitted = await fetch(new URL(action, KEYCLOAK).href, {
    method: 'POST', redirect: 'manual',
    headers: { cookie: cookie(), 'content-type': 'application/x-www-form-urlencoded' },
    body: new URLSearchParams({ username, password: PASSWORD, credentialId: '' }),
  });
  const code = submitted.headers.get('location') && new URL(submitted.headers.get('location')).searchParams.get('code');
  if (!code) throw new Error(`Keycloak login of ${username} returned ${submitted.status}`);
  return tokenRequest({ grant_type: 'authorization_code', code, redirect_uri: redirectUri, code_verifier: verifier });
}

// ------------------------------------------------------------------ api

const tokenOwner = new Map();
const tokenFetchedAt = new Map();
const TOKEN_REFRESH_MS = 210_000;

async function refreshToken(user) {
  const fresh = await passwordToken(user);
  tokens[user] = fresh;
  tokenOwner.set(fresh, user);
  tokenFetchedAt.set(user, Date.now());
  return fresh;
}

async function api(token, method, path, { body, raw, contentType, key, expect = [200, 201, 202, 204] } = {}) {
  const user = tokenOwner.get(token);
  let activeToken = token;
  if (user) {
    if (Date.now() - (tokenFetchedAt.get(user) ?? 0) > TOKEN_REFRESH_MS) {
      activeToken = await refreshToken(user);
    } else {
      activeToken = tokens[user];
    }
  }
  const send = async (bearer) => {
    const headers = { Authorization: 'Bearer ' + bearer };
    if (method !== 'GET') headers['Idempotency-Key'] = key ?? randomUUID();
    let payload;
    if (raw) {
      payload = raw;
      headers['Content-Type'] = contentType;
      headers['Content-Length'] = String(raw.length);
    } else if (body !== undefined) {
      payload = JSON.stringify(body);
      headers['Content-Type'] = 'application/json';
    }
    const res = await fetch(API + path, { method, headers, body: payload });
    const text = await res.text();
    const data = text ? (() => { try { return JSON.parse(text); } catch { return text; } })() : null;
    return { res, data };
  };
  let { res, data } = await send(activeToken);
  if (res.status === 401 && user) {
    activeToken = await refreshToken(user);
    ({ res, data } = await send(activeToken));
  }
  if (expect && !expect.includes(res.status)) {
    throw new Error(`${method} ${path} → ${res.status} ${typeof data === 'string' ? data : JSON.stringify(data)}`);
  }
  return { status: res.status, data };
}

// ------------------------------------------------------------------ dates and terms

function businessDaysFromToday(n) {
  const today = new Intl.DateTimeFormat('en-CA', { timeZone: 'Asia/Ho_Chi_Minh' }).format();
  const date = new Date(today + 'T00:00:00Z');
  while (n > 0) {
    date.setUTCDate(date.getUTCDate() + 1);
    const iso = date.toISOString().slice(0, 10);
    if (![0, 6].includes(date.getUTCDay()) && !HOLIDAYS.has(iso)) n--;
  }
  return date.toISOString().slice(0, 10);
}

// Same shape as tests/api/e2e/coffee-terms.js (golden-flow-api.yaml ContractTermsInput).
function coffeeTerms({ price, band, batches, moisture = 12.5 }) {
  const maximum = { direction: 'MAXIMUM', tolerance: 0.5, penalty: 1, reject: 2, discountRate: 0.02 };
  return {
    currency: 'VND',
    agreedPrice: price,
    milestoneSchedule: batches.map(([quantity, date], i) => ({
      milestoneIndex: i + 1, committedQuantity: quantity, expectedDeliveryDate: date, graceDays: 2,
    })),
    qualityTerms: {
      commodity: 'COFFEE',
      committedSpec: {
        commodity: 'COFFEE', type: 'ROBUSTA', moisturePercent: moisture, foreignMatterPercent: 0.5,
        blackBrokenBeansPercent: 5,
      },
      deviationPolicy: {
        type: { rejectOnMismatch: true },
        moisturePercent: maximum, foreignMatterPercent: maximum, blackBrokenBeansPercent: maximum,
      },
    },
    deliveryTerms: {
      deliveryResponsibility: 'SELLER_DELIVERS', riskTransferPoint: 'BUYER_RECEIPT',
      titleTransferPoint: 'FULL_PAYMENT', transportCostBearer: 'SELLER', unloadingCostBearer: 'BUYER',
    },
    inspectionTerms: {
      requirement: 'NONE_UNLESS_DISPUTED', requiredTier: 'LEVEL_1_5', inspectionCostResponsibility: 'LOSER_PAYS',
      reportDueBusinessDays: 5,
    },
    priceBand: { minimumUnitPrice: band[0], maximumUnitPrice: band[1] },
    priceAdjustmentRule: {
      acceptanceMode: 'BOTH_ACCEPT', cutoff: 'BEFORE_FUNDING_REQUEST', maximumAcceptedAdjustmentsPerMilestone: 1,
    },
    legalProfile: {
      contractType: 'COFFEE_SALE', governingLaw: 'VN_COMMERCIAL_LAW', maxContractualPenaltyRate: 0.08,
      damagesPolicy: 'COMMERCIAL_CUMULATIVE_IF_PROVEN',
    },
    toleranceRate: 0.05, shortfallPenaltyThreshold: 0.05, buyerPenaltyRate: 0.08, sellerPenaltyRate: 0.06,
    forceMajeureReportWindowDays: 7, buyerConfirmWindowDays: 3, fundingLeadBusinessDays: 3,
    buyerDepositRate: 0.05, sellerDepositRate: 0.03, disputeFloorReleaseRate: 0.5,
  };
}

const consentHash = (action, fields) =>
  createHash('sha256').update([action, ...fields].join('|')).digest('hex');

// ------------------------------------------------------------------ catalog

const tokens = {};

async function product(seller, body) {
  const { data } = await api(tokens[seller], 'POST', '/api/v1/products', {
    body: { unit: 'kg', categoryId: COFFEE_CATEGORY, ...body },
  });
  log(`product  ${data.productId}  ${body.name}`);
  return data.productId;
}

async function plot(seller, body) {
  const { data } = await api(tokens[seller], 'POST', '/api/v1/plots', {
    body: { accuracyMeters: 6, declaredProvince: 'DAK_LAK', ...body },
  });
  const id = data.registryEntryId;
  const checked = await poll(() => api(tokens[seller], 'GET', '/api/v1/plots?size=100'),
    ({ data: page }) => page.content?.some((p) => p.registryEntryId === id &&
      p.geoVerificationStatus !== 'PENDING'), 'geo check of ' + body.householdLabel, 60);
  const entry = checked.data.content.find((p) => p.registryEntryId === id);
  log(`plot     ${id}  ${body.householdLabel} (${entry.geoVerificationStatus} ${entry.geoRiskLevel ?? ''})`);
  return id;
}

async function listing(seller, body) {
  const { data } = await api(tokens[seller], 'POST', '/api/v1/listings', {
    body: {
      unitOfMeasure: 'KG', declaredQualitySpec: {
        commodity: 'COFFEE', type: 'ROBUSTA', moisturePercent: 12.5, foreignMatterPercent: 0.5,
        blackBrokenBeansPercent: 5,
      }, packagingDeclaration: 'Bao đay 60 kg, may miệng, có thẻ lô', ...body,
    },
  });
  log(`listing  ${data.listingId}  ${body.productName} – ${body.offeredQuantity} kg @ ${body.askingUnitPrice}`);
  return data.listingId;
}

// ------------------------------------------------------------------ contracts

async function offer(listingId, terms) {
  const { data: l } = await api(tokens.buyer1, 'GET', '/api/v1/listings/' + listingId);
  const { data } = await api(tokens.buyer1, 'POST', '/api/v1/contracts', {
    body: { listingId, listingVersionToken: l.listingVersionToken, terms },
  });
  return data;
}

/* MailHog keeps the raw message: a Vietnamese subject (D146) is RFC 2047 encoded, the body quoted-printable. */
const qpBytes = (text) => Buffer.from(text.replace(/=\r?\n/g, '')
  .replace(/=([0-9A-F]{2})/gi, (_, h) => String.fromCharCode(parseInt(h, 16))), 'latin1');
const mailText = (m) => qpBytes(m.Content.Body).toString('utf8');
const mailSubject = (m) => (m.Content.Headers.Subject?.[0] ?? '').replace(/\?=\s+=\?/g, '?==?')
  .replace(/=\?[^?]+\?([QB])\?([^?]*)\?=/gi, (_, kind, text) => (kind.toUpperCase() === 'B'
    ? Buffer.from(text, 'base64') : qpBytes(text.replace(/_/g, ' '))).toString('utf8'));

async function signAs(username, role, contractId, hash) {
  const token = await browserToken(username);
  const since = Date.now();
  const { data } = await api(token, 'POST', `/api/v1/contracts/${contractId}/sign/initiate`, {
    body: { signerRole: role, consentStatementVersion: '1.0', presentedContentHash: hash },
  });
  const email = username + '@test.com';
  const found = await poll(async () => {
    const res = await fetch(MAILHOG + '/api/v2/search?' + new URLSearchParams({ kind: 'to', query: email, limit: '50' }));
    return res.json();
  }, (mail) => mail.items?.some((m) => mailSubject(m) === '[AgriContract] Mã OTP ký hợp đồng' &&
    mailText(m).includes(contractId) && Date.parse(m.Created) >= since - 5000),
  'signing OTP for ' + email, 30);
  const message = found.items.find((m) => mailText(m).includes(contractId) &&
    Date.parse(m.Created) >= since - 5000);
  const otpCode = mailText(message).match(/^\s*([0-9]{6})\s*$/m)[1];
  await api(token, 'POST', `/api/v1/contracts/${contractId}/sign/verify`, { body: { otpId: data.otpId, otpCode } });
}

async function activeContract(seller, listingId, terms) {
  const created = await offer(listingId, terms);
  const id = created.contractId;
  await signAs('buyer1', 'BUYER', id, created.signedContentHash);
  await signAs(seller, 'SELLER', id, created.signedContentHash);
  await poll(() => api(tokens.buyer1, 'GET', '/api/v1/contracts/' + id),
    ({ data }) => data.status === 'ACTIVE', 'activation of ' + id, 60);
  return id;
}

async function fundedMilestone(contractId, index) {
  const { data } = await poll(() => api(tokens.buyer1, 'GET', '/api/v1/contracts/' + contractId),
    ({ data: c }) => c.milestones?.some((m) => m.milestoneIndex === index && m.status === 'IN_PROGRESS' &&
      m.fundingStatus === 'LOCKED'), `funding of batch ${index}`, 90);
  return data.milestones.find((m) => m.milestoneIndex === index).milestoneId;
}

async function upload(token, contractId, milestoneId, file) {
  const bytes = readFileSync(resolve(DEMO, file));
  const type = file.endsWith('.pdf') ? 'application/pdf' : 'image/jpeg';
  const { data } = await api(token, 'POST', `/api/v1/contracts/${contractId}/milestones/${milestoneId}/evidence`,
    { raw: bytes, contentType: type });
  const path = `/api/v1/contracts/${contractId}/milestones/${milestoneId}`;
  await poll(() => api(token, 'GET', path), ({ data: d }) =>
    d.evidence?.some((e) => e.fileId === data.fileId && e.status === 'READY'), 'virus scan of ' + file, 90);
  return data.fileId;
}

async function deliverClean(seller, contractId, milestoneId, kg, sellerSlip, buyerSlip) {
  const path = `/api/v1/contracts/${contractId}/milestones/${milestoneId}`;
  const weight = kg.toFixed(3);
  const sellerFile = await upload(tokens[seller], contractId, milestoneId, sellerSlip);
  await api(tokens[seller], 'POST', path + '/weigh', {
    body: {
      sellerDeclaredWeight: kg, sellerEvidenceFileId: sellerFile,
      consent: { statementVersion: '1.0', presentedContentHash: consentHash('DECLARE_SELLER_WEIGHT', [milestoneId, weight, sellerFile, '']) },
    },
  });
  const buyerFile = await upload(tokens.buyer1, contractId, milestoneId, buyerSlip);
  await api(tokens.buyer1, 'POST', path + '/receive', {
    body: {
      buyerReceivedWeight: kg, buyerEvidenceFileId: buyerFile,
      consent: { statementVersion: '1.0', presentedContentHash: consentHash('RECORD_BUYER_RECEIPT', [milestoneId, weight, buyerFile, '']) },
    },
  });
  const { data: detail } = await poll(() => api(tokens.buyer1, 'GET', path),
    ({ data }) => data.milestone?.status === 'BUYER_RECEIVED', 'buyer receipt');
  const fields = [milestoneId, detail.sellerDeclaration.declarationNumber,
    Number(detail.sellerDeclaration.sellerDeclaredWeight).toFixed(3),
    Number(detail.buyerReceipt.buyerReceivedWeight).toFixed(3)];
  await api(tokens.buyer1, 'POST', path + '/confirm', {
    body: { statementVersion: '1.0', presentedContentHash: consentHash('CONFIRM_CLEAN_RECEIPT', fields) },
  });
  await poll(() => api(tokens.buyer1, 'GET', path), ({ data }) => data.milestone?.status === 'SETTLED', 'settlement');
}

async function plotFile(seller, plotId, kind, file, type) {
  const bytes = readFileSync(file);
  const { data } = await api(tokens[seller], 'POST', `/api/v1/plots/${plotId}/${kind}`, { raw: bytes, contentType: type });
  log(`${kind.padEnd(18)} ${data.fileId ?? JSON.stringify(data)}  ${basename(file)}`);
}

// A field photo is refused unless its EXIF puts it inside the plot within the last 7 days, so stamp it now.
function fieldPhoto(source, lat, lon) {
  const target = join(tmpdir(), `agricontract-field-${randomUUID()}.jpg`);
  execFileSync('python3', [resolve(HERE, 'stamp-exif.py'), resolve(DEMO, source), target, String(lat), String(lon)]);
  return target;
}

async function disputedToInspection(seller, contractId, milestoneId) {
  const path = `/api/v1/contracts/${contractId}/milestones/${milestoneId}`;
  const sellerFile = await upload(tokens[seller], contractId, milestoneId, '4-tranh-chap/seller-phieu-can-1000kg.jpg');
  // the seller cannot upload while the flag waits for its answer, so the warehouse log goes in with the weighing
  await upload(tokens[seller], contractId, milestoneId, '4-tranh-chap/seller-bang-chung-bo-sung.pdf');
  await api(tokens[seller], 'POST', path + '/weigh', {
    body: {
      sellerDeclaredWeight: 1000, sellerEvidenceFileId: sellerFile,
      consent: { statementVersion: '1.0', presentedContentHash: consentHash('DECLARE_SELLER_WEIGHT', [milestoneId, '1000.000', sellerFile, '']) },
    },
  });
  const buyerFile = await upload(tokens.buyer1, contractId, milestoneId, '4-tranh-chap/buyer-phieu-can-920kg.jpg');
  await upload(tokens.buyer1, contractId, milestoneId, '4-tranh-chap/buyer-anh-bao-rach.jpg');
  await api(tokens.buyer1, 'POST', path + '/receive', {
    body: {
      buyerReceivedWeight: 920, buyerEvidenceFileId: buyerFile,
      consent: { statementVersion: '1.0', presentedContentHash: consentHash('RECORD_BUYER_RECEIPT', [milestoneId, '920.000', buyerFile, '']) },
    },
  });
  const { data: received } = await poll(() => api(tokens.buyer1, 'GET', path),
    ({ data }) => data.milestone?.status === 'BUYER_RECEIVED', 'buyer receipt');
  const fields = [milestoneId, received.sellerDeclaration.declarationNumber,
    Number(received.sellerDeclaration.sellerDeclaredWeight).toFixed(3),
    Number(received.buyerReceipt.buyerReceivedWeight).toFixed(3)];
  await api(tokens.buyer1, 'POST', path + '/flag', {
    body: { issueType: 'QUANTITY', consent: { statementVersion: '1.1', presentedContentHash: consentHash('FLAG_MILESTONE_ISSUE', [...fields, 'QUANTITY']) } },
  });
  await poll(() => api(tokens[seller], 'GET', path),
    ({ data }) => data.milestone?.status === 'AWAITING_SELLER_RESPONSE', 'buyer flag');
  await api(tokens[seller], 'POST', path + '/respond', {
    body: { statementVersion: '1.0', presentedContentHash: consentHash('CONTEST_MILESTONE_FLAG', [milestoneId, fields[2], fields[3], 'QUANTITY']) },
  });
  const { data: contested } = await poll(() => api(tokens.buyer1, 'GET', path),
    ({ data }) => data.milestone?.status === 'CONTESTED' && data.breachCaseId, 'contested milestone');

  // INSPECTOR (fresh login, like signing): upload the signed report, then the normalised result.
  // With inspector1 and inspector2 in the realm, auto-assignment may pick either one.
  const inspectorTokens = await Promise.all(['inspector1', 'inspector2'].map(async (u) => [u, await browserToken(u)]));
  const base = `/api/v1/inspections/${contractId}/milestones/${milestoneId}`;
  const report = readFileSync(resolve(DEMO, '4-tranh-chap/inspector-bien-ban-giam-dinh.pdf'));
  const keys = Object.fromEntries(inspectorTokens.map(([u]) => [u, randomUUID()]));
  let assigned = null;
  const uploaded = await poll(async () => {
    let last;
    for (const [u, tok] of inspectorTokens) {
      last = await api(tok, 'POST', base + '/report-files', {
        raw: report, contentType: 'application/pdf', key: keys[u], expect: [202, 403],
      });
      if (last.status === 202) {
        assigned = [u, tok];
        return last;
      }
    }
    return last;
  }, ({ status }) => status === 202, 'Level 1.5 assignment of inspector1/inspector2', 60);
  const [, inspector] = assigned;
  const reportKey = randomUUID();
  await poll(() => api(inspector, 'POST', base + '/reports', {
    key: reportKey, expect: [201, 409], body: {
      reportFileId: uploaded.data.fileId,
      normalizedResult: {
        resultSchemaVersion: '1.0', measuredQuantityKg: 920, acceptedQuantityKg: 920, measurementStatus: 'COMPLETE',
        actualQualityMetrics: { commodity: 'COFFEE', type: 'ROBUSTA', moisturePercent: 12.5, foreignMatterPercent: 0.5, blackBrokenBeansPercent: 3 },
        determinedAt: new Date().toISOString(),
      },
    },
  }), ({ status }) => status === 201, 'inspection report (virus scan)', 60);
  const arbitrator = await passwordToken('arbitrator1');
  await poll(() => api(arbitrator, 'GET', `/api/v1/contracts/${contractId}/breach-cases/${contested.breachCaseId}`),
    ({ data }) => data.computedResolution != null, 'computed resolution for the ARBITRATOR', 60);
  return contested.breachCaseId;
}

async function forceMajeureClaim(contractId, milestoneId) {
  const files = [];
  for (const file of ['5-vi-pham-bat-kha-khang/bat-kha-khang-xac-nhan-ubnd.pdf', '5-vi-pham-bat-kha-khang/bat-kha-khang-anh-ngap-kho.jpg']) {
    files.push(await upload(tokens.seller1, contractId, milestoneId, file));
  }
  const eventKnownOn = new Intl.DateTimeFormat('en-CA', { timeZone: 'Asia/Ho_Chi_Minh' }).format();
  const sorted = [...files].map((f) => f.toLowerCase()).sort().join(',');
  await api(tokens.seller1, 'POST', `/api/v1/contracts/${contractId}/milestones/${milestoneId}/force-majeure`, {
    body: {
      eventKnownOn, remainingQuantityKg: 1000, lateReason: null, evidenceFileIds: files,
      consent: {
        statementVersion: '1.0',
        presentedContentHash: consentHash('CLAIM_FORCE_MAJEURE', [milestoneId.toLowerCase(), eventKnownOn, '1000.000', '', sorted]),
      },
    },
  });
  // the claim answers with no body: read its id back from the ARBITRATOR queue
  const arbitrator = await passwordToken('arbitrator1');
  const queue = await poll(() => api(arbitrator, 'GET', '/api/v1/arbitration/force-majeure'),
    ({ data }) => data.content?.some((c) => c.milestoneId === milestoneId), 'force majeure queue');
  return queue.data.content.find((c) => c.milestoneId === milestoneId).forceMajeureClaimId;
}

async function disputeScenario(listing18, soon) {
  console.log('==> Contract 6: dispute on quantity → Level 1.5 report filed, waiting for the ARBITRATOR');
  const disputed = await activeContract('seller2', listing18, coffeeTerms({
    price: '98500.00', band: ['95000.00', '102000.00'], batches: [[1000, soon]],
  }));
  const breachCase = await disputedToInspection('seller2', disputed, await fundedMilestone(disputed, 1));
  log('CONTESTED', disputed, 'breach case', breachCase);
}

async function forceMajeureScenario(listing16, later) {
  console.log('==> Contract 7: force majeure claim (flood), waiting for the ARBITRATOR');
  const flooded = await activeContract('seller1', listing16, coffeeTerms({
    price: '95000.00', band: ['92000.00', '99000.00'], batches: [[3000, later]],
  }));
  const { data: floodedDetail } = await api(tokens.buyer1, 'GET', '/api/v1/contracts/' + flooded);
  const claim = await forceMajeureClaim(flooded, floodedDetail.milestones.find((m) => m.milestoneIndex === 1).milestoneId);
  log('FORCE MAJEURE', flooded, 'claim', claim);
}

// The filer of the object storage container writes straight into the bucket (it is not published on the host).
function uploadProductImages() {
  const dir = resolve(DEMO, '0-anh-san-pham');
  for (const name of readdirSync(dir).filter((f) => f.endsWith('.jpg'))) {
    execFileSync('docker', ['cp', '-q', join(dir, name), `object-storage:/tmp/${name}`]);
    const status = execFileSync('docker', ['exec', 'object-storage', 'curl', '-s', '-o', '/dev/null', '-w', '%{http_code}',
      '-F', `file=@/tmp/${name};type=image/jpeg`, `http://localhost:8888/buckets/agricontract-public/products/${name}`]).toString();
    if (!['200', '201'].includes(status)) throw new Error(`product image ${name}: filer answered ${status}`);
  }
  log('product images →', IMAGES);
}

// ------------------------------------------------------------------ main

async function main() {
  for (const user of ['buyer1', 'seller1', 'seller2']) await refreshToken(user);

  if (process.env.SEED_ONLY === 'review-only') {
    const reviewCoordinates = [
      [12.744, 108.127], [12.751, 108.134], [12.758, 108.141], [12.764, 108.119],
      [12.731, 108.137], [12.747, 108.106], [12.736, 108.129], [12.755, 108.112],
    ];
    for (let i = 0; i < reviewCoordinates.length; i++) {
      const [latitude, longitude] = reviewCoordinates[i];
      const reviewPlot = await plot('seller1', {
        householdLabel: 'Hộ hồ sơ review bổ sung ' + String(i + 4).padStart(2, '0') + ' – giáp rừng',
        latitude, longitude, areaHectares: 0.5 + i * 0.03,
      });
      await plotFile('seller1', reviewPlot, 'cadastral-extract',
        resolve(DEMO, '2-lo-dat/trich-luc-ban-do-dia-chinh.pdf'), 'application/pdf');
    }
    console.log('Finished review queue.');
    return;
  }

  // SEED_ONLY=dispute,force-majeure re-runs only those scenarios on a stack that already has the catalog.
  if (process.env.SEED_ONLY) {
    const only = process.env.SEED_ONLY.split(',');
    const find = async (seller, name) => (await api(tokens[seller], 'GET', '/api/v1/listings/seller?size=100'))
      .data.content.find((l) => l.productName === name).listingId;
    if (only.includes('dispute')) {
      await disputeScenario(await find('seller2', "Cà phê nhân Robusta sàng 18 – Cư M'gar"), businessDaysFromToday(3));
    }
    if (only.includes('force-majeure')) {
      await forceMajeureScenario(await find('seller1', 'Cà phê nhân Robusta sàng 16 – Ea Tu'), businessDaysFromToday(15));
    }
    console.log('\nDone:', process.env.SEED_ONLY);
    return;
  }

  const existing = await api(tokens.seller1, 'GET', '/api/v1/plots?size=1');
  if (existing.data.content?.length) {
    console.log('seller1 already has plots: the demo data is in place. Wipe the stack to seed again.');
    return;
  }

  console.log('==> Products');
  uploadProductImages();
  const robusta16 = await product('seller1', {
    name: 'Cà phê nhân Robusta sàng 16 – Ea Tu',
    imageUrls: [IMAGES + '/robusta-sang-16.jpg', IMAGES + '/ca-phe-robusta-phoi.jpg', IMAGES + '/ca-phe-robusta-tren-cay.jpg'],
    cropYear: 2026, harvestSeason: '2026/27', certifications: ['4C'],
  });
  const robustaXo = await product('seller1', {
    name: 'Cà phê nhân Robusta xô – Ea Tu', imageUrls: [IMAGES + '/robusta-xo.jpg', IMAGES + '/robusta-hat-sau-phoi.jpg', IMAGES + '/vuon-robusta-xen-canh.jpg'],
    cropYear: 2026, harvestSeason: '2026/27', certifications: [],
  });
  const robusta18 = await product('seller2', {
    name: "Cà phê nhân Robusta sàng 18 – Cư M'gar", imageUrls: [IMAGES + '/robusta-sang-18.jpg', IMAGES + '/robusta-chum-qua.jpg', IMAGES + '/robusta-cay-trong-vuon.jpg'],
    cropYear: 2026, harvestSeason: '2026/27', certifications: ['VietGAP'],
  });

  console.log('==> Plots (geo check against the demo forest baseline)');
  const plotA = await plot('seller1', {
    householdLabel: 'Hộ Y Bhin Niê – lô A', latitude: 12.6642, longitude: 108.0543, areaHectares: 2.4,
  });
  const plotB = await plot('seller1', {
    householdLabel: 'Hộ Nguyễn Thị Lan – thôn 4', latitude: 12.6815, longitude: 108.0628, areaHectares: 1.6,
  });
  const plotC = await plot('seller2', {
    householdLabel: 'Hộ Nguyễn Văn Thành – buôn Ea Mdroh', latitude: 12.8262, longitude: 108.0791, areaHectares: 3.1,
  });

  console.log('==> Listings');
  const listing16 = await listing('seller1', {
    productId: robusta16, productName: 'Cà phê nhân Robusta sàng 16 – Ea Tu', offeredQuantity: 30000,
    minOrderQuantity: 1000, askingUnitPrice: '96000.00', registryEntryIds: [plotA],
    regionText: 'Xã Ea Tu, TP. Buôn Ma Thuột, Đắk Lắk',
  });
  const listingXo = await listing('seller1', {
    productId: robustaXo, productName: 'Cà phê nhân Robusta xô – Ea Tu', offeredQuantity: 20000,
    minOrderQuantity: 1000, askingUnitPrice: '92000.00', registryEntryIds: [plotB],
    regionText: 'Xã Ea Tu, TP. Buôn Ma Thuột, Đắk Lắk',
  });
  const listing18 = await listing('seller2', {
    productId: robusta18, productName: "Cà phê nhân Robusta sàng 18 – Cư M'gar", offeredQuantity: 15000,
    minOrderQuantity: 1000, askingUnitPrice: '99000.00', registryEntryIds: [plotC],
    regionText: "Xã Quảng Hiệp, huyện Cư M'gar, Đắk Lắk",
  });
  const robustaHoney = await product('seller2', {
    name: "Cà phê Robusta honey sơ chế – Cư M'gar",
    imageUrls: [IMAGES + '/robusta-chum-qua.jpg', IMAGES + '/san-phoi-hat-ca-phe.jpg',
      IMAGES + '/robusta-hat-sau-phoi.jpg'],
    cropYear: 2026, harvestSeason: '2026/27', certifications: [],
  });
  const plotD = await plot('seller2', {
    householdLabel: "Hộ Phạm Văn Hùng – rẫy phía đông",
    latitude: 12.7955, longitude: 108.1021, areaHectares: 2.2,
  });
  const listingHoney = await listing('seller2', {
    productId: robustaHoney, productName: "Cà phê Robusta honey sơ chế – Cư M'gar",
    offeredQuantity: 8000, minOrderQuantity: 1000, askingUnitPrice: '101000.00',
    registryEntryIds: [plotD], regionText: "Xã Quảng Hiệp, huyện Cư M'gar, Đắk Lắk",
  });

  // Keep the catalogue busy enough for marketplace, operator and analytics screens.
  const expansionListings = [];
  const catalogueRows = [
    ['seller1', 'Robusta sàng 14', 'Ea Tu', '94000.00', 'robusta-sang-16.jpg', plotA],
    ['seller1', 'Robusta sàng 16 tuyển', 'Ea Tu', '97500.00', 'robusta-sang-16.jpg', plotA],
    ['seller1', 'Robusta phơi giàn', 'Ea Tu', '93000.00', 'ca-phe-robusta-phoi.jpg', plotB],
    ['seller1', 'Robusta quả chín', 'Ea Tu', '91500.00', 'ca-phe-robusta-tren-cay.jpg', plotB],
    ['seller1', 'Robusta honey lot nhỏ', 'Ea Tu', '100500.00', 'robusta-hat-sau-phoi.jpg', plotA],
    ['seller2', 'Robusta sàng 16', "Cư M'gar", '96500.00', 'robusta-sang-18.jpg', plotC],
    ['seller2', 'Robusta tuyển hạt xanh', "Cư M'gar", '103000.00', 'robusta-hat-sau-phoi.jpg', plotC],
    ['seller2', 'Robusta sân phơi mới', "Cư M'gar", '94500.00', 'san-phoi-hat-ca-phe.jpg', plotD],
    ['seller2', 'Robusta vụ sớm', "Cư M'gar", '93500.00', 'robusta-chum-qua.jpg', plotD],
  ];
  for (const [seller, label, region, price, image, registryEntryId] of catalogueRows) {
    const productId = await product(seller, {
      name: 'Cà phê ' + label + ' – ' + region,
      imageUrls: [IMAGES + '/' + image, IMAGES + '/robusta-cay-trong-vuon.jpg'],
      cropYear: 2026, harvestSeason: '2026/27', certifications: [],
    });
    expansionListings.push(await listing(seller, {
      productId, productName: 'Cà phê ' + label + ' – ' + region,
      offeredQuantity: 5000, minOrderQuantity: 500,
      askingUnitPrice: price, registryEntryIds: [registryEntryId],
      regionText: region === 'Ea Tu' ? 'Xã Ea Tu, TP. Buôn Ma Thuột, Đắk Lắk' : "Xã Quảng Hiệp, huyện Cư M'gar, Đắk Lắk",
    }));
  }

  const soon = businessDaysFromToday(3);
  const later = businessDaysFromToday(15);

  console.log('==> Contract 1: SETTLED (1 batch of 2,000 kg, clean delivery)');
  const settled = await activeContract('seller1', listing16, coffeeTerms({
    price: '95500.00', band: ['92000.00', '99000.00'], batches: [[2000, soon]],
  }));
  await deliverClean('seller1', settled, await fundedMilestone(settled, 1), 2000,
    '3-giao-hang-sach/seller-phieu-can-2000kg.jpg', '3-giao-hang-sach/buyer-phieu-can-2000kg.jpg');
  await poll(() => api(tokens.buyer1, 'GET', '/api/v1/contracts/' + settled),
    ({ data }) => data.status === 'SETTLED', 'contract settlement', 90);
  log('SETTLED', settled);

  console.log('==> Contract 2: ACTIVE (batch 1 settled, batch 2 in progress → live dispute demo)');
  const active = await activeContract('seller1', listing16, coffeeTerms({
    price: '96000.00', band: ['92000.00', '99000.00'], batches: [[1000, soon], [1000, soon], [3000, later]],
  }));
  await deliverClean('seller1', active, await fundedMilestone(active, 1), 1000,
    '3-giao-hang-sach/seller-phieu-can-1000kg.jpg', '3-giao-hang-sach/buyer-phieu-can-1000kg.jpg');
  await fundedMilestone(active, 2);
  log('ACTIVE', active, '(batch 3 funds 3 business days before', later + ')');

  console.log('==> Contract 3: NEGOTIATING (seller countered the price)');
  const negotiating = await offer(listingXo, coffeeTerms({
    price: '90000.00', band: ['86000.00', '95000.00'], batches: [[5000, businessDaysFromToday(20)], [5000, businessDaysFromToday(40)]],
  }));
  await api(tokens.seller1, 'PATCH', `/api/v1/contracts/${negotiating.contractId}/terms`, {
    body: coffeeTerms({
      price: '91500.00', band: ['86000.00', '95000.00'], batches: [[5000, businessDaysFromToday(20)], [5000, businessDaysFromToday(40)]],
    }),
  });
  log('NEGOTIATING', negotiating.contractId);

  console.log('==> Contract 4: OFFERED (waiting for seller2)');
  const offered = await offer(listing18, coffeeTerms({
    price: '98000.00', band: ['95000.00', '102000.00'], batches: [[4000, businessDaysFromToday(25)]], moisture: 12.5,
  }));
  log('OFFERED', offered.contractId);

  console.log('==> Contract 5: WITHDRAWN (buyer withdrew before any signature)');
  const withdrawn = await offer(listing18, coffeeTerms({
    price: '96000.00', band: ['95000.00', '102000.00'], batches: [[2000, businessDaysFromToday(30)]],
  }));
  await api(tokens.buyer1, 'POST', `/api/v1/contracts/${withdrawn.contractId}/withdraw`);
  await poll(() => api(tokens.buyer1, 'GET', '/api/v1/contracts/' + withdrawn.contractId),
    ({ data }) => data.status === 'WITHDRAWN', 'withdrawal');
  log('WITHDRAWN', withdrawn.contractId);

  console.log('==> Contracts 6-8: more reputation history and operator queues');
  const settledSmall = await activeContract('seller2', listingHoney, coffeeTerms({
    price: '99500.00', band: ['96000.00', '104000.00'], batches: [[1000, soon]],
  }));
  await deliverClean('seller2', settledSmall, await fundedMilestone(settledSmall, 1), 1000,
    '3-giao-hang-sach/seller-phieu-can-1000kg.jpg',
    '3-giao-hang-sach/buyer-phieu-can-1000kg.jpg');
  await poll(() => api(tokens.buyer1, 'GET', '/api/v1/contracts/' + settledSmall),
    ({ data }) => data.status === 'SETTLED', 'second contract settlement', 90);
  log('SETTLED', settledSmall);

  const settledSecond = await activeContract('seller1', listingXo, coffeeTerms({
    price: '90500.00', band: ['86000.00', '95000.00'], batches: [[1500, soon]],
  }));
  await deliverClean('seller1', settledSecond, await fundedMilestone(settledSecond, 1), 1500,
    '3-giao-hang-sach/seller-phieu-can-1500kg.jpg',
    '3-giao-hang-sach/buyer-phieu-can-1500kg.jpg');
  await poll(() => api(tokens.buyer1, 'GET', '/api/v1/contracts/' + settledSecond),
    ({ data }) => data.status === 'SETTLED', 'third contract settlement', 90);
  log('SETTLED', settledSecond);

  const queuedOffer = await offer(listingHoney, coffeeTerms({
    price: '100000.00', band: ['96000.00', '104000.00'],
    batches: [[1000, businessDaysFromToday(12)], [1000, businessDaysFromToday(28)]],
  }));
  log('OFFERED', queuedOffer.contractId, '(second offer on the honey lot, 2 batches)');
  const queuedWithdrawn = await offer(listingXo, coffeeTerms({
    price: '89000.00', band: ['85000.00', '95000.00'],
    batches: [[2000, businessDaysFromToday(18)]],
  }));
  await api(tokens.buyer1, 'POST', '/api/v1/contracts/' + queuedWithdrawn.contractId + '/withdraw');
  log('WITHDRAWN', queuedWithdrawn.contractId, '(additional history)');

  const contractQueueTerms = [
    ['96000.00', 12], ['97200.00', 14], ['98500.00', 16], ['100000.00', 18],
    ['94500.00', 20], ['101500.00', 22], ['93000.00', 24], ['99000.00', 26], ['97500.00', 28],
  ];
  for (let i = 0; i < expansionListings.length; i++) {
    const [price, days] = contractQueueTerms[i];
    const queued = await offer(expansionListings[i], coffeeTerms({
      price, band: ['90000.00', '106000.00'],
      batches: [[500 + i * 100, businessDaysFromToday(days)]],
    }));
    log('OFFERED', queued.contractId, 'catalogue queue ' + (i + 1) + '/9');
  }

  console.log('==> Plot under forest review (OPERATOR sees the extract and the field photos)');
  const risky = await plot('seller1', {
    householdLabel: 'Hộ Y Thắng Mlô – rẫy giáp rừng', latitude: 12.7403, longitude: 108.1203, areaHectares: 0.43,
  });
  await plotFile('seller1', risky, 'cadastral-extract', resolve(DEMO, '2-lo-dat/trich-luc-ban-do-dia-chinh.pdf'), 'application/pdf');
  for (const photo of ['2-lo-dat/anh-thuc-dia-vuon-ca-phe.jpg', '2-lo-dat/anh-thuc-dia-ranh-gioi.jpg']) {
    await plotFile('seller1', risky, 'field-photos', fieldPhoto(photo, 12.7403, 108.1203), 'image/jpeg');
  }
  const reviewCoordinates = [
    [12.721, 108.101], [12.728, 108.109], [12.735, 108.116], [12.744, 108.127],
    [12.751, 108.134], [12.758, 108.141], [12.764, 108.119], [12.731, 108.137], [12.747, 108.106],
  ];
  const reviewHouseholds = [
    'Hộ Y Khoa Niê – rẫy suối Ea Tu', 'Hộ H’Lan Êban – rẫy cuối buôn Kô Tam', 'Hộ Nguyễn Văn Lộc – rẫy đồi thông',
    'Hộ Ama Thuột – rẫy giáp suối', 'Hộ Lê Thị Hoa – rẫy Buôn Ky', 'Hộ Y Brơm Mlô – rẫy giáp khu bảo tồn',
    'Hộ Trần Văn Bình – rẫy dốc Ea Kao', 'Hộ H’Nga Byă – rẫy ven đồi', 'Hộ Phan Văn Tài – rẫy thôn 7',
  ];
  for (let i = 0; i < reviewCoordinates.length; i++) {
    const [latitude, longitude] = reviewCoordinates[i];
    const reviewPlot = await plot('seller1', {
      householdLabel: reviewHouseholds[i],
      latitude, longitude, areaHectares: 0.4 + i * 0.03,
    });
    await plotFile('seller1', reviewPlot, 'cadastral-extract',
      resolve(DEMO, '2-lo-dat/trich-luc-ban-do-dia-chinh.pdf'), 'application/pdf');
  }

  await disputeScenario(listing18, soon);
  await forceMajeureScenario(listing16, later);

  console.log('\nDemo data ready.');
}

main().catch((error) => {
  console.error('\nSEED FAILED:', error.message);
  process.exit(1);
});
