import { useState } from "react"

import { parseApiError } from "@/shared/api/errors"
import { useAuthStore } from "@/shared/auth/auth-store"
import { vietnamTime } from "@/shared/lib/vietnam-time"
import { Banner } from "@/shared/ui/banner"
import { Button } from "@/shared/ui/button"
import { EmptyState } from "@/shared/ui/empty-state"
import { ErrorState } from "@/shared/ui/error-state"
import { SegmentedControl } from "@/shared/ui/segmented-control"
import { Skeleton } from "@/shared/ui/skeleton"
import { StatusBadge } from "@/shared/ui/status-badge"
import { TextInput } from "@/shared/ui/text-input"
import { useToast } from "@/shared/ui/toast"
import type {
  LegalLandUse,
  PlotEudrConclusionRequest,
  PlotEudrEvidenceType,
  SellerResponsibility,
} from "../api/eudr"
import {
  useConcludePlotEudrReview,
  useOperatorEvidencePackages,
  useRegenerateEvidencePackage,
} from "../hooks/use-eudr"
import {
  getEvidencePackageActions,
  validateEudrLayer3Conclusion,
} from "../lib/available-actions"
import { evidencePackageStatusMeta } from "../lib/presentation"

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

export function OperatorEvidencePackagesPanel() {
  const { roles } = useAuthStore()
  const toast = useToast()
  const query = useOperatorEvidencePackages()
  const regenerateMutation = useRegenerateEvidencePackage()

  async function handleRegenerate(packageId: string) {
    try {
      await regenerateMutation.mutateAsync(packageId)
      toast.add({
        title: "Đã xếp hàng tạo lại tệp gói bằng chứng (giữ nguyên mã băm đóng băng).",
        type: "success",
      })
    } catch (err) {
      toast.add({ title: parseApiError(err).message, type: "error" })
    }
  }

  return (
    <section className="overflow-hidden rounded-lg border border-border bg-surface">
      <div className="border-b border-border-soft px-5 py-4">
        <h2 className="text-h2 font-bold text-text-primary">
          Gói bằng chứng EUDR của hợp đồng
        </h2>
        <p className="text-caption text-text-secondary">
          Theo dõi các gói bằng chứng bị lỗi tạo tệp để chạy lại mà không làm thay đổi nội dung và mã băm đã đóng băng.
        </p>
      </div>

      {query.isPending ? (
        <div className="p-5">
          <Skeleton className="h-24 w-full" />
        </div>
      ) : query.isError ? (
        <div className="p-5">
          <ErrorState
            error={query.error}
            title="Chưa tải được danh sách gói bằng chứng"
            onRetry={() => void query.refetch()}
          />
        </div>
      ) : (query.data ?? []).length === 0 ? (
        <div className="p-5">
          <EmptyState
            icon="task_alt"
            title="Không có gói bằng chứng nào cần xử lý"
            description="Tất cả gói bằng chứng EUDR hiện đang ở trạng thái bình thường."
          />
        </div>
      ) : (
        <div className="divide-y divide-border-soft">
          {(query.data ?? []).map((pkg) => {
            const meta = evidencePackageStatusMeta(pkg.status)
            const actions = getEvidencePackageActions(pkg, roles)
            return (
              <div
                key={pkg.packageId}
                className="grid gap-3 px-5 py-4 md:grid-cols-[minmax(0,1fr)_auto] md:items-center"
              >
                <div className="min-w-0 space-y-1">
                  <div className="flex flex-wrap items-center gap-2">
                    <span className="font-mono text-meta font-semibold text-text-primary">
                      {`HĐ ${pkg.contractId.slice(0, 8)}`}
                    </span>
                    <StatusBadge variant={meta.variant}>
                      {meta.label}
                    </StatusBadge>
                  </div>
                  <p className="truncate text-caption text-text-secondary">
                    {`Đóng băng lúc ${vietnamTime(pkg.frozenAt).replace(" (giờ Việt Nam)", "")} · Hash ${pkg.packageHash.slice(0, 16)}…`}
                  </p>
                </div>
                {actions.canRegenerate ? (
                  <Button
                    type="button"
                    variant="outline"
                    disabled={regenerateMutation.isPending}
                    onClick={() => void handleRegenerate(pkg.packageId)}
                  >
                    <span className="ms text-base">refresh</span>
                    <span>Tạo lại tệp</span>
                  </Button>
                ) : null}
              </div>
            )
          })}
        </div>
      )}
    </section>
  )
}
