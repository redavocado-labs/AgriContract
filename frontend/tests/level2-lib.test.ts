import { describe, expect, it } from "vitest"
import {
  defaultSettlementResultDraft,
  validateSettlementResultDraft,
} from "@/features/inspections/lib/settlement-result"
import type { Level2Commission } from "@/features/level2-inspection/api/level2-intake"
import {
  isLevel2ConflictError,
  level2ErrorMessage,
} from "@/features/level2-inspection/lib/errors"
import {
  formatEmailNoticeSuggestion,
  formatLevel2StatusHeadline,
  level2PartyNote,
  selectableAckCommissions,
  selectableManualCommissions,
} from "@/features/level2-inspection/lib/level2-status"
import {
  buildContestPayload,
  canOfferLevel2Contest,
  canSubmitContest,
  contestTierBannerLabel,
} from "@/features/milestones/lib/contest"
import { reputationErrorMessage } from "@/features/reputation/lib/errors"
import {
  ACTION_STATUS_META,
  ACTION_TYPE_LABEL,
  computeTotalPages,
  formatActionTarget,
  hasPendingProposal,
  isOwnProposal,
} from "@/features/reputation/lib/governance"

describe("contest Level 2 pure logic", () => {
  it("offers Level 2 only when contract names an org and decision came from L1.5 report", () => {
    expect(
      canOfferLevel2Contest({ decisionSource: "INSPECTOR_L1_5" }, "SGS Vietnam")
    ).toBe(true)
    expect(
      canOfferLevel2Contest({ decisionSource: "INSPECTOR_L1_5" }, null)
    ).toBe(false)
    expect(
      canOfferLevel2Contest({ decisionSource: "ARBITRATOR" }, "SGS Vietnam")
    ).toBe(false)
  })

  it("disables submit until cost acknowledgement checkbox is ticked for LEVEL_2", () => {
    expect(
      canSubmitContest({
        action: "contest",
        reason: "Chênh lệch độ ẩm",
        selectedEvidenceCount: 0,
        tier: "LEVEL_1_5",
        level2CostAcknowledged: false,
        uploadPending: false,
        hasUnreadyPendingItem: false,
      })
    ).toBe(true)

    expect(
      canSubmitContest({
        action: "contest",
        reason: "Chênh lệch độ ẩm",
        selectedEvidenceCount: 0,
        tier: "LEVEL_2",
        level2CostAcknowledged: false,
        uploadPending: false,
        hasUnreadyPendingItem: false,
      })
    ).toBe(false)

    expect(
      canSubmitContest({
        action: "contest",
        reason: "Chênh lệch độ ẩm",
        selectedEvidenceCount: 0,
        tier: "LEVEL_2",
        level2CostAcknowledged: true,
        uploadPending: false,
        hasUnreadyPendingItem: false,
      })
    ).toBe(true)
  })

  it("builds contest payload per tier choice", () => {
    expect(
      buildContestPayload({
        reason: "  Lý do  ",
        evidenceFileIds: ["f1"],
        tier: "LEVEL_1_5",
        level2CostAcknowledged: false,
      })
    ).toEqual({
      reason: "Lý do",
      evidenceFileIds: ["f1"],
      tier: "LEVEL_1_5",
    })

    expect(
      buildContestPayload({
        reason: "Lý do",
        evidenceFileIds: [],
        tier: "LEVEL_2",
        level2CostAcknowledged: true,
      })
    ).toEqual({
      reason: "Lý do",
      evidenceFileIds: [],
      tier: "LEVEL_2",
      level2CostAcknowledged: true,
    })
  })

  it("formats tier banner label", () => {
    expect(contestTierBannerLabel("LEVEL_1_5", "SGS")).toBe(
      "Đang giám định lại cấp 1.5"
    )
    expect(contestTierBannerLabel("LEVEL_2", "SGS Vietnam")).toBe(
      "Đang giám định cấp 2 – SGS Vietnam"
    )
  })
})

