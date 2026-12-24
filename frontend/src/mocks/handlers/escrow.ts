import { http, HttpResponse } from "msw"
import type {
  ContractEscrow,
  EscrowEntry,
  EscrowSummary,
  FailedMoneyLeg,
} from "@/features/escrow"
import {
  CONTRACT_2_ID,
  CONTRACT_ID,
  PENDING_CONTRACT_ID,
} from "../fixtures/bf04"

const MILESTONE_1_ID = "a1100000-0000-4000-8000-000000000001"
const MILESTONE_2_ID = "a1100000-0000-4000-8000-000000000002"

export const MOCK_ESCROW_SUMMARY: EscrowSummary = {
  locked: "345000000.00",
  releasedThisMonth: "190000000.00",
  receivedThisMonth: "125000000.00",
  nextPayouts: [
    {
      contractId: CONTRACT_ID,
      milestoneId: MILESTONE_1_ID,
      amount: "190000000.00",
      expectedAt: null,
    },
    {
      contractId: CONTRACT_2_ID,
      milestoneId: MILESTONE_2_ID,
      amount: "95000000.00",
      expectedAt: null,
    },
  ],
}

export const MOCK_ESCROW_ENTRIES: EscrowEntry[] = [
  {
    entryId: "f2000000-0000-4000-8000-000000000001",
    createdAt: "2026-12-23T08:30:00Z",
    contractId: CONTRACT_ID,
    milestoneId: MILESTONE_1_ID,
    productName: null,
    entryType: "LOCK_MILESTONE",
    fundType: "MILESTONE_PAYMENT",
    direction: "LOCKED",
    amount: "190000000.00",
  },
  {
    entryId: "f2000000-0000-4000-8000-000000000002",
    createdAt: "2026-12-20T09:15:00Z",
    contractId: CONTRACT_2_ID,
    milestoneId: MILESTONE_2_ID,
    productName: null,
    entryType: "RELEASE_TO_SELLER",
    fundType: "MILESTONE_PAYMENT",
    direction: "IN",
    amount: "125000000.00",
  },
  {
    entryId: "f2000000-0000-4000-8000-000000000003",
    createdAt: "2026-12-18T07:00:00Z",
    contractId: CONTRACT_ID,
    milestoneId: null,
    productName: null,
    entryType: "LOCK_BUYER_DEPOSIT",
    fundType: "BUYER_DEPOSIT",
    direction: "LOCKED",
    amount: "77500000.00",
  },
  {
    entryId: "f2000000-0000-4000-8000-000000000004",
    createdAt: "2026-12-12T10:45:00Z",
    contractId: CONTRACT_2_ID,
    milestoneId: MILESTONE_2_ID,
    productName: null,
    entryType: "CONTRACTUAL_PENALTY",
    fundType: "SELLER_DEPOSIT",
    direction: "OUT",
    amount: "15000000.00",
  },
]

export function mockContractEscrow(contractId: string): ContractEscrow {
  return {
    contractId,
    totals: {
      locked: "345000000.00",
      released: "190000000.00",
      refunded: "15000000.00",
    },
    deposits: [
      {
        role: "BUYER",
        amount: "77500000.00",
        status: "LOCKED",
      },
      {
        role: "SELLER",
        amount: "77500000.00",
        status: "LOCKED",
      },
    ],
    milestones: [
      {
        milestoneId: MILESTONE_1_ID,
        milestoneIndex: 1,
        amount: "190000000.00",
        status: "CLOSED",
        lockedAt: "2026-11-20T03:00:00Z",
        settledAt: "2026-12-02T09:00:00Z",
      },
      {
        milestoneId: MILESTONE_2_ID,
        milestoneIndex: 2,
        amount: "190000000.00",
        status: "LOCKED",
        lockedAt: "2026-12-15T04:00:00Z",
        settledAt: null,
      },
    ],
  }
}

