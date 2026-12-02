import { z } from "zod"
import { apiClient } from "@/shared/api/client"

const base = (id: string) => `/api/v1/contracts/${encodeURIComponent(id)}`

export interface ContractConsentInput {
  consentStatementVersion: string
  presentedContentHash: string
}

export interface TerminationOtpChallenge {
  otpId: string
  expiresAt: string
}

const otpChallengeSchema = z.object({
  otpId: z.string().uuid(),
  expiresAt: z.iso.datetime({ offset: true }),
})

export async function proposeMutualTermination(
  contractId: string,
  consent: ContractConsentInput,
  key: string
) {
  const response = await apiClient.post(
    `${base(contractId)}/termination/mutual/propose`,
    consent,
    { headers: { "Idempotency-Key": key } }
  )
  if (response.status !== 204)
    throw new Error("Chưa nhận được xác nhận đề nghị chấm dứt. Vui lòng tải lại.")
}

export async function initiateConfirmMutualTermination(
  contractId: string,
  consent: ContractConsentInput,
  key: string
): Promise<TerminationOtpChallenge> {
  const response = await apiClient.post(
    `${base(contractId)}/termination/mutual/confirm/initiate`,
    consent,
    { headers: { "Idempotency-Key": key } }
  )
  return otpChallengeSchema.parse(response.data)
}

export async function confirmMutualTermination(
  contractId: string,
  body: { otpId: string; otpCode: string },
  key: string
) {
  const response = await apiClient.post(
    `${base(contractId)}/termination/mutual/confirm`,
    body,
    { headers: { "Idempotency-Key": key } }
  )
  if (response.status !== 204)
    throw new Error("Chưa nhận được xác nhận chấm dứt hợp đồng. Vui lòng tải lại.")
}

export async function initiateExecuteTermination(
  contractId: string,
  body: ContractConsentInput & {
    attributionDecisionId: string
    breachCaseId: string | null
  },
  key: string
): Promise<TerminationOtpChallenge> {
  const response = await apiClient.post(
    `${base(contractId)}/termination/execute/initiate`,
    body,
    { headers: { "Idempotency-Key": key } }
  )
  return otpChallengeSchema.parse(response.data)
}

export async function executeTermination(
  contractId: string,
  body: {
    terminationType: "TERMINATION_FOR_BREACH"
    attributionDecisionId: string
    breachCaseId: string | null
    otpId: string
    otpCode: string
  },
  key: string
) {
  const response = await apiClient.post(
    `${base(contractId)}/termination/execute`,
    body,
    { headers: { "Idempotency-Key": key } }
  )
  if (response.status !== 204)
    throw new Error("Chưa nhận được xác nhận chấm dứt do vi phạm. Vui lòng tải lại.")
}
