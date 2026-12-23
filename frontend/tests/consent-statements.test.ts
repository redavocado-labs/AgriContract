import { createHash } from "node:crypto"
import { readFileSync } from "node:fs"
import path from "node:path"
import { describe, expect, it } from "vitest"
import { fillStatement } from "../src/features/consents/lib/fill-statement"
import { milestoneStatementOf } from "../src/features/milestones/lib/milestone-consent"
import { SERVER_ACTION_STATEMENTS } from "../src/mocks/fixtures/action-statements"

const files = path.resolve(
  process.cwd(),
  "../backend/contract-service/src/main/resources/consent-statement"
)
const text = (code: string) =>
  SERVER_ACTION_STATEMENTS.find((item) => item.code === code)!.text

describe("action consent statements (#849)", () => {
  it("the mock serves the sentences contract-service has in its files", () => {
    for (const item of SERVER_ACTION_STATEMENTS) {
      const file = readFileSync(
        path.join(files, `${item.code}-${item.statementVersion}.txt`),
        "utf8"
      ).trim()
      expect(item.text).toBe(file)
      expect(item.templateHash).toBe(
        createHash("sha256").update(file, "utf8").digest("hex")
      )
    }
  })

  it("fills the placeholders of every milestone statement", () => {
    const filled = (...args: Parameters<typeof milestoneStatementOf>) => {
      const { code, values } = milestoneStatementOf(...args)
      return fillStatement(text(code), values)
    }
    expect(filled("DECLARE_SELLER_WEIGHT", { x: "9700.5" })).toContain(
      "với khối lượng 9.700,5 kg như tôi nhập"
    )
    expect(filled("RECORD_BUYER_RECEIPT", { x: 9650 })).toContain("9.650 kg")
    expect(filled("CONFIRM_CLEAN_RECEIPT", { s: 9680, b: 9550 })).toContain(
      "bên bán khai 9.680 kg và bên mua cân 9.550 kg"
    )
    expect(filled("FLAG_MILESTONE_ISSUE", { issueType: "QUANTITY" })).toContain(
      "có vấn đề về khối lượng."
    )
    expect(filled("FLAG_MILESTONE_ISSUE", { issueType: "QUALITY" })).toContain(
      "có vấn đề về chất lượng."
    )
    for (const action of [
      "CONTEST_MILESTONE_FLAG",
      "CLAIM_FORCE_MAJEURE_AS_SELLER",
      "RESOLVE_FORCE_MAJEURE_AS_ARBITRATOR",
    ] as const)
      expect(filled(action)).toBe(text(milestoneStatementOf(action).code))
  })

  it("never gives a sentence with an unfilled placeholder", () => {
    expect(
      fillStatement(text("CONFIRM_CLEAN_RECEIPT_AS_BUYER"), { S: "1" })
    ).toBeNull()
    expect(
      fillStatement(text("CONCEDE_DISPUTE_AS_SELLER"), { X: "1", Y: "2" })
    ).toContain("tôi nhận 1 đồng, bên mua được hoàn 2 đồng")
  })
})
