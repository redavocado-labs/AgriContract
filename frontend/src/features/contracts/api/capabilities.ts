import type { Consent, Contract, ParticipantRole } from "../types/contract"

/**
 * What the running backend serves today. The UI unlocks an action only when its
 * capability is on; an off capability renders its reason instead of a dead
 * button. Flip a flag when the backend ships the endpoint, never by guessing.
 */
export const capabilities = {
  /** POST /api/v1/contracts (issue 232). */
  create: { enabled: true },
  /** PATCH /{id}/terms before the first signature (#93). */
  negotiate: { enabled: true },
  /** POST /{id}/withdraw (issue 233). */
  withdraw: { enabled: true },
  /** POST /{id}/sign/initiate + /sign/verify. */
  sign: { enabled: true },
  /** D139 offerValidityBusinessDays on POST /api/v1/contracts (planned). */
  offerValidity: {
    enabled: false,
    reason: "Thời hạn hiệu lực đề nghị chưa được máy chủ hỗ trợ.",
  },
  /** document-preview / documents: no controller yet. */
  documents: {
    enabled: false,
    reason:
      "Tài liệu PDF chưa sẵn sàng: máy chủ chưa cung cấp bản xem trước và hợp đồng PDF đã ký.",
  },
} as const

/**
 * The consent bound to this contract's current hash, or null when it cannot be given: no role, no hash, or the
 * server's statement is not here yet. `statement` is the sentence in force, word for word (consent audit §2).
 */
export function getActionConsent(
  action: "SIGN_CONTRACT" | "CANCEL_ACTIVATION",
  contract: Pick<Contract, "id" | "hash">,
  role: ParticipantRole | null,
  statement: { text: string | null; version: string | null }
): Consent | null {
  if (!role || !contract.hash || !statement.text || !statement.version)
    return null
  return {
    action: `${action}_AS_${role}`,
    version: statement.version,
    text: statement.text,
    contractId: contract.id,
    contentHash: contract.hash,
  }
}
