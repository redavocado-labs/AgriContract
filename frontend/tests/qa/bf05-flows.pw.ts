import assert from "node:assert/strict"
import { expect } from "@playwright/test"
import {
  buyerId,
  contractDto,
  contractId,
  contractPath,
  evidenceDto,
  fileId,
  json,
  milestoneDto,
  milestoneId,
  milestonePath,
  sellerId,
  test,
} from "./browser-fixture"

function activeCoffeeContract(extra: Record<string, unknown> = {}) {
  return {
    ...contractDto("ACTIVE"),
    terms: {
      agreedPrice: "95000.00",
      currency: "VND",
      contractTemplateCode: "VN_COFFEE_B2B",
      contractTemplateVersion: "1.0",
      totalContractValue: "1900000000.00",
    },
    signedContentHash: "a".repeat(64),
    milestones: [
      {
        milestoneId,
        milestoneIndex: 1,
        status: "IN_PROGRESS",
        fundingStatus: "LOCKED",
        fundingScheduledDate: "2026-11-20",
        committedQuantity: 2000,
        batchAmount: "200000000.00",
        effectiveUnitPrice: "100000.00",
        acceptedPriceAdjustment: null,
        expectedDeliveryDate: "2026-11-30",
        graceDays: 1,
        fundingDelayBusinessDays: 0,
        effectiveDeliveryDeadline: "2026-12-01",
      },
    ],
    mutualTerminationProposalsUsed: { BUYER: 0, SELLER: 0 },
    terminationRights: [],
    ...extra,
  }
}

test("BF-05 #242 party proposes mutual termination and injured party executes termination for breach", async ({
  scenario,
  load,
}) => {
  let proposed = false
  let executedBody: Record<string, unknown> | null = null
  const right = {
    attributionDecisionId: "ad000000-0000-4000-8000-000000000242",
    breachCaseId: null,
    holderRole: "SELLER",
    breachReasonCode: "FUNDING_FAILURE",
    expiresAt: "2099-12-03T01:00:00Z",
    blocked: false,
  }

  const page = await scenario(
    async (request, path) => {
      if (path === contractPath && request.method() === "GET") {
        if (executedBody) {
          return json(
            200,
            activeCoffeeContract({
              terminalDecision: {
                targetStatus: "TERMINATED",
                moneyCleared: false,
                remedyDecision: {
                  remedyDecisionId: "87b8f263-c01b-480f-8df2-f04a829cea47",
                  status: "FINALIZED",
                  decisionSource: "SYSTEM",
                  finalBreachingRole: "BUYER",
                  breachReasonCode: "FUNDING_FAILURE",
                  qualityDisposition: null,
                  penaltyAmount: "16000000.00",
                  penaltyDebtAmount: "0.00",
                  inspectionFeeParty: null,
                  settledMilestoneCount: 0,
                  createdAt: "2026-11-30T01:00:00Z",
                  finalizedAt: "2026-11-30T01:00:00Z",
                  remedyLegs: [],
                },
              },
            })
          )
        }
        return json(
          200,
          activeCoffeeContract({
            terminationRights: [right],
            ...(proposed
              ? {
                  mutualTerminationProposal: {
                    proposedBy: "SELLER",
                    proposedAt: "2026-11-30T01:00:00Z",
                    expiresAt: "2099-12-05T01:00:00Z",
                  },
                  mutualTerminationProposalsUsed: { BUYER: 0, SELLER: 1 },
                }
              : {}),
          })
        )
      }
      if (path === `${contractPath}/termination/mutual/propose` && request.method() === "POST") {
        proposed = true
        return { status: 204 }
      }
      if (path === `${contractPath}/termination/execute` && request.method() === "POST") {
        executedBody = request.postDataJSON() as Record<string, unknown>
        return { status: 204 }
      }
    },
    { actor: "SELLER" }
  )

  await load(page, `/contracts/${contractId}`)
  await page.getByRole("button", { name: "Đề nghị chấm dứt theo thoả thuận" }).click()
  await page.getByRole("button", { name: "Gửi đề nghị" }).click()
  await expect(page.getByText(/Bạn đã gửi đề nghị chấm dứt theo thoả thuận/)).toBeVisible()

  await page.getByRole("button", { name: "Chấm dứt do vi phạm" }).click()
  await page.getByText(/Tôi hiểu hậu quả tiền và muốn chấm dứt hợp đồng do vi phạm/).click()
  await page.getByRole("button", { name: "Thực hiện chấm dứt" }).click()

  await expect(page.getByText(/Đang chấm dứt hợp đồng — chờ hoàn cọc\/tiền về/)).toBeVisible()
  await expect(page.getByText("Hệ thống tự động xử lý")).toBeVisible()
  await expect(page.getByText("Không nạp tiền đợt đúng hạn", { exact: true })).toBeVisible()
  assert.deepEqual(executedBody, {
    terminationType: "TERMINATION_FOR_BREACH",
    attributionDecisionId: right.attributionDecisionId,
    breachCaseId: null,
  })
})