describe("level2-inspection lib helpers and error mapping", () => {
  it("formats status headlines and party note in Vietnamese", () => {
    expect(
      formatLevel2StatusHeadline({
        commissionId: "c1",
        org: "SGS Vietnam",
        status: "REQUESTED",
        requestedAt: "2026-11-29T08:00:00Z",
        reportDueAt: "2026-12-10T08:00:00Z",
        caseId: null,
        confirmedAt: null,
      })
    ).toContain("Đã gửi yêu cầu tới SGS Vietnam lúc")

    expect(
      formatLevel2StatusHeadline({
        commissionId: "c1",
        org: "SGS Vietnam",
        status: "CASE_ID_CONFIRMED",
        requestedAt: "2026-11-29T08:00:00Z",
        reportDueAt: "2026-12-10T08:00:00Z",
        caseId: "SGS-991",
        confirmedAt: null,
      })
    ).toBe("SGS Vietnam đã nhận hồ sơ (mã SGS-991)")

    expect(
      formatLevel2StatusHeadline({
        commissionId: "c1",
        org: "SGS Vietnam",
        status: "REPORT_UNDER_REVIEW",
        requestedAt: "2026-11-29T08:00:00Z",
        reportDueAt: "2026-12-10T08:00:00Z",
        caseId: "SGS-991",
        confirmedAt: null,
      })
    ).toBe("Đã nhận báo cáo, đang được xác nhận")

    expect(level2PartyNote("SGS Vietnam")).toBe(
      "Báo cáo được SGS Vietnam gửi đồng thời tới bạn, bên kia và hòm thư của AgriContract."
    )
  })

  it("filters ack and manual commissions accurately", () => {
    const rows: Level2Commission[] = [
      {
        commissionId: "c1",
        contractId: "k1",
        milestoneId: "m1",
        org: "SGS Vietnam",
        status: "REQUESTED",
        requestedAt: "2026-11-29T08:00:00Z",
        reportDueAt: "2026-12-10T08:00:00Z",
        caseId: null,
      },
      {
        commissionId: "c2",
        contractId: "k2",
        milestoneId: "m2",
        org: "Bureau Veritas",
        status: "REQUESTED",
        requestedAt: "2026-11-29T08:00:00Z",
        reportDueAt: "2026-12-10T08:00:00Z",
        caseId: null,
      },
      {
        commissionId: "c3",
        contractId: "k3",
        milestoneId: "m3",
        org: "SGS Vietnam",
        status: "CASE_ID_CONFIRMED",
        requestedAt: "2026-11-29T08:00:00Z",
        reportDueAt: "2026-12-10T08:00:00Z",
        caseId: "SGS-1",
      },
      {
        commissionId: "c4",
        contractId: "k4",
        milestoneId: "m4",
        org: "SGS Vietnam",
        status: "CONFIRMED",
        requestedAt: "2026-11-29T08:00:00Z",
        reportDueAt: "2026-12-10T08:00:00Z",
        caseId: "SGS-2",
      },
    ]

    expect(selectableAckCommissions(rows, "c1").map((c) => c.commissionId)).toEqual([
      "c1",
    ])
    expect(selectableManualCommissions(rows).map((c) => c.commissionId)).toEqual([
      "c1",
      "c2",
      "c3",
    ])
    expect(formatEmailNoticeSuggestion("SGS-1", "c1")).toContain("SGS-1")
    expect(formatEmailNoticeSuggestion(null, "c1")).toBeNull()
  })

  it("maps Level 2 conflict and validation errors to Vietnamese", () => {
    const conflictErr = {
      isAxiosError: true,
      response: {
        status: 409,
        data: { status: 409, code: "REPORT_STATE_CONFLICT", message: "conflict" },
      },
    }
    expect(isLevel2ConflictError(conflictErr)).toBe(true)
    expect(level2ErrorMessage(conflictErr)).toBe(
      "Báo cáo hoặc hồ sơ đã thay đổi, tải lại"
    )
    expect(
      level2ErrorMessage({
        isAxiosError: true,
        response: { status: 409, data: { status: 409, code: "LEVEL2_ORG_EXISTS" } },
      })
    ).toContain("đã tồn tại")
  })
})

describe("reputation governance lib and settlement result validation", () => {
  it("formats reputation action targets, pending checks and error messages", () => {
    expect(ACTION_TYPE_LABEL.UNLOCK_EARLY).toBe("Gỡ khoá uy tín sớm")
    expect(ACTION_STATUS_META.PROPOSED.label).toBe("Chờ duyệt")
    expect(
      formatActionTarget({
        actionId: "a1",
        actionType: "CLEAR_ELEVATED_RISK",
        lockEntryId: null,
        targetUserId: null,
        buyerId: "b1",
        sellerId: "s1",
        reason: "ok",
        proposedBy: "op1",
        proposedAt: "2026-11-29T08:00:00Z",
        status: "PROPOSED",
        decidedBy: null,
        decidedAt: null,
        decisionNote: null,
      })
    ).toContain("b1")
    expect(hasPendingProposal({ pendingActionId: "a1" })).toBe(true)
    expect(hasPendingProposal({ pendingActionId: null })).toBe(false)
    expect(isOwnProposal({ proposedBy: "u1" }, "u1")).toBe(true)
    expect(computeTotalPages(41, 20)).toBe(3)
    expect(
      reputationErrorMessage(
        { isAxiosError: true, response: { status: 403, data: {} } },
        "decision"
      )
    ).toBe("Bạn không thể duyệt đề xuất do chính mình tạo")
  })

  it("validates shared settlement result draft", () => {
    const draft = defaultSettlementResultDraft(Date.parse("2026-11-29T10:00:00Z"))
    expect(validateSettlementResultDraft(draft).ok).toBe(false)
    expect(
      validateSettlementResultDraft({
        ...draft,
        measuredQty: "1000",
        acceptedQty: "950",
      }).ok
    ).toBe(true)
    expect(
      validateSettlementResultDraft({
        ...draft,
        measuredQty: "1000",
        acceptedQty: "950",
        measurementStatus: "INCONCLUSIVE",
        inconclusiveText: "",
      }).ok
    ).toBe(false)
  })
})