export const MOCK_FAILED_MONEY_LEGS: FailedMoneyLeg[] = [
  {
    kind: "DEPOSIT_LOCK",
    contractId: PENDING_CONTRACT_ID,
    milestoneId: null,
    amount: "77500000.00",
    failureReason: "INSUFFICIENT_BALANCE",
    failedAttempts: 3,
    nextAttemptAt: null,
    buyerOrgName: null,
    sellerOrgName: null,
  },
  {
    kind: "REMEDY_LEG",
    contractId: CONTRACT_ID,
    milestoneId: MILESTONE_1_ID,
    amount: "15000000.00",
    failureReason: "SYSTEM_LOCKED",
    failedAttempts: 5,
    nextAttemptAt: null,
    buyerOrgName: null,
    sellerOrgName: null,
  },
  {
    kind: "SETTLEMENT_LEG",
    contractId: CONTRACT_2_ID,
    milestoneId: MILESTONE_2_ID,
    amount: "190000000.00",
    failureReason: "RAW_UPSTREAM_TIMEOUT",
    failedAttempts: 2,
    nextAttemptAt: "2026-12-24T06:00:00Z",
    buyerOrgName: null,
    sellerOrgName: null,
  },
]

export const escrowHandlers = [
  http.get("*/api/v1/escrows/failed-legs", ({ request }) => {
    const url = new URL(request.url)
    const kind = url.searchParams.get("kind")
    const page = Math.max(0, Number(url.searchParams.get("page") ?? "0") || 0)
    const size = Math.min(
      100,
      Math.max(1, Number(url.searchParams.get("size") ?? "20") || 20)
    )
    const filtered = kind
      ? MOCK_FAILED_MONEY_LEGS.filter((item) => item.kind === kind)
      : MOCK_FAILED_MONEY_LEGS
    const start = page * size
    return HttpResponse.json({
      content: filtered.slice(start, start + size),
      page,
      size,
      totalElements: filtered.length,
      totalPages: Math.ceil(filtered.length / size),
    })
  }),

  http.post(
    "*/api/v1/contracts/:contractId/activation/retry-deposit-lock",
    () => new HttpResponse(null, { status: 204 })
  ),

  http.post(
    "*/api/v1/contracts/:contractId/remedy/retry-legs",
    () => new HttpResponse(null, { status: 204 })
  ),

  http.get("*/api/v1/escrows/summary", () => {
    return HttpResponse.json(MOCK_ESCROW_SUMMARY)
  }),

  http.get("*/api/v1/escrows/entries", ({ request }) => {
    const url = new URL(request.url)
    const direction = url.searchParams.get("direction")
    const contractId = url.searchParams.get("contractId")
    const page = Math.max(0, Number(url.searchParams.get("page") ?? "0") || 0)
    const size = Math.min(
      100,
      Math.max(1, Number(url.searchParams.get("size") ?? "20") || 20)
    )

    let filtered = MOCK_ESCROW_ENTRIES
    if (direction) {
      filtered = filtered.filter((item) => item.direction === direction)
    }
    if (contractId) {
      filtered = filtered.filter((item) => item.contractId === contractId)
    }

    const start = page * size
    const content = filtered.slice(start, start + size)
    return HttpResponse.json({
      content,
      page,
      size,
      totalElements: filtered.length,
      totalPages: Math.ceil(filtered.length / size),
    })
  }),

  http.get("*/api/v1/escrows/contracts/:contractId", ({ params }) => {
    return HttpResponse.json(mockContractEscrow(String(params.contractId)))
  }),

  http.get("*/api/v1/escrows/statements", ({ request }) => {
    const accept = request.headers.get("Accept") ?? ""
    if (accept === "application/pdf") {
      return new HttpResponse(new Uint8Array([0x25, 0x50, 0x44, 0x46]), {
        status: 200,
        headers: { "Content-Type": "application/pdf" },
      })
    }
    const csv =
      "\uFEFFcreated_at,contract_id,milestone_id,entry_type,fund_type,direction,amount,remedy_decision_id\n"
    return new HttpResponse(csv, {
      status: 200,
      headers: { "Content-Type": "text/csv; charset=utf-8" },
    })
  }),
]
