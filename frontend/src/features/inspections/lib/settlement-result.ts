import type { NormalizedInspectionResultInput } from "../api/inspections"

export interface SettlementResultDraft {
  measuredQty: string
  acceptedQty: string
  measurementStatus: "COMPLETE" | "INCONCLUSIVE"
  coffeeType: "ROBUSTA" | "ARABICA"
  moisture: string
  foreignMatter: string
  blackBroken: string
  inconclusiveText: string
  determinedAt: string
}

export function defaultVietnamDatetimeLocal(nowMs = Date.now()): string {
  return new Date(nowMs + 7 * 3600_000).toISOString().slice(0, 16)
}

export function defaultSettlementResultDraft(
  nowMs = Date.now()
): SettlementResultDraft {
  return {
    measuredQty: "",
    acceptedQty: "",
    measurementStatus: "COMPLETE",
    coffeeType: "ROBUSTA",
    moisture: "",
    foreignMatter: "",
    blackBroken: "",
    inconclusiveText: "",
    determinedAt: defaultVietnamDatetimeLocal(nowMs),
  }
}

export function validateSettlementResultDraft(
  draft: SettlementResultDraft
):
  | { ok: true; value: NormalizedInspectionResultInput }
  | { ok: false; error: string } {
  const measured = Number(draft.measuredQty)
  const accepted = Number(draft.acceptedQty)
  const moist = Number(draft.moisture)
  const foreign = Number(draft.foreignMatter)
  const broken = Number(draft.blackBroken)

  if (
    !draft.measuredQty.trim() ||
    !draft.acceptedQty.trim() ||
    !Number.isFinite(measured) ||
    measured < 0 ||
    measured > 1_000_000 ||
    !Number.isFinite(accepted) ||
    accepted < 0 ||
    accepted > measured
  ) {
    return {
      ok: false,
      error:
        "Khối lượng thực cân và khối lượng đạt chuẩn phải >= 0, và khối lượng đạt <= thực cân.",
    }
  }

  if (
    !draft.moisture.trim() ||
    !draft.foreignMatter.trim() ||
    !draft.blackBroken.trim()
  ) {
    return {
      ok: false,
      error: "Vui lòng nhập đầy đủ các chỉ số chất lượng (%).",
    }
  }

  for (const pct of [moist, foreign, broken]) {
    if (!Number.isFinite(pct) || pct < 0 || pct > 100) {
      return {
        ok: false,
        error: "Các chỉ số chất lượng (%) phải nằm trong khoảng 0–100.",
      }
    }
  }

  const reasons = draft.inconclusiveText
    .split("\n")
    .map((line) => line.trim())
    .filter(Boolean)
  if (draft.measurementStatus === "INCONCLUSIVE" && reasons.length === 0) {
    return {
      ok: false,
      error: "Khi chọn Không kết luận được, vui lòng nhập ít nhất 1 lý do.",
    }
  }

  const isoDeterminedAt = draft.determinedAt
    ? new Date(`${draft.determinedAt}:00+07:00`).toISOString()
    : new Date().toISOString()

  return {
    ok: true,
    value: {
      measuredQuantityKg: measured,
      acceptedQuantityKg: accepted,
      measurementStatus: draft.measurementStatus,
      coffeeType: draft.coffeeType,
      moisturePercent: moist,
      foreignMatterPercent: foreign,
      blackBrokenBeansPercent: broken,
      inconclusiveReasons:
        draft.measurementStatus === "INCONCLUSIVE" ? reasons : undefined,
      determinedAt: isoDeterminedAt,
    },
  }
}
