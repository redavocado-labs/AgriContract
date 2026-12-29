import { http, HttpResponse } from "msw"

import { BUYER_ID, contractTerms, SELLER_ID } from "../fixtures/bf04"

/** Offline contract waiting for the viewer's signature; the other party has already signed. */
export const SIGNING_CONTRACT_ID = "c0ffee77-2026-4142-8000-000000000177"
const PATH = `*/api/v1/contracts/${SIGNING_CONTRACT_ID}`
const SIGNED_KEY = "bf04.signed-by-viewer"

/** Read from the session so a page reload keeps the signature; a new browser tab starts over. */
export function signingContract(viewer: "BUYER" | "SELLER") {
  const other = viewer === "BUYER" ? "SELLER" : "BUYER"
  const signedAt = sessionStorage.getItem(`${SIGNED_KEY}.${viewer}`)
  return {
    contractId: SIGNING_CONTRACT_ID,
    listingId: "1157e000-0000-4000-8000-000000000001",
    productName: "Cà phê Robusta nhân xanh, sàng 16",
    buyerId: BUYER_ID,
    sellerId: SELLER_ID,
    buyerOrgName: "Công ty TNHH Cà phê Tây Nguyên",
    sellerOrgName: "HTX Nông nghiệp Ea Kar",
    status: signedAt ? "SIGNED" : "NEGOTIATING",
    terms: contractTerms(),
    signedContentHash:
      "8c1d4e7f2a5b9036d8e1f4a7b0c3d6e9f2a5b8c1d4e7f0a3b6c9d2e5f8a1b4c7",
    reservedQuantity: 80000,
    offerExpiresAt: new Date(Date.now() + 5 * 86_400_000).toISOString(),
    signedBy: [
      {
        role: other,
        signedAt: new Date(Date.now() - 3 * 3_600_000).toISOString(),
      },
      ...(signedAt ? [{ role: viewer, signedAt }] : []),
    ],
    milestones: [],
  }
}

/** Any six digits pass as the OTP. */
export const bf04SigningHandlers = [
  http.post(`${PATH}/sign/initiate`, () =>
    HttpResponse.json({
      otpId: crypto.randomUUID(),
      expiresAt: new Date(Date.now() + 5 * 60_000).toISOString(),
    })
  ),
  http.post(`${PATH}/sign/verify`, () => {
    const viewer = sessionStorage.getItem("bf04.as") ?? "SELLER"
    sessionStorage.setItem(`${SIGNED_KEY}.${viewer}`, new Date().toISOString())
    return new HttpResponse(null, { status: 204 })
  }),
]
