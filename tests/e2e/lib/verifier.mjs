import { createHash, createPrivateKey, createPublicKey, generateKeyPairSync, randomUUID, sign } from 'node:crypto';
import { readFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';

/*
 * The External Verifier's side of the emergency lock (bank design §3.5.2-3.5.5,
 * golden-flow-api emergencyLock/emergencyUnlock): an ES256 signature, IEEE
 * P1363 (r || s, 64 bytes, base64url), over the RFC 8785 form of
 * {action, reason, timestamp, nonce}. keyId is the SHA-256 hex of the
 * public key's SubjectPublicKeyInfo, as bank-service derives it from
 * EXTERNAL_VERIFIER_PUBLIC_KEY.
 *
 * The private key is E2E_VERIFIER_PRIVATE_KEY_FILE (CI makes a key pair per
 * run), else the dev key whose public half is backend/.env.example's.
 */

const DEV_KEY = fileURLToPath(
  new URL('../../../backend/bank-service/src/test/resources/external-verifier/dev-private-key.pem', import.meta.url),
);

export const verifierKey = () => createPrivateKey(readFileSync(process.env.E2E_VERIFIER_PRIVATE_KEY_FILE ?? DEV_KEY));

/** A P-256 key bank-service does not know, for the refusal cases. */
export const strangerKey = () => generateKeyPairSync('ec', { namedCurve: 'P-256' }).privateKey;

export const keyIdOf = (privateKey) =>
  createHash('sha256')
    .update(createPublicKey(privateKey).export({ type: 'spki', format: 'der' }))
    .digest('hex');

/** RFC 8785 of an object of string properties: sorted names, JSON.stringify strings (no lone surrogates here). */
const canonical = (payload) =>
  `{${Object.keys(payload)
    .sort()
    .map((k) => `${JSON.stringify(k)}:${JSON.stringify(payload[k])}`)
    .join(',')}}`;

/**
 * The request body. `overrides` replace payload fields after signing
 * (`signed`) or before it (`payload`), to build the refusal cases.
 */
export function verifierRequest(action, { key = verifierKey(), keyId, payload = {}, signed = {} } = {}) {
  const body = {
    action,
    reason: `e2e ${action.toLowerCase()} (#279)`,
    timestamp: new Date().toISOString(),
    nonce: randomUUID(),
    ...payload,
  };
  const signature = sign('sha256', Buffer.from(canonical(body), 'utf8'), { key, dsaEncoding: 'ieee-p1363' });
  return {
    keyId: keyId ?? keyIdOf(key),
    signedPayload: { ...body, ...signed },
    signature: signature.toString('base64url'),
  };
}

const PATH = { LOCK: '/api/v1/security/emergency-lock', UNLOCK: '/api/v1/security/emergency-unlock' };

/** Sends the request through the gateway, with no bearer token (the signature is the credential). */
export const sendVerifierRequest = (api, action, request, expect = [204]) =>
  api.post(PATH[action], { body: request, expect });
