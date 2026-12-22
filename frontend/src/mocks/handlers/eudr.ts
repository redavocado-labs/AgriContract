import { bypass, http, HttpResponse } from "msw"
import type {
  EvidenceDocumentRequest,
  EvidencePackage,
  ListingEudrAssessment,
  PlotEudrAssessment,
  PlotEudrConclusionRequest,
} from "@/features/eudr/api/eudr"

/**
 * TODO(api): eudr-3-layers-and-packages
 * Planned endpoints in supplementary-services-api.yaml (D134, D135).
 * Dynamically adapts to live plot IDs and contract IDs so full flows work
 * alongside real DB records in DEV (`VITE_MOCK_API=planned`).
 */

const SAMPLE_HASH_A =
  "a7f4c9d2e8b10356948a2c7e1f5b3d8a0e6c4f9b2a1d7e3c5f8a0b2d4e6f8a1c"
const SAMPLE_HASH_B =
  "3b9e1d4f7a2c8e0b5d6f9a1c3e5b7d9f2a4c6e8b0d1f3a5c7e9b2d4f6a8c0e1d"

const plotAssessments = new Map<string, PlotEudrAssessment>()
const contractPackages = new Map<string, EvidencePackage[]>()
const docRequestsByPackage = new Map<string, EvidenceDocumentRequest[]>()
let operatorPackages: EvidencePackage[] = makeInitialOperatorPackages()

function makeDefaultPlotAssessment(registryEntryId: string): PlotEudrAssessment {
  const now = Date.now()
  return {
    registryEntryId,
    layer1: {
      geoRiskLevel: "HIGH_RISK",
      datasetVersion: "GFW-JRC-2020-v2.4",
    },
    labels: {
      eudrStatus: "INCONCLUSIVE",
      satelliteChange: "DETECTED",
      sellerResponsibility: "UNKNOWN",
      legalLandUse: "CONFIRMED",
      lastCheckedAt: new Date(now - 6 * 3_600_000).toISOString(),
      changeYear: 2022,
      changeAreaHectares: 0.42,
      ruleVersion: "whisp-pcrop-3.0.0a25-r1",
      operatorConcludedAt: null,
    },
    layer2Questions: [
      {
        question: "TREE_COVER_2020",
        answer: true,
        thresholdPercent: 10,
        datasets: [
          { name: "JRC GFC 2020", coveragePercent: 100 },
          { name: "Hansen Tree Cover 2020", coveragePercent: 98.5 },
        ],
      },
      {
        question: "COMMODITY_2020",
        answer: true,
        thresholdPercent: 50,
        datasets: [{ name: "GLAD Perennial Crop 2020", coveragePercent: 86.2 }],
      },
      {
        question: "DISTURBANCE_BEFORE_2021",
        answer: false,
        thresholdPercent: 5,
        datasets: [{ name: "RADD Alert 2019–2020", coveragePercent: 94.0 }],
      },
      {
        question: "DISTURBANCE_AFTER_2020",
        answer: true,
        thresholdPercent: 5,
        datasets: [
          { name: "RADD Alert 2021–2025", coveragePercent: 96.4 },
          { name: "Hansen Loss 2021–2024", coveragePercent: 100 },
        ],
      },
    ],
    legalDocuments: [
      {
        fileId: "74000000-0000-4000-8000-000000000001",
        kind: "LAND_USE_CERTIFICATE",
        status: "READY",
        checkedAgainstPlot: true,
        uploadedAt: new Date(now - 5 * 86_400_000).toISOString(),
      },
    ],
  }
}

function getOrCreatePlotAssessment(registryEntryId: string): PlotEudrAssessment {
  const existing = plotAssessments.get(registryEntryId)
  if (existing) return existing
  const created = makeDefaultPlotAssessment(registryEntryId)
  plotAssessments.set(registryEntryId, created)
  return created
}

function getOrCreateContractPackages(contractId: string): EvidencePackage[] {
  const existing = contractPackages.get(contractId)
  if (existing) return existing
  const now = Date.now()
  const mainPkgId = `81000000-0000-4000-8000-${contractId.replace(/[^0-9a-f]/gi, "").slice(0, 12).padEnd(12, "1")}`
  const mainPkg: EvidencePackage = {
    packageId: mainPkgId,
    contractId,
    kind: "MAIN",
    status: "FINAL",
    packageHash: SAMPLE_HASH_A,
    chainRecordId: "82000000-0000-4000-8000-000000000001",
    frozenAt: new Date(now - 2 * 86_400_000).toISOString(),
    finalizedAt: new Date(now - 2 * 86_400_000 + 45_000).toISOString(),
    files: [
      { format: "PDF", sha256: SAMPLE_HASH_A },
      { format: "GEOJSON", sha256: SAMPLE_HASH_B },
      { format: "CSV", sha256: SAMPLE_HASH_A },
    ],
    eudrStatusAtFreeze: "PASS",
    includesOriginalDocuments: false,
    title: "EUDR evidence package / DDS-supporting export",
  }
  contractPackages.set(contractId, [mainPkg])
  docRequestsByPackage.set(mainPkgId, [])
  return [mainPkg]
}