test("BF-05 #239 OPERATOR opens failed funding queue, views detail, and retries lock", async ({
  scenario,
  load,
}) => {
  let retried = false
  const page = await scenario(
    (request, path) => {
      if (path === "/api/v1/contracts/milestone-funding-failures" && request.method() === "GET") {
        return json(200, {
          items: [
            {
              contractId,
              milestoneId,
              milestoneIndex: 1,
              buyerOrgName: "Công ty TNHH Cà phê Tây Nguyên",
              sellerOrgName: "HTX Nông nghiệp Ea Kar",
              batchAmount: "200000000.00",
              fundingFailureReason: "INSUFFICIENT_BALANCE",
              fundingCure: {
                status: "RUNNING",
                deadline: "2099-12-03T02:00:00Z",
              },
            },
          ],
          page: 0,
          size: 20,
          totalElements: 1,
        })
      }
      if (path === milestonePath && request.method() === "GET") {
        const base = milestoneDto()
        return json(200, {
          ...base,
          milestone: {
            ...base.milestone,
            status: "CREATED",
            fundingStatus: retried ? "FUNDING_PENDING" : "FUNDING_FAILED",
            fundingFailureReason: "INSUFFICIENT_BALANCE",
            fundingCure: {
              status: "RUNNING",
              deadline: "2099-12-03T02:00:00Z",
            },
          },
        })
      }
      if (path === `${milestonePath}/funding/retry` && request.method() === "POST") {
        retried = true
        return { status: 204 }
      }
    },
    { actor: "OPERATOR" }
  )

  await load(page, "/operations/milestone-funding")
  await expect(page.getByText("Tài khoản bên mua không đủ số dư").first()).toBeVisible()
  await page.getByRole("link", { name: "Mở chi tiết đợt" }).first().click()
  await expect(page).toHaveURL(new RegExp(`/contracts/${contractId}/milestones/${milestoneId}$`))
  await expect(page.getByText("Hạn bên mua khắc phục nộp tiền")).toBeVisible()

  await page.getByRole("button", { name: "Thử khoá lại tiền đợt" }).click()
  await expect(page.getByText("Đang khoá tiền đợt").first()).toBeVisible()
  assert.equal(retried, true)
})

test("BF-05 #244 ARBITRATOR reviews force majeure queue and resolves claim", async ({
  scenario,
  load,
}) => {
  let resolvedDecision: string | null = null
  const page = await scenario(
    (request, path) => {
      if (path === "/api/v1/arbitration/force-majeure" && request.method() === "GET") {
        return json(200, {
          content: resolvedDecision
            ? []
            : [
                {
                  forceMajeureClaimId: "fa000000-0000-4000-8000-000000000244",
                  contractId,
                  milestoneId,
                  milestoneIndex: 1,
                  milestoneStatus: "FORCE_MAJEURE_PENDING_REVIEW",
                  fundingStatus: "NOT_REQUESTED",
                  evidenceFileId: fileId,
                  claimedAt: "2026-11-30T01:00:00Z",
                  expectedDeliveryDate: "2026-12-10",
                },
              ],
          page: 0,
          size: 20,
          totalElements: resolvedDecision ? 0 : 1,
          totalPages: resolvedDecision ? 0 : 1,
        })
      }
      if (path === milestonePath && request.method() === "GET") {
        const base = milestoneDto([evidenceDto(fileId, "READY")])
        return json(200, {
          ...base,
          milestone: {
            ...base.milestone,
            status: resolvedDecision ? "SETTLED" : "FORCE_MAJEURE_PENDING_REVIEW",
            fundingStatus: "NOT_REQUESTED",
            batchAmount: null,
          },
          forceMajeure: {
            forceMajeureClaimId: "fa000000-0000-4000-8000-000000000244",
            evidenceFileId: fileId,
            claimedAt: "2026-11-30T01:00:00Z",
            decision: resolvedDecision,
            resolvedAt: resolvedDecision ? "2026-11-30T02:00:00Z" : null,
          },
          ...(resolvedDecision
            ? {
                settlement: {
                  path: "DISPUTE_RESOLVED",
                  billableQuantityKg: 0,
                  sellerAmount: "0.00",
                  buyerRefundAmount: "0.00",
                  settledAt: "2026-11-30T02:00:00Z",
                },
              }
            : {}),
        })
      }
      if (path === `${milestonePath}/evidence/${fileId}` && request.method() === "GET") {
        return {
          status: 200,
          contentType: "image/svg+xml",
          body: '<svg xmlns="http://www.w3.org/2000/svg" width="10" height="10"></svg>',
        }
      }
      if (path === `${milestonePath}/force-majeure/resolve` && request.method() === "POST") {
        resolvedDecision = (request.postDataJSON() as { decision: string }).decision
        return { status: 204 }
      }
      if (path === contractPath && request.method() === "GET") {
        return json(200, activeCoffeeContract({ buyerId, sellerId }))
      }
    },
    { actor: "ARBITRATOR" }
  )

  await load(page, "/disputes/force-majeure")
  await page.getByRole("link", { name: /Xem bằng chứng/ }).first().click()
  await expect(page).toHaveURL(new RegExp(`/contracts/${contractId}/milestones/${milestoneId}$`))
  await expect(page.getByText("Chờ trọng tài xét")).toBeVisible()

  await page.getByRole("checkbox").click()
  await page.getByRole("button", { name: "Gửi quyết định bất khả kháng" }).click()
  await page.getByRole("button", { name: "Xác nhận quyết định" }).click()

  await expect(page.getByText("Đã chấp nhận").first()).toBeVisible()
  assert.equal(resolvedDecision, "APPROVED")
})
