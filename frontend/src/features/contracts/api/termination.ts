import { apiClient } from "@/shared/api/client"

const base = (id: string) => `/api/v1/contracts/${encodeURIComponent(id)}`

export async function proposeMutualTermination(contractId: string, key: string) {
  const response = await apiClient.post(
    `${base(contractId)}/termination/mutual/propose`,
    undefined,
    { headers: { "Idempotency-Key": key } }
  )
  if (response.status !== 204)
    throw new Error("Chưa nhận được xác nhận đề nghị chấm dứt. Vui lòng tải lại.")
}

export async function confirmMutualTermination(contractId: string, key: string) {
  const response = await apiClient.post(
    `${base(contractId)}/termination/mutual/confirm`,
    undefined,
    { headers: { "Idempotency-Key": key } }
  )
  if (response.status !== 204)
    throw new Error("Chưa nhận được xác nhận chấm dứt hợp đồng. Vui lòng tải lại.")
}

export async function executeTermination(
  contractId: string,
  body: {
    terminationType: "TERMINATION_FOR_BREACH"
    attributionDecisionId: string
    breachCaseId: string | null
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