function makeInitialOperatorPackages(): EvidencePackage[] {
  const now = Date.now()
  return [
    {
      packageId: "83000000-0000-4000-8000-000000000001",
      contractId: "20000000-0000-4000-8000-000000000001",
      kind: "MAIN",
      status: "GENERATION_FAILED",
      packageHash: SAMPLE_HASH_A,
      chainRecordId: "82000000-0000-4000-8000-000000000009",
      frozenAt: new Date(now - 4 * 3_600_000).toISOString(),
      finalizedAt: null,
      files: [],
      eudrStatusAtFreeze: "PASS",
      includesOriginalDocuments: false,
      title: "EUDR evidence package / DDS-supporting export",
    },
    {
      packageId: "83000000-0000-4000-8000-000000000002",
      contractId: "20000000-0000-4000-8000-000000000002",
      kind: "MAIN",
      status: "FINAL",
      packageHash: SAMPLE_HASH_B,
      chainRecordId: "82000000-0000-4000-8000-000000000010",
      frozenAt: new Date(now - 30 * 3_600_000).toISOString(),
      finalizedAt: new Date(now - 30 * 3_600_000 + 30_000).toISOString(),
      files: [
        { format: "PDF", sha256: SAMPLE_HASH_B },
        { format: "GEOJSON", sha256: SAMPLE_HASH_A },
        { format: "CSV", sha256: SAMPLE_HASH_B },
      ],
      eudrStatusAtFreeze: "PASS",
      includesOriginalDocuments: false,
      title: "EUDR evidence package / DDS-supporting export",
    },
  ]
}

export function resetEudrMockStore() {
  plotAssessments.clear()
  contractPackages.clear()
  docRequestsByPackage.clear()
  operatorPackages = makeInitialOperatorPackages()
}

