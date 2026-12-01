import { apiClient } from "@/shared/api/client"
import { assertTermsAllowlist, mapContract } from "./contracts"
import type { Contract, Fields } from "../types/contract"

const base = (id: string) => `/api/v1/contracts/${encodeURIComponent(id)}`

export async function proposeReplacement(
  contractId: string,
  request: { listingId: string; terms: Fields },
  key: string,
  userId: string
): Promise<Contract> {
  assertTermsAllowlist(request.terms)
  const response = await apiClient.post(
    `${base(contractId)}/replacement/propose`,
    request,
    { headers: { "Idempotency-Key": key } }
  )
  const draft = mapContract(response.data, userId)
  if (draft.listingId !== request.listingId) {
    throw new Error("Phản hồi bản nháp thay thế không khớp nguồn hàng.")
  }
  return draft
}

export async function confirmReplacement(
  contractId: string,
  key: string
): Promise<void> {
  const response = await apiClient.post(
    `${base(contractId)}/replacement/confirm`,
    undefined,
    { headers: { "Idempotency-Key": key } }
  )
  if (response.status !== 204) {
    throw new Error(
      "Chưa nhận được xác nhận đồng ý thay thế hợp đồng. Vui lòng tải lại."
    )
  }
}
