import { z } from "zod"
import { apiClient } from "@/shared/api/client"
import type { ParticipantRole } from "../types/contract"

const initiateSchema = z.object({
  otpId: z.string().min(1),
  expiresAt: z.string().min(1),
})

export async function retryDepositLock(
  contractId: string,
  idempotencyKey: string
): Promise<void> {
  const response = await apiClient.post(
    `/api/v1/contracts/${encodeURIComponent(contractId)}/activation/retry-deposit-lock`,
    undefined,
    { headers: { "Idempotency-Key": idempotencyKey } }
  )
  if (response.status !== 204) {
    throw new Error("Chưa nhận được xác nhận từ máy chủ. Vui lòng tải lại.")
  }
}

export async function initiateActivationCancel(
  contractId: string,
  input: {
    requesterRole: ParticipantRole
    consentStatementVersion: string
    presentedContentHash: string
  },
  idempotencyKey: string
) {
  const { data } = await apiClient.post<unknown>(
    `/api/v1/contracts/${encodeURIComponent(contractId)}/activation/cancel/initiate`,
    input,
    { headers: { "Idempotency-Key": idempotencyKey } }
  )
  return initiateSchema.parse(data)
}

export async function verifyActivationCancel(
  contractId: string,
  input: { otpId: string; otpCode: string },
  idempotencyKey: string
): Promise<void> {
  const response = await apiClient.post(
    `/api/v1/contracts/${encodeURIComponent(contractId)}/activation/cancel/verify`,
    input,
    { headers: { "Idempotency-Key": idempotencyKey } }
  )
  if (response.status !== 204) {
    throw new Error("Chưa nhận được xác nhận từ máy chủ. Vui lòng tải lại.")
  }
}

export async function withdrawActivationCancel(
  contractId: string,
  idempotencyKey: string
): Promise<void> {
  const response = await apiClient.delete(
    `/api/v1/contracts/${encodeURIComponent(contractId)}/activation/cancel`,
    { headers: { "Idempotency-Key": idempotencyKey } }
  )
  if (response.status !== 204) {
    throw new Error("Chưa nhận được xác nhận từ máy chủ. Vui lòng tải lại.")
  }
}