export const eudrHandlers = [
  // TODO(api): eudr-3-layers-and-packages (getPlotEudrAssessment)
  http.get(
    "*/api/v1/plots/:registryEntryId/eudr-assessment",
    async ({ params, request }) => {
      const id = String(params.registryEntryId)
      const existing = plotAssessments.get(id)
      if (existing) return HttpResponse.json(existing)

      const assessment = makeDefaultPlotAssessment(id)
      if (
        typeof window !== "undefined" &&
        import.meta.env.MODE !== "test" &&
        request.headers.get("authorization")
      ) {
        try {
          const url = new URL(request.url)
          const liveRes = await fetch(
            bypass(
              new Request(`${url.origin}/api/v1/plots/${encodeURIComponent(id)}`, {
                headers: {
                  authorization: request.headers.get("authorization")!,
                },
              })
            )
          )
          if (liveRes.ok) {
            const livePlot = (await liveRes.json()) as {
              geoRiskLevel?: string | null
            }
            if (livePlot.geoRiskLevel === "LOW_RISK") {
              assessment.layer1.geoRiskLevel = "LOW_RISK"
              assessment.labels = {
                ...assessment.labels,
                eudrStatus: "PASS",
                satelliteChange: "NOT_RUN",
                sellerResponsibility: "NOT_INVOLVED",
                changeYear: null,
                changeAreaHectares: null,
              }
              assessment.layer2Questions = []
            }
          }
        } catch {
          // Keep default assessment when backend is unavailable
        }
      }
      plotAssessments.set(id, assessment)
      return HttpResponse.json(assessment)
    }
  ),

  // TODO(api): eudr-3-layers-and-packages (uploadPlotLegalDocument)
  http.post(
    "*/api/v1/plots/:registryEntryId/legal-documents",
    ({ params, request }) => {
      const id = String(params.registryEntryId)
      const url = new URL(request.url)
      const kind = (url.searchParams.get("kind") ?? "LAND_USE_CERTIFICATE") as
        | "LAND_USE_CERTIFICATE"
        | "LOCAL_AUTHORITY_LETTER"
      const assessment = getOrCreatePlotAssessment(id)
      const fileId = crypto.randomUUID()
      assessment.legalDocuments = [
        {
          fileId,
          kind,
          status: "READY",
          checkedAgainstPlot: null,
          uploadedAt: new Date().toISOString(),
        },
        ...assessment.legalDocuments,
      ]
      plotAssessments.set(id, { ...assessment })
      return HttpResponse.json({ fileId, status: "READY" }, { status: 202 })
    }
  ),

  // TODO(api): eudr-3-layers-and-packages (getListingEudrAssessment)
  http.get("*/api/v1/listings/:listingId/eudr-assessment", ({ params }) => {
    const listingId = String(params.listingId)
    const result: ListingEudrAssessment = {
      listingId,
      eudrStatus: "PASS",
      badge: "Đạt sàng lọc",
      plots: [
        {
          registryEntryId: "70000000-0000-4000-8000-000000000001",
          householdLabel: "Hộ Nguyễn Văn An — Ea Tu",
          labels: {
            eudrStatus: "PASS",
            satelliteChange: "NONE",
            sellerResponsibility: "NOT_INVOLVED",
            legalLandUse: "CONFIRMED",
            lastCheckedAt: new Date(Date.now() - 86_400_000).toISOString(),
            changeYear: null,
            changeAreaHectares: null,
            ruleVersion: "whisp-pcrop-3.0.0a25-r1",
            operatorConcludedAt: null,
          },
          layersRun: ["LAYER_1", "LAYER_2"],
          secondaryBadges: ["Đã đối chiếu giấy tờ sử dụng đất"],
          dataSources: ["JRC GFC 2020", "RADD Alert 2021–2025"],
        },
      ],
      disclaimer:
        "Kết quả sàng lọc hỗ trợ due diligence, không phải xác nhận tuân thủ EUDR.",
    }
    return HttpResponse.json(result)
  }),

  // TODO(api): eudr-3-layers-and-packages (concludePlotEudrReview)
  http.post(
    "*/api/v1/admin/plot-reviews/:reviewId/eudr-conclusion",
    async ({ params, request }) => {
      const body = (await request.json()) as PlotEudrConclusionRequest
      if (body.eudrConclusion === "NOT_DEFORESTATION") {
        const hasImagery = body.evidence.some(
          (e) =>
            e.type === "HISTORICAL_SATELLITE_IMAGERY" ||
            e.type === "FIELD_PHOTO"
        )
        if (!hasImagery) {
          return HttpResponse.json(
            {
              code: "IMAGERY_EVIDENCE_REQUIRED",
              message:
                "Kết luận không phải phá rừng bắt buộc phải có ảnh vệ tinh lịch sử hoặc ảnh thực địa.",
            },
            { status: 400 }
          )
        }
      }
      return HttpResponse.json({
        reviewId: String(params.reviewId),
        status: "CONCLUDED",
        eudrConclusion: body.eudrConclusion,
        legalLandUse: body.legalLandUse,
        sellerResponsibility: body.sellerResponsibility,
        concludedAt: new Date().toISOString(),
      })
    }
  ),

  // TODO(api): eudr-3-layers-and-packages (listContractEvidencePackages)
  http.get("*/api/v1/eudr/evidence-packages", ({ request }) => {
    const url = new URL(request.url)
    const contractId =
      url.searchParams.get("contractId") ??
      "20000000-0000-4000-8000-000000000001"
    return HttpResponse.json(getOrCreateContractPackages(contractId))
  }),

  // TODO(api): eudr-3-layers-and-packages (downloadEvidencePackageFile)
  http.get("*/api/v1/eudr/evidence-packages/:packageId/files/:format", ({ params }) => {
    const format = String(params.format)
    const mime =
      format === "PDF"
        ? "application/pdf"
        : format === "GEOJSON"
          ? "application/geo+json"
          : format === "CSV"
            ? "text/csv"
            : "application/zip"
    const content =
      format === "GEOJSON"
        ? JSON.stringify({ type: "FeatureCollection", features: [] })
        : `AgriContract EUDR Evidence Package (${format}) — package ${String(params.packageId)}`
    return new HttpResponse(new Blob([content], { type: mime }), {
      status: 200,
      headers: { "Content-Type": mime },
    })
  }),

  // TODO(api): eudr-3-layers-and-packages (listEvidenceDocumentRequests)
  http.get(
    "*/api/v1/eudr/evidence-packages/:packageId/document-requests",
    ({ params }) => {
      const packageId = String(params.packageId)
      return HttpResponse.json(docRequestsByPackage.get(packageId) ?? [])
    }
  ),

  // TODO(api): eudr-3-layers-and-packages (requestEvidenceOriginalDocuments)
  http.post(
    "*/api/v1/eudr/evidence-packages/:packageId/document-requests",
    async ({ params, request }) => {
      const packageId = String(params.packageId)
      const body = (await request.json()) as {
        reason: string
        plotIds?: string[]
      }
      const created: EvidenceDocumentRequest = {
        requestId: crypto.randomUUID(),
        packageId,
        status: "PENDING",
        reason: body.reason,
        plotIds: body.plotIds ?? [],
        requestedAt: new Date().toISOString(),
        decidedAt: null,
        supplementPackageId: null,
      }
      const list = docRequestsByPackage.get(packageId) ?? []
      docRequestsByPackage.set(packageId, [created, ...list])
      return HttpResponse.json(created, { status: 201 })
    }
  ),

  // TODO(api): eudr-3-layers-and-packages (decideEvidenceDocumentRequest)
  http.post(
    "*/api/v1/eudr/evidence-packages/:packageId/document-requests/:requestId/decision",
    async ({ params, request }) => {
      const packageId = String(params.packageId)
      const requestId = String(params.requestId)
      const body = (await request.json()) as {
        approve: boolean
        note?: string | null
      }
      const list = docRequestsByPackage.get(packageId) ?? []
      const idx = list.findIndex((item) => item.requestId === requestId)
      if (idx === -1) {
        return HttpResponse.json({ code: "REQUEST_NOT_FOUND" }, { status: 404 })
      }
      let supplementPackageId: string | null = null
      if (body.approve) {
        supplementPackageId = crypto.randomUUID()
        for (const [contractId, pkgs] of contractPackages.entries()) {
          if (pkgs.some((p) => p.packageId === packageId)) {
            const supplement: EvidencePackage = {
              packageId: supplementPackageId,
              contractId,
              kind: "ORIGINAL_DOCUMENTS_SUPPLEMENT",
              status: "FINAL",
              packageHash: SAMPLE_HASH_B,
              chainRecordId: crypto.randomUUID(),
              frozenAt: new Date().toISOString(),
              finalizedAt: new Date().toISOString(),
              files: [{ format: "ORIGINALS_ZIP", sha256: SAMPLE_HASH_B }],
              eudrStatusAtFreeze: "PASS",
              includesOriginalDocuments: true,
              title: "EUDR evidence package / DDS-supporting export",
            }
            contractPackages.set(contractId, [...pkgs, supplement])
            break
          }
        }
      }
      const updated: EvidenceDocumentRequest = {
        ...list[idx]!,
        status: body.approve ? "APPROVED" : "REFUSED",
        decidedAt: new Date().toISOString(),
        supplementPackageId,
      }
      list[idx] = updated
      docRequestsByPackage.set(packageId, [...list])
      return HttpResponse.json(updated)
    }
  ),

  // TODO(api): eudr-3-layers-and-packages (listEvidencePackagesForOperator)
  http.get("*/api/v1/admin/eudr/evidence-packages", ({ request }) => {
    const url = new URL(request.url)
    const status = url.searchParams.get("status")
    const page = Number(url.searchParams.get("page") ?? 0)
    const size = Number(url.searchParams.get("size") ?? 20)
    const filtered = status
      ? operatorPackages.filter((pkg) => pkg.status === status)
      : operatorPackages
    return HttpResponse.json({
      content: filtered.slice(page * size, (page + 1) * size),
      page,
      size,
      totalElements: filtered.length,
    })
  }),

  // TODO(api): eudr-3-layers-and-packages (regenerateEvidencePackageFiles)
  http.post(
    "*/api/v1/admin/eudr/evidence-packages/:packageId/regeneration",
    ({ params }) => {
      const packageId = String(params.packageId)
      const idx = operatorPackages.findIndex((p) => p.packageId === packageId)
      if (idx === -1) {
        return HttpResponse.json({ code: "PACKAGE_NOT_FOUND" }, { status: 404 })
      }
      const current = operatorPackages[idx]!
      if (current.status !== "GENERATION_FAILED") {
        return HttpResponse.json({ code: "INVALID_STATE" }, { status: 409 })
      }
      operatorPackages[idx] = {
        ...current,
        status: "FINAL",
        finalizedAt: new Date().toISOString(),
        files: [
          { format: "PDF", sha256: current.packageHash },
          { format: "GEOJSON", sha256: SAMPLE_HASH_B },
          { format: "CSV", sha256: current.packageHash },
        ],
      }
      return new HttpResponse(null, { status: 202 })
    }
  ),
]
