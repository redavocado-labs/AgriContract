import type {
  EvidencePackage,
  PlotEudrConclusionRequest,
  PlotEudrEvidenceType,
} from "../api/eudr"

const IMAGERY_EVIDENCE_TYPES: ReadonlySet<PlotEudrEvidenceType> = new Set([
  "HISTORICAL_SATELLITE_IMAGERY",
  "FIELD_PHOTO",
])

/**
 * D134 hard rule: concluding NOT_DEFORESTATION requires at least one imagery
 * evidence item (historical satellite imagery or geotagged field photo).
 * Legal documents alone only inform legalLandUse and sellerResponsibility.
 */
export function validateEudrLayer3Conclusion(
  eudrConclusion: PlotEudrConclusionRequest["eudrConclusion"],
  evidence: Array<{ type: PlotEudrEvidenceType; reference: string }>,
  note: string
): { valid: boolean; reason: string | null } {
  if (note.trim().length < 10) {
    return {
      valid: false,
      reason: "Ghi chú kết luận cần ít nhất 10 ký tự.",
    }
  }
  const nonEmpty = evidence.filter((item) => item.reference.trim().length > 0)
  if (nonEmpty.length === 0) {
    return {
      valid: false,
      reason: "Cần ít nhất 1 bằng chứng kèm mã/nguồn tham chiếu.",
    }
  }
  if (eudrConclusion === "NOT_DEFORESTATION") {
    const hasImagery = nonEmpty.some((item) =>
      IMAGERY_EVIDENCE_TYPES.has(item.type)
    )
    if (!hasImagery) {
      return {
        valid: false,
        reason:
          "Kết luận không phải phá rừng bắt buộc phải có ít nhất 1 ảnh vệ tinh lịch sử hoặc ảnh thực địa; giấy tờ đất không tự chuyển EUDR sang Đạt.",
      }
    }
  }
  return { valid: true, reason: null }
}

export function getEvidencePackageActions(
  pkg: EvidencePackage,
  roles: readonly string[]
) {
  const isFinal = pkg.status === "FINAL"
  const isMain = pkg.kind === "MAIN"
  const isSupplement = pkg.kind === "ORIGINAL_DOCUMENTS_SUPPLEMENT"
  const isBuyer = roles.includes("BUYER")
  const isSeller = roles.includes("SELLER")
  const isOperator = roles.includes("OPERATOR")

  return {
    canDownloadBaseFiles: isFinal && isMain,
    canDownloadOriginalsZip: isFinal && isSupplement,
    canRequestOriginals: isFinal && isMain && isBuyer,
    canDecideRequests: isSeller,
    canRegenerate: isOperator && pkg.status === "GENERATION_FAILED",
  }
}
