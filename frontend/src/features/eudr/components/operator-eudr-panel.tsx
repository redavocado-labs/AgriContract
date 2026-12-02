import { useState } from "react"

import { parseApiError } from "@/shared/api/errors"
import { Banner } from "@/shared/ui/banner"
import { Button } from "@/shared/ui/button"
import { SegmentedControl } from "@/shared/ui/segmented-control"
import { TextInput } from "@/shared/ui/text-input"
import { useToast } from "@/shared/ui/toast"
import type {
  LegalLandUse,
  PlotEudrConclusionRequest,
  PlotEudrEvidenceType,
  SellerResponsibility,
} from "../api/eudr"
import { useConcludePlotEudrReview } from "../hooks/use-eudr"
import { validateEudrLayer3Conclusion } from "../lib/available-actions"

export { OperatorEvidencePackagesPanel } from "./operator-evidence-packages-panel"

export function OperatorEudrConclusionForm({
  reviewId,
  onConcluded,
}: {
  reviewId: string
  onConcluded?: () => void
}) {
  const toast = useToast()
  const concludeMutation = useConcludePlotEudrReview()

  const [eudrConclusion, setEudrConclusion] =
    useState<PlotEudrConclusionRequest["eudrConclusion"]>("NOT_DEFORESTATION")
  const [legalLandUse, setLegalLandUse] = useState<LegalLandUse>("CONFIRMED")
  const [sellerResponsibility, setSellerResponsibility] =
    useState<SellerResponsibility>("NOT_INVOLVED")
  const [evidenceType, setEvidenceType] = useState<PlotEudrEvidenceType>(
    "HISTORICAL_SATELLITE_IMAGERY"
  )
  const [evidenceRef, setEvidenceRef] = useState("")
  const [note, setNote] = useState("")
  const [validationError, setValidationError] = useState<string | null>(null)

  async function handleSubmit(event: React.FormEvent) {
    event.preventDefault()
    const evidence = [{ type: evidenceType, reference: evidenceRef.trim() }]
    const check = validateEudrLayer3Conclusion(eudrConclusion, evidence, note)
    if (!check.valid) {
      setValidationError(check.reason)
      return
    }
    setValidationError(null)
    try {
      await concludeMutation.mutateAsync({
        reviewId,
        payload: {
          eudrConclusion,
          notDeforestationReason:
            eudrConclusion === "NOT_DEFORESTATION" ? "COFFEE_RENOVATION" : null,
          sellerResponsibility,
          legalLandUse,
          evidence,
          note: note.trim(),
        },
      })
      toast.add({
        title: "Đã lưu kết luận EUDR tầng 3 (3 nhãn tách biệt).",
        type: "success",
      })
      onConcluded?.()
    } catch (err) {
      toast.add({ title: parseApiError(err).message, type: "error" })
    }
  }

  return (
    <form
      onSubmit={(event) => void handleSubmit(event)}
      className="space-y-4 rounded-lg border border-border bg-surface p-5"
    >
      <div className="space-y-1">
        <h3 className="text-h3 font-bold text-text-primary">
          Kết luận EUDR tầng 3 (3 nhãn độc lập)
        </h3>
        <p className="text-caption text-text-secondary">
          Kết luận không phải phá rừng bắt buộc phải có ảnh vệ tinh lịch sử hoặc ảnh thực địa; giấy tờ đất chỉ quyết định pháp lý và trách nhiệm bên bán.
        </p>
      </div>

      <div className="space-y-3">
        <div className="space-y-1">
          <div className="text-caption font-semibold text-text-secondary">
            1. Kết luận biến động rừng (EUDR)
          </div>
          <SegmentedControl
            options={[
              { key: "NOT_DEFORESTATION", label: "Không phải phá rừng" },
              { key: "DEFORESTATION_CONFIRMED", label: "Xác nhận phá rừng" },
              { key: "STILL_INSUFFICIENT", label: "Vẫn chưa đủ dữ liệu" },
            ]}
            value={eudrConclusion}
            onChange={(next) =>
              setEudrConclusion(
                next as PlotEudrConclusionRequest["eudrConclusion"]
              )
            }
            aria-label="Kết luận biến động rừng"
          />
        </div>

        <div className="grid gap-3 md:grid-cols-2">
          <div className="space-y-1">
            <div className="text-caption font-semibold text-text-secondary">
              2. Pháp lý sử dụng đất
            </div>
            <SegmentedControl
              options={[
                { key: "CONFIRMED", label: "Đã đối chiếu" },
                { key: "NOT_CONFIRMED", label: "Chưa khớp" },
                { key: "UNKNOWN", label: "Chưa rõ" },
              ]}
              value={legalLandUse}
              onChange={(next) => setLegalLandUse(next as LegalLandUse)}
              aria-label="Pháp lý sử dụng đất"
            />
          </div>

          <div className="space-y-1">
            <div className="text-caption font-semibold text-text-secondary">
              3. Trách nhiệm bên bán
            </div>
            <SegmentedControl
              options={[
                { key: "NOT_INVOLVED", label: "Không liên quan" },
                { key: "INVOLVED", label: "Có liên quan" },
                { key: "UNKNOWN", label: "Chưa rõ" },
              ]}
              value={sellerResponsibility}
              onChange={(next) =>
                setSellerResponsibility(next as SellerResponsibility)
              }
              aria-label="Trách nhiệm bên bán"
            />
          </div>
        </div>

        <div className="space-y-1">
          <div className="text-caption font-semibold text-text-secondary">
            Loại bằng chứng đối chiếu chính
          </div>
          <SegmentedControl
            options={[
              {
                key: "HISTORICAL_SATELLITE_IMAGERY",
                label: "Ảnh vệ tinh lịch sử",
              },
              { key: "FIELD_PHOTO", label: "Ảnh thực địa" },
              { key: "LAND_USE_CERTIFICATE", label: "Sổ đỏ / GCN" },
            ]}
            value={evidenceType}
            onChange={(next) => setEvidenceType(next as PlotEudrEvidenceType)}
            aria-label="Loại bằng chứng EUDR"
          />
        </div>

        <div className="grid gap-3 md:grid-cols-2">
          <TextInput
            id={`eudr-ev-ref-${reviewId}`}
            label="Nguồn / mã bằng chứng"
            required
            placeholder="VD: Sentinel-2 L2A ngày 15/11/2020 — khớp vườn cà phê tái canh"
            value={evidenceRef}
            onChange={(event) => setEvidenceRef(event.target.value)}
          />
          <TextInput
            id={`eudr-ev-note-${reviewId}`}
            label="Ghi chú kết luận (tối thiểu 10 ký tự)"
            required
            placeholder="VD: Đã đối chiếu ảnh lịch sử 2020 và ảnh thực địa có toạ độ GPS"
            value={note}
            onChange={(event) => setNote(event.target.value)}
          />
        </div>
      </div>

      {validationError ? (
        <Banner variant="danger" role="alert">
          {validationError}
        </Banner>
      ) : null}

      <div className="flex justify-end">
        <Button type="submit" disabled={concludeMutation.isPending}>
          <span>
            {concludeMutation.isPending
              ? "Đang lưu kết luận…"
              : "Lưu kết luận EUDR tầng 3"}
          </span>
        </Button>
      </div>
    </form>
  )
}
