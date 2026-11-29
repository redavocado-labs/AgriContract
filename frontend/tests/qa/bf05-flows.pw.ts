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
  await expect(page.getByText("Hệ thống tự kết luận (quá hạn)")).toBeVisible()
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

test("BF-05 #244 ARBITRATOR reviews ForceMajeureClaimPage queue and resolves claim per D127", async ({
  scenario,
  load,
}) => {
  let resolvedDecision: string | null = null
  const claimView = () => ({
    forceMajeureClaimId: "fa000000-0000-4000-8000-000000000244",
    contractId,
    milestoneId,
    milestoneIndex: 1,
    claimNumber: 1,
    eventKnownOn: "2026-11-18",
    reportDeadline: "2026-11-23",
    late: true,
    lateReason: "Mất điện và mất sóng tại vùng nguyên liệu.",
    remainingQuantityKg: 0,
    committedQuantity: 2000,
    evidenceFileIds: [fileId],
    claimedAt: "2026-11-24T01:00:00Z",
    status: resolvedDecision ? "RESOLVED" : "REPORTED",
    decision: resolvedDecision,
    resolvedAt: resolvedDecision ? "2026-11-24T02:00:00Z" : null,
    contestStatus: resolvedDecision ? "OPEN" : "NOT_APPLICABLE",
    contestDeadline: resolvedDecision ? "2099-12-03T02:00:00Z" : null,
    heldBreachCaseId: null,
  })
  const page = await scenario(
    (request, path) => {
      if (path === "/api/v1/arbitration/force-majeure" && request.method() === "GET") {
        return json(200, {
          content: resolvedDecision ? [] : [claimView()],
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
          forceMajeure: claimView(),
          forceMajeureClaimsLeft: resolvedDecision ? 0 : 1,
          ...(resolvedDecision
            ? {
                settlement: {
                  path: "DISPUTE_RESOLVED",
                  billableQuantityKg: 0,
                  sellerAmount: "0.00",
                  buyerRefundAmount: "0.00",
                  settledAt: "2026-11-24T02:00:00Z",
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
  await expect(page.getByText("Báo trễ").first()).toBeVisible()
  await page.getByRole("link", { name: /Xem bằng chứng/ }).first().click()
  await expect(page).toHaveURL(new RegExp(`/contracts/${contractId}/milestones/${milestoneId}$`))
  await expect(page.getByText("Chờ trọng tài xét")).toBeVisible()

  await page.getByRole("checkbox").click()
  await page.getByRole("button", { name: "Gửi quyết định bất khả kháng" }).click()
  await page.getByRole("button", { name: "Xác nhận quyết định" }).click()

  await expect(page.getByText("Đã chấp nhận").first()).toBeVisible()
  await expect(
    page.getByText("Đợt kết thúc do bất khả kháng: hoàn tiền đợt cho bên mua, không bên nào bị phạt.")
  ).toBeVisible()
  assert.equal(resolvedDecision, "APPROVED")
})

test("BF-05 #240 BUYER reports overdue Seller non-delivery with SYSTEM attribution", async ({
  scenario,
  load,
}) => {
  const breachId = "bc000000-0000-4000-8000-000000000248"
  let reportedBody: Record<string, unknown> | null = null
  const page = await scenario(
    (request, path) => {
      if (path === milestonePath && request.method() === "GET") {
        const base = milestoneDto()
        return json(200, {
          ...base,
          milestone: {
            ...base.milestone,
            status: "IN_PROGRESS",
            expectedDeliveryDate: "2026-11-20",
            effectiveDeliveryDeadline: "2026-11-22",
          },
          breachCaseId: reportedBody ? breachId : null,
        })
      }
      if (path === `${contractPath}/breach-cases` && request.method() === "POST") {
        reportedBody = request.postDataJSON() as Record<string, unknown>
        return json(201, {
          breachCaseId: breachId,
          contractId,
          milestoneId,
          requestedBy: "BUYER",
          allegedBreachingRole: "SELLER",
          breachReasonCode: "NON_DELIVERY",
          severity: "MATERIAL",
          evidenceFileIds: [],
          status: "RESOLVED",
          reportedAt: "2026-11-30T01:00:00Z",
          resolvedAt: "2026-11-30T01:00:00Z",
          finalBreachingRole: "SELLER",
          decisionSource: "SYSTEM",
          contestStatus: "OPEN",
          contestDeadline: "2099-12-03T01:00:00Z",
          computedResolution: null,
        })
      }
      if (path === `${contractPath}/breach-cases/${breachId}` && request.method() === "GET") {
        return json(200, {
          breachCaseId: breachId,
          contractId,
          milestoneId,
          requestedBy: "BUYER",
          allegedBreachingRole: "SELLER",
          breachReasonCode: "NON_DELIVERY",
          severity: "MATERIAL",
          evidenceFileIds: [],
          status: "RESOLVED",
          reportedAt: "2026-11-30T01:00:00Z",
          resolvedAt: "2026-11-30T01:00:00Z",
          finalBreachingRole: "SELLER",
          decisionSource: "SYSTEM",
          contestStatus: "OPEN",
          contestDeadline: "2099-12-03T01:00:00Z",
          computedResolution: null,
        })
      }
      if (path === contractPath && request.method() === "GET") {
        return json(200, activeCoffeeContract({ buyerId, sellerId }))
      }
    },
    { actor: "BUYER" }
  )

  await load(page, `/contracts/${contractId}/milestones/${milestoneId}`)
  await page.getByRole("button", { name: "Seller không giao hàng" }).click()
  await expect(page.getByText(/Hệ thống sẽ kết luận seller vi phạm thời hạn giao/)).toBeVisible()
  await page.getByRole("button", { name: "Xác nhận báo vi phạm" }).click()

  await expect(page.getByText("Hệ thống tự kết luận (quá hạn)").first()).toBeVisible()
  await expect(page.getByText("Không giao hàng").first()).toBeVisible()
  assert.deepEqual(reportedBody, {
    milestoneId,
    allegedBreachingRole: "SELLER",
    breachReasonCode: "NON_DELIVERY",
    severity: "MATERIAL",
    evidenceFileIds: [],
  })
})

test("BF-05 #240 SELLER reports overdue Buyer failure to receive and BUYER sees contest + delivery cert", async ({
  scenario,
  load,
}) => {
  const breachId = "bc000000-0000-4000-8000-000000000249"
  const deliveryCertId = "f11e0000-0000-4000-8000-000000000249"
  const scaleId = fileId
  let breachCreated = false
  const makeBreach = () => ({
    breachCaseId: breachId,
    contractId,
    milestoneId,
    requestedBy: "SELLER",
    allegedBreachingRole: "BUYER",
    breachReasonCode: "FAILURE_TO_RECEIVE",
    severity: "MATERIAL",
    evidenceFileIds: [scaleId, deliveryCertId],
    status: "RESOLVED",
    reportedAt: "2026-11-30T01:00:00Z",
    resolvedAt: "2026-11-30T01:00:00Z",
    finalBreachingRole: "BUYER",
    decisionSource: "SYSTEM",
    contestStatus: "OPEN",
    contestDeadline: "2099-12-03T01:00:00Z",
    computedResolution: null,
  })
  const makeDetail = () => {
    const base = milestoneDto([
      evidenceDto(scaleId, "READY"),
      evidenceDto(deliveryCertId, "READY"),
    ])
    return {
      ...base,
      milestone: {
        ...base.milestone,
        status: "SELLER_WEIGHED",
      },
      sellerDeclaration: {
        declarationNumber: 1,
        sellerDeclaredWeight: 9950,
        sellerEvidenceFileId: scaleId,
        deliveryCertificateFileId: deliveryCertId,
        declaredAt: "2026-11-20T01:00:00Z",
        correctionWindowClosesAt: "2026-11-20T02:00:00Z",
        buyerReceiveWindowClosesAt: "2026-11-23T01:00:00Z",
      },
      breachCaseId: breachCreated ? breachId : null,
    }
  }
  const routeHandler = (request: { method: () => string }, path: string) => {
    if (path === milestonePath && request.method() === "GET") {
      return json(200, makeDetail())
    }
    if (path.startsWith(`${milestonePath}/evidence/`) && request.method() === "GET") {
      return {
        status: 200,
        contentType: "image/svg+xml",
        body: '<svg xmlns="http://www.w3.org/2000/svg" width="10" height="10"></svg>',
      }
    }
    if (path === `${contractPath}/breach-cases` && request.method() === "POST") {
      breachCreated = true
      return json(201, makeBreach())
    }
    if (path === `${contractPath}/breach-cases/${breachId}` && request.method() === "GET") {
      return json(200, makeBreach())
    }
    if (path === contractPath && request.method() === "GET") {
      return json(200, activeCoffeeContract({ buyerId, sellerId }))
    }
  }

  const sellerPage = await scenario(routeHandler, { actor: "SELLER" })
  await load(sellerPage, `/contracts/${contractId}/milestones/${milestoneId}`)
  await sellerPage.getByRole("button", { name: "Buyer không nhận hàng" }).click()
  await sellerPage.getByRole("button", { name: "Xác nhận báo vi phạm" }).click()
  await expect(sellerPage.getByText("Hệ thống tự kết luận (quá hạn)").first()).toBeVisible()
})

test("BF-05 #240 BUYER sees SYSTEM FAILURE_TO_RECEIVE contest button and delivery cert", async ({
  scenario,
  load,
}) => {
  const breachId = "bc000000-0000-4000-8000-000000000249"
  const deliveryCertId = "f11e0000-0000-4000-8000-000000000249"
  const scaleId = fileId
  const breach = {
    breachCaseId: breachId,
    contractId,
    milestoneId,
    requestedBy: "SELLER",
    allegedBreachingRole: "BUYER",
    breachReasonCode: "FAILURE_TO_RECEIVE",
    severity: "MATERIAL",
    evidenceFileIds: [scaleId, deliveryCertId],
    status: "RESOLVED",
    reportedAt: "2026-11-30T01:00:00Z",
    resolvedAt: "2026-11-30T01:00:00Z",
    finalBreachingRole: "BUYER",
    decisionSource: "SYSTEM",
    contestStatus: "OPEN",
    contestDeadline: "2099-12-03T01:00:00Z",
    computedResolution: null,
  }
  const page = await scenario(
    (request, path) => {
      if (path === milestonePath && request.method() === "GET") {
        const base = milestoneDto([
          evidenceDto(scaleId, "READY"),
          evidenceDto(deliveryCertId, "READY"),
        ])
        return json(200, {
          ...base,
          milestone: {
            ...base.milestone,
            status: "SELLER_WEIGHED",
          },
          sellerDeclaration: {
            declarationNumber: 1,
            sellerDeclaredWeight: 9950,
            sellerEvidenceFileId: scaleId,
            deliveryCertificateFileId: deliveryCertId,
            declaredAt: "2026-11-20T01:00:00Z",
            correctionWindowClosesAt: "2026-11-20T02:00:00Z",
            buyerReceiveWindowClosesAt: "2026-11-23T01:00:00Z",
          },
          breachCaseId: breachId,
        })
      }
      if (path.startsWith(`${milestonePath}/evidence/`) && request.method() === "GET") {
        return {
          status: 200,
          contentType: "image/svg+xml",
          body: '<svg xmlns="http://www.w3.org/2000/svg" width="10" height="10"></svg>',
        }
      }
      if (path === `${contractPath}/breach-cases/${breachId}` && request.method() === "GET") {
        return json(200, breach)
      }
      if (path === contractPath && request.method() === "GET") {
        return json(200, activeCoffeeContract({ buyerId, sellerId }))
      }
    },
    { actor: "BUYER" }
  )

  await load(page, `/contracts/${contractId}/milestones/${milestoneId}`)
  await expect(page.getByText("Đợt đang có hồ sơ vi phạm chờ kết luận.")).toBeVisible()
  await expect(page.getByRole("button", { name: "Xem lại trước khi gửi" })).toBeHidden()
  await expect(page.getByText("Ảnh cân và chứng từ giao hàng bên bán đã nộp")).toBeVisible()
  await expect(page.getByRole("button", { name: "Gửi phản đối" })).toBeVisible()
  await expect(page.getByText("Hình thức giám định khi phản đối")).toBeHidden()
})

test("BF-05 #240 BUYER reports other breach (SIDE_SELLING) on milestone detail", async ({
  scenario,
  load,
}) => {
  const breachId = "bc000000-0000-4000-8000-000000000250"
  let sentBody: Record<string, unknown> | null = null
  const page = await scenario(
    (request, path) => {
      if (path === milestonePath && request.method() === "GET") {
        const base = milestoneDto()
        return json(200, {
          ...base,
          breachCaseId: sentBody ? breachId : null,
        })
      }
      if (path === `${contractPath}/breach-cases` && request.method() === "POST") {
        sentBody = request.postDataJSON() as Record<string, unknown>
        return json(201, {
          breachCaseId: breachId,
          contractId,
          milestoneId,
          requestedBy: "BUYER",
          allegedBreachingRole: "SELLER",
          breachReasonCode: "SIDE_SELLING",
          severity: "MATERIAL",
          evidenceFileIds: [],
          status: "REPORTED",
          reportedAt: "2026-11-30T01:00:00Z",
          resolvedAt: null,
          resolvedBy: null,
          finalBreachingRole: null,
          decisionSource: null,
          contestStatus: "NOT_APPLICABLE",
          contestDeadline: null,
          computedResolution: null,
        })
      }
      if (path === `${contractPath}/breach-cases/${breachId}` && request.method() === "GET") {
        return json(200, {
          breachCaseId: breachId,
          contractId,
          milestoneId,
          requestedBy: "BUYER",
          allegedBreachingRole: "SELLER",
          breachReasonCode: "SIDE_SELLING",
          severity: "MATERIAL",
          evidenceFileIds: [],
          status: "REPORTED",
          reportedAt: "2026-11-30T01:00:00Z",
          resolvedAt: null,
          resolvedBy: null,
          finalBreachingRole: null,
          decisionSource: null,
          contestStatus: "NOT_APPLICABLE",
          contestDeadline: null,
          computedResolution: null,
        })
      }
      if (path === contractPath && request.method() === "GET") {
        return json(200, activeCoffeeContract({ buyerId, sellerId }))
      }
    },
    { actor: "BUYER" }
  )

  await load(page, `/contracts/${contractId}/milestones/${milestoneId}`)
  await page.getByRole("button", { name: "Báo vi phạm khác" }).click()
  await expect(page.getByText(/trọng tài VIAC hoặc toà án/)).toBeVisible()
  await page.getByText("Bán hàng cam kết ra ngoài").click()
  await page.getByRole("button", { name: "Gửi báo vi phạm" }).click()

  await expect(page.getByText("Bán hàng cam kết ra ngoài").first()).toBeVisible()
  assert.deepEqual(sentBody, {
    milestoneId,
    allegedBreachingRole: "SELLER",
    breachReasonCode: "SIDE_SELLING",
    severity: "MATERIAL",
    evidenceFileIds: [],
  })
})

test("BF-05 #243 counterparty confirms replacement proposal and opens signing without edit button", async ({
  scenario,
  load,
}) => {
  const draftId = "c0ffee05-2026-4142-8000-000000000901"
  let confirmedAt: string | null = null
  const draftContract = () => ({
    ...contractDto("OFFERED"),
    contractId: draftId,
    status: "OFFERED",
    signedContentHash: "b".repeat(64),
    replacesContractId: contractId,
    terms: {
      agreedPrice: "98000.00",
      currency: "VND",
      contractTemplateCode: "VN_COFFEE_B2B",
      contractTemplateVersion: "1.0",
    },
    milestones: [],
  })
  const page = await scenario(
    (request, path) => {
      if (path === contractPath && request.method() === "GET") {
        return json(200, activeCoffeeContract({
          buyerId,
          sellerId,
          replacementProposal: {
            replacementContractId: draftId,
            proposedBy: "BUYER",
            proposedAt: "2026-11-30T01:00:00Z",
            expiresAt: "2099-12-03T01:00:00Z",
            confirmedAt,
          },
          replacementProposalsUsed: { BUYER: 1, SELLER: 0 },
        }))
      }
      if (path === `${contractPath}/replacement/confirm` && request.method() === "POST") {
        confirmedAt = "2026-11-30T02:00:00Z"
        return { status: 204 }
      }
      if (path === `/api/v1/contracts/${draftId}` && request.method() === "GET") {
        return json(200, draftContract())
      }
      if (path === `/api/v1/contracts/${draftId}/sign/initiate` && request.method() === "POST") {
        return json(409, {
          status: 409,
          code: "MILESTONE_DELIVERY_IN_PROGRESS",
          message: "Đợt 1 đang giao, không thể thay thế hợp đồng.",
        })
      }
    },
    { actor: "SELLER" }
  )

  await load(page, `/contracts/${contractId}`)
  await expect(page.getByText(/Bên mua đã đề xuất thay thế hợp đồng/)).toBeVisible()
  await page.getByRole("button", { name: "Đồng ý thay thế" }).click()
  await expect(page.getByText(/Hai bên đã đồng ý/)).toBeVisible()

  await page.getByRole("link", { name: new RegExp(`#${draftId.slice(0, 8)}`) }).click()
  await expect(page).toHaveURL(new RegExp(`/contracts/${draftId}$`))
  await expect(page.getByRole("link", { name: new RegExp(`Thay thế hợp đồng #${contractId.slice(0, 8)}`) })).toBeVisible()
  await expect(page.getByText("Đàm phán điều khoản")).toBeHidden()

  await page.getByRole("checkbox").click()
  await page.getByRole("button", { name: "Gửi mã OTP" }).click()
  await expect(page.getByText("Đợt 1 đang giao, không thể thay thế hợp đồng.")).toBeVisible()
})

test("BF-05 #243 displays old contract SUPERSEDED link and SIGNED new draft waiting for refund", async ({
  scenario,
  load,
}) => {
  const draftId = "c0ffee05-2026-4142-8000-000000000902"
  const page = await scenario(
    (request, path) => {
      if (path === contractPath && request.method() === "GET") {
        return json(200, activeCoffeeContract({
          buyerId,
          sellerId,
          status: "SUPERSEDED",
          supersededByContractId: draftId,
        }))
      }
      if (path === `/api/v1/contracts/${draftId}` && request.method() === "GET") {
        return json(200, {
          ...contractDto("SIGNED"),
          contractId: draftId,
          status: "SIGNED",
          signedContentHash: "c".repeat(64),
          replacesContractId: contractId,
          terms: {
            agreedPrice: "99000.00",
            currency: "VND",
            contractTemplateCode: "VN_COFFEE_B2B",
            contractTemplateVersion: "1.0",
          },
          milestones: [],
        })
      }
    },
    { actor: "BUYER" }
  )

  await load(page, `/contracts/${contractId}`)
  await expect(page.getByText("Đã được thay thế").first()).toBeVisible()
  await expect(page.getByRole("button", { name: "Đề xuất thay thế hợp đồng" })).toBeHidden()
  await page.getByRole("link", { name: new RegExp(`#${draftId.slice(0, 8)}`) }).click()

  await expect(page).toHaveURL(new RegExp(`/contracts/${draftId}$`))
  await expect(page.getByText(/Chờ hoàn tiền hợp đồng cũ/)).toBeVisible()
  await expect(page.getByRole("link", { name: new RegExp(`Thay thế hợp đồng #${contractId.slice(0, 8)}`) })).toBeVisible()
})
