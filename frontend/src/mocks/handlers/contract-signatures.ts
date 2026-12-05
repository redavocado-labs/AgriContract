import { bypass, http, HttpResponse } from "msw"

/**
 * TODO(api): contract-signed-by
 * `ContractResponse.signedBy` is planned (golden-flow-api.yaml). Only for VITE_MOCK_API=planned, where the real
 * backend answers: signing requests go through unchanged, and every contract read gets `signedBy` built from the
 * signatures this browser saw verified. The other party's signature only shows when it was made in the same browser.
 * Delete this file when contract-service returns `signedBy`.
 */

type Role = "BUYER" | "SELLER"
interface Signature {
  role: Role
  signedAt: string
  hash: string
}

const STORE_KEY = "agricontract.mock.signed-by"
// otpId -> what the initiate call asked to sign
const pending = new Map<string, { contractId: string; role: Role; hash: string }>()

function readStore(): Record<string, Signature[]> {
  try {
    return JSON.parse(localStorage.getItem(STORE_KEY) ?? "{}") as Record<string, Signature[]>
  } catch {
    return {}
  }
}

function record(contractId: string, signature: Signature) {
  const store = readStore()
  const others = (store[contractId] ?? []).filter((s) => s.role !== signature.role)
  store[contractId] = [...others, signature]
  localStorage.setItem(STORE_KEY, JSON.stringify(store))
}

function withSignedBy(body: Record<string, unknown>) {
  if (!body || typeof body !== "object" || "signedBy" in body) return body
  const hash = body.signedContentHash
  const id = body.contractId
  if (typeof hash !== "string" || typeof id !== "string") return body
  const signedBy = (readStore()[id] ?? [])
    .filter((s) => s.hash === hash)
    .map(({ role, signedAt }) => ({ role, signedAt }))
  return { ...body, signedBy }
}

async function passThrough(request: Request) {
  const response = await fetch(bypass(request))
  const text = await response.text()
  return { response, text }
}

function replay(response: Response, body: string) {
  // the body was already decoded by fetch: drop the encoding and length of the original
  const headers = new Headers(response.headers)
  headers.delete("content-encoding")
  headers.delete("content-length")
  return new HttpResponse(body || null, { status: response.status, headers })
}

export const contractSignatureHandlers = [
  http.post("*/api/v1/contracts/:contractId/sign/initiate", async ({ request, params }) => {
    const sent = (await request.clone().json().catch(() => ({}))) as {
      signerRole?: Role
      presentedContentHash?: string
    }
    const { response, text } = await passThrough(request)
    if (response.ok && sent.signerRole && sent.presentedContentHash) {
      try {
        const { otpId } = JSON.parse(text) as { otpId?: string }
        if (otpId)
          pending.set(otpId, {
            contractId: String(params.contractId),
            role: sent.signerRole,
            hash: sent.presentedContentHash,
          })
      } catch {
        // not JSON: nothing to remember
      }
    }
    return replay(response, text)
  }),

  http.post("*/api/v1/contracts/:contractId/sign/verify", async ({ request }) => {
    const sent = (await request.clone().json().catch(() => ({}))) as { otpId?: string }
    const { response, text } = await passThrough(request)
    const challenge = sent.otpId ? pending.get(sent.otpId) : undefined
    if (response.ok && challenge) {
      pending.delete(sent.otpId!)
      record(challenge.contractId, {
        role: challenge.role,
        hash: challenge.hash,
        signedAt: new Date().toISOString(),
      })
    }
    return replay(response, text)
  }),

  http.get("*/api/v1/contracts/:contractId", async ({ request, params }) => {
    const { response, text } = await passThrough(request)
    // only plain contract ids; sub-resources have their own paths
    if (!response.ok || !/^[0-9a-f-]{36}$/i.test(String(params.contractId)))
      return replay(response, text)
    try {
      return HttpResponse.json(withSignedBy(JSON.parse(text)), {
        status: response.status,
      })
    } catch {
      return replay(response, text)
    }
  }),

  http.get("*/api/v1/contracts", async ({ request }) => {
    const { response, text } = await passThrough(request)
    if (!response.ok) return replay(response, text)
    try {
      const page = JSON.parse(text) as { content?: Record<string, unknown>[] }
      if (!Array.isArray(page.content)) return replay(response, text)
      return HttpResponse.json(
        { ...page, content: page.content.map(withSignedBy) },
        { status: response.status }
      )
    } catch {
      return replay(response, text)
    }
  }),
]
